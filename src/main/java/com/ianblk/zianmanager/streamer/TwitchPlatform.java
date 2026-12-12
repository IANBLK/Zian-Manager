package com.ianblk.zianmanager.streamer;
import com.google.gson.*;
import com.ianblk.zianmanager.core.AtomicJson;
import com.ianblk.zianmanager.nick.NickLog;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
/**
 * Twitch con solo java.net.http: Helix (directos, espectadores del chat, ids), refresco de tokens y chat/canjes por EventSub WebSocket.
 * Dos cuentas, cada una con su archivo de secretos en config/zianmanager/secrets (client_id, client_secret, refresh_token):
 * twitch-bot.json (obligatoria; cuenta bot con moderator:read:chatters user:read:chat: es el moderator_id de Get Chatters y el user_id del chat; los creadores la hacen moderadora de su canal)
 * y twitch-broadcaster.json (opcional; token del canal principal con channel:read:redemptions, solo para los puntos del canal; client_id y client_secret se toman del bot si no los trae).
 * Un WebSocket de EventSub pertenece a un solo usuario, así que cada cuenta tiene el suyo. Los secretos NUNCA se muestran ni se registran:
 * todo texto que sale de aquí (estado, excepciones, registro) pasa por {@link #clean}. Solo se reescribe refresh_token, de forma atómica.
 */
public final class TwitchPlatform implements StreamPlatform{
 public static final String API="https://api.twitch.tv/helix",TOKEN_URL="https://id.twitch.tv/oauth2/token",WS_URL="wss://eventsub.wss.twitch.tv/ws";
 public static final String BOT_FILE="twitch-bot.json",BROADCASTER_FILE="twitch-broadcaster.json";
 private static final Duration TIMEOUT=Duration.ofSeconds(15);
 private static final long RETRY_MS=5*60_000L;
 private final String mainChannel,api,tokenUrl,wsUrl;private final HttpClient http;private final Account bot,broadcaster;
 private final ScheduledExecutorService executor=Executors.newSingleThreadScheduledExecutor(r->{var t=new Thread(r,"zian-streamer-twitch");t.setDaemon(true);return t;});
 private final Map<String,String> ids=new ConcurrentHashMap<>();
 private volatile Status status=new Status(State.OFF,"");
 private static final String K="zianmanager.streamer.reason.";private volatile boolean closed,redemptions=true;
 private volatile Consumer<ChatMessage> chat;private volatile Consumer<Redemption> redeem;private volatile List<Channel> wanted=List.of();
 private final Set<String> subscribed=ConcurrentHashMap.newKeySet();private final Map<String,Long> lastTry=new ConcurrentHashMap<>();private volatile Socket chatSocket,redemptionSocket;
 public TwitchPlatform(Path secretsDir,String mainChannel){this(secretsDir.resolve(BOT_FILE),secretsDir.resolve(BROADCASTER_FILE),mainChannel,API,TOKEN_URL,WS_URL,HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build());}
 TwitchPlatform(Path botFile,Path broadcasterFile,String mainChannel,String api,String tokenUrl,String wsUrl,HttpClient http){this.mainChannel=mainChannel.toLowerCase(Locale.ROOT);this.api=api;this.tokenUrl=tokenUrl;this.wsUrl=wsUrl;this.http=http;bot=new Account(botFile);broadcaster=new Account(broadcasterFile);}
 @Override public String name(){return "twitch";}
 @Override public Status status(){return status;}
 @Override public boolean redemptionsAvailable(){return redemptions;}
 @Override public String account(){var l=bot.login;return l==null?"":l;}
 private void set(State state,String detail,String... args){var next=new Status(state,detail,Arrays.stream(args).map(this::clean).toList());if(!next.equals(status)&&state==State.ERROR)NickLog.warn.accept("Zian Manager streamer: Twitch "+next.detail()+" "+next.args());status=next;}
 /** Motivo traducible: el estado guarda la clave y los argumentos, el cliente y el comando arman el Component. */
 private void set(State state,Reason reason){set(state,reason.key(),reason.args().toArray(new String[0]));}
 private static Reason reasonOf(IOException error){return error instanceof Reason r?r:new Reason(K+"generic",List.of(String.valueOf(error.getMessage())));}

 /** Quita de un texto cualquier secreto conocido y lo deja corto y en una línea. */
 String clean(String text){
  if(text==null)return "";var out=text;
  for(var a:new Account[]{bot,broadcaster}){for(var s:new String[]{a.clientSecret,a.refreshToken,a.accessToken,a.clientId})if(s!=null&&s.length()>3)out=out.replace(s,"***");for(var s:a.pastRefresh)if(s.length()>3)out=out.replace(s,"***");}
  out=out.replaceAll("(?i)(access_token|refresh_token|client_secret|authorization|bearer)([\"'=: ]+)[A-Za-z0-9_\\-.]{8,}","$1$2***").replaceAll("\\s+"," ").trim();
  return out.length()>160?out.substring(0,160)+"…":out;
 }
 private Reason fail(String key,String... args){var clean=Arrays.stream(args).map(this::clean).toList();return new Reason(K+key,clean);}
 private static String form(Map<String,String> values){var b=new StringBuilder();values.forEach((k,v)->{if(b.length()>0)b.append('&');b.append(URLEncoder.encode(k,StandardCharsets.UTF_8)).append('=').append(URLEncoder.encode(v,StandardCharsets.UTF_8));});return b.toString();}
 private JsonObject body(HttpResponse<String> response){try{return JsonParser.parseString(response.body()).getAsJsonObject();}catch(RuntimeException error){return new JsonObject();}}
 private String message(JsonObject o){return o.has("message")&&o.get("message").isJsonPrimitive()?o.get("message").getAsString():"";}
 private HttpResponse<String> send(HttpRequest request)throws IOException{
  try{return http.send(request,HttpResponse.BodyHandlers.ofString());}
  catch(InterruptedException error){Thread.currentThread().interrupt();throw fail("interrupted");}
  catch(IOException error){throw fail("no_connection",error.getClass().getSimpleName());}
 }
 private static String q(String s){return URLEncoder.encode(s,StandardCharsets.UTF_8);}
 private JsonArray data(JsonObject o){return o.has("data")&&o.get("data").isJsonArray()?o.getAsJsonArray("data"):new JsonArray();}

 /** Una cuenta de Twitch: su archivo de secretos, su access token y las llamadas a Helix hechas con él. */
 private final class Account{
  final Path file;volatile String clientId="",clientSecret="",refreshToken="",accessToken="",userId,login;final java.util.Set<String> pastRefresh=java.util.concurrent.ConcurrentHashMap.newKeySet();
  Account(Path file){this.file=file;}
  boolean exists(){return java.nio.file.Files.exists(file);}
  /** Lee el archivo de secretos; el mensaje de error nombra el campo que falta, nunca su valor. fallback: cuenta de la que tomar client_id y client_secret si este archivo no los trae. */
  synchronized void loadSecrets(Account fallback)throws IOException{
   JsonObject json;
   try{json=AtomicJson.read(file,JsonObject.class,null);}catch(IOException|RuntimeException error){throw fail("secrets_unreadable",file.getFileName().toString());}
   if(json==null)throw fail("secrets_missing",file.getFileName().toString());
   String[] values=new String[3];String[] fields={"client_id","client_secret","refresh_token"};
   for(int i=0;i<3;i++){
    try{values[i]=json.has(fields[i])?json.get(fields[i]).getAsString().trim():"";}catch(RuntimeException error){values[i]="";}
    if(values[i].isEmpty()&&fallback!=null&&i<2)values[i]=i==0?fallback.clientId:fallback.clientSecret;
    if(values[i].isEmpty())throw fail("secrets_field",fields[i],file.getFileName().toString());
   }
   clientId=values[0];clientSecret=values[1];refreshToken=values[2];
  }
  /** Pide un access token nuevo. Si Twitch cambia el refresh_token, lo guarda en el archivo (atómico, sin tocar el resto). */
  synchronized void refresh()throws IOException{
   var request=HttpRequest.newBuilder(URI.create(tokenUrl)).timeout(TIMEOUT).header("Content-Type","application/x-www-form-urlencoded")
    .POST(HttpRequest.BodyPublishers.ofString(form(Map.of("client_id",clientId,"client_secret",clientSecret,"grant_type","refresh_token","refresh_token",refreshToken)))).build();
   var response=send(request);var json=body(response);
   if(response.statusCode()!=200||!json.has("access_token"))throw fail("token_refresh",file.getFileName().toString(),""+response.statusCode(),message(json));
   accessToken=json.get("access_token").getAsString();
   if(json.has("refresh_token")){
    String next=json.get("refresh_token").getAsString();
    if(!next.isEmpty()&&!next.equals(refreshToken)){
     pastRefresh.add(refreshToken);refreshToken=next;
     try{var f=AtomicJson.read(file,JsonObject.class,new JsonObject());f.addProperty("refresh_token",next);AtomicJson.write(file,f);}
     catch(IOException|RuntimeException error){throw fail("token_save",file.getFileName().toString());}
    }
   }
  }
  JsonObject call(String path,String json,int attempts)throws IOException{
   if(clientId.isEmpty())throw fail("credentials_not_loaded",file.getFileName().toString());
   if(accessToken.isEmpty())refresh();
   var builder=HttpRequest.newBuilder(URI.create(api+path)).timeout(TIMEOUT).header("Authorization","Bearer "+accessToken).header("Client-Id",clientId);
   if(json==null)builder.GET();else builder.header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(json));
   var response=send(builder.build());
   if(response.statusCode()==401&&attempts>0){accessToken="";refresh();return call(path,json,attempts-1);}
   var out=body(response);
   if(response.statusCode()==403)throw new Forbidden(clean("Twitch respondió HTTP 403 "+message(out)));
   if(response.statusCode()/100!=2)throw fail("http_error",""+response.statusCode(),message(out));
   return out;
  }
  JsonObject get(String path)throws IOException{return call(path,null,1);}
  /** Id del usuario del token (y su nombre); se pide una vez. */
  synchronized String user()throws IOException{
   if(userId==null){var d=data(get("/users"));if(d.isEmpty())throw fail("user_unknown",file.getFileName().toString());var o=d.get(0).getAsJsonObject();login=o.has("login")?o.get("login").getAsString().toLowerCase(Locale.ROOT):"";userId=o.get("id").getAsString();}
   return userId;
  }
 }
 /** El archivo del bot es obligatorio: si no se puede leer, falla con el motivo. */
 private void loadBot()throws IOException{if(bot.clientId.isEmpty())bot.loadSecrets(null);}

 /** Ids de los canales dados (los que no se conocen se piden juntos, hasta 100 por llamada). */
 private void resolve(Collection<Channel> channels)throws IOException{
  var missing=new ArrayList<String>();
  for(var c:channels){if(!c.id().isEmpty())ids.put(c.login(),c.id());else if(!ids.containsKey(c.login()))missing.add(c.login());}
  for(int i=0;i<missing.size();i+=100){
   var path=new StringBuilder("/users?");for(var l:missing.subList(i,Math.min(missing.size(),i+100)))path.append("login=").append(q(l)).append('&');
   for(var e:data(bot.get(path.toString())))ids.put(e.getAsJsonObject().get("login").getAsString().toLowerCase(Locale.ROOT),e.getAsJsonObject().get("id").getAsString());
  }
 }
 private String idOf(Channel c)throws IOException{resolve(List.of(c));var id=ids.get(c.login());if(id==null)throw fail("channel_unknown",c.login());return id;}

 @Override public Set<String> live(List<Channel> channels)throws IOException{
  try{
   loadBot();var out=new HashSet<String>();
   for(int i=0;i<channels.size();i+=100){
    var path=new StringBuilder("/streams?first=100");for(var c:channels.subList(i,Math.min(channels.size(),i+100)))path.append("&user_login=").append(q(c.login()));
    for(var e:data(bot.get(path.toString()))){var o=e.getAsJsonObject();if("live".equals(o.has("type")?o.get("type").getAsString():""))out.add(o.get("user_login").getAsString().toLowerCase(Locale.ROOT));}
   }
   if(status.state()==State.ERROR&&chatSocket!=null&&chatSocket.ws!=null)set(State.CONNECTED,"");
   return out;
  }catch(IOException error){set(State.ERROR,reasonOf(error));throw error;}
 }
 @Override public List<Chatter> chatters(Channel channel)throws IOException{
  try{
   loadBot();String broadcasterId=idOf(channel),moderator=bot.user();var out=new ArrayList<Chatter>();String cursor=null;
   for(int page=0;page<50;page++){
    var o=bot.get("/chat/chatters?broadcaster_id="+q(broadcasterId)+"&moderator_id="+q(moderator)+"&first=1000"+(cursor==null?"":"&after="+q(cursor)));
    for(var e:data(o)){var c=e.getAsJsonObject();out.add(new Chatter(c.get("user_id").getAsString(),c.get("user_login").getAsString()));}
    cursor=o.has("pagination")&&o.getAsJsonObject("pagination").has("cursor")?o.getAsJsonObject("pagination").get("cursor").getAsString():null;
    if(cursor==null||cursor.isEmpty())break;
   }
   return out;
  }catch(Forbidden error){throw error;}
  catch(IOException error){set(State.ERROR,reasonOf(error));throw error;}
 }

 /* Chat (cuenta bot) y canjes (cuenta del canal principal): EventSub por WebSocket, uno por cuenta. */
 private interface Plan{void reset();void sync(Socket socket,String session)throws IOException;}
 @Override public void setChannels(List<Channel> channels){wanted=List.copyOf(channels);var s=chatSocket;if(s!=null&&s.session!=null&&!closed)executor.execute(()->s.sync());}
 @Override public void listen(Consumer<ChatMessage> onMessage,Consumer<Redemption> onRedemption){
  chat=onMessage;redeem=onRedemption;set(State.CONNECTING,"");
  chatSocket=new Socket(bot,true,new Plan(){
   public void reset(){subscribed.clear();lastTry.clear();}
   public void sync(Socket socket,String session)throws IOException{syncChat(socket,session);}
  });chatSocket.start(()->{loadBot();});
  if(!broadcaster.exists()){redemptions=false;NickLog.warn.accept("Zian Manager streamer: puntos del canal apagados: falta config/zianmanager/secrets/"+BROADCASTER_FILE);}
  else (redemptionSocket=new Socket(broadcaster,false,new Plan(){
   public void reset(){}
   public void sync(Socket socket,String session){syncRedemptions(session);}
  })).start(()->broadcaster.loadSecrets(bot.clientId.isEmpty()?null:bot));
 }
 private interface Loader{void load()throws IOException;}
 /** Suscribe el chat de cada canal que falta (un fallo en uno no afecta a los demás; se reintenta cada 5 minutos). */
 private void syncChat(Socket socket,String session)throws IOException{
  String me=bot.user();var all=wanted;resolve(all);long now=System.currentTimeMillis();
  for(var c:all){
   if(subscribed.contains(c.login()))continue;
   var last=lastTry.get(c.login());if(last!=null&&now-last<RETRY_MS)continue;lastTry.put(c.login(),now);
   var cond=new JsonObject();cond.addProperty("broadcaster_user_id",ids.get(c.login()));cond.addProperty("user_id",me);
   try{subscription(bot,"channel.chat.message",cond,session);subscribed.add(c.login());lastTry.remove(c.login());}
   catch(IOException error){NickLog.warn.accept("Zian Manager streamer: no se pudo escuchar el chat de "+c.login()+": "+error.getMessage());}
  }
  if(!subscribed.isEmpty()){socket.attempt=0;set(State.CONNECTED,"");}
  else if(!all.isEmpty())set(State.ERROR,K+"chat_none");
 }
 private void syncRedemptions(String session){
  try{
   String me=broadcaster.user();
   if(!mainChannel.equals(broadcaster.login)){redemptions=false;NickLog.warn.accept("Zian Manager streamer: puntos del canal apagados: el token de "+BROADCASTER_FILE+" no es del canal "+mainChannel);return;}
   var cond=new JsonObject();cond.addProperty("broadcaster_user_id",me);subscription(broadcaster,"channel.channel_points_custom_reward_redemption.add",cond,session);redemptions=true;
  }catch(IOException error){redemptions=false;NickLog.warn.accept("Zian Manager streamer: puntos del canal apagados (¿falta el scope channel:read:redemptions?): "+clean(error.getMessage()));}
 }
 private void subscription(Account account,String type,JsonObject condition,String sessionId)throws IOException{
  var transport=new JsonObject();transport.addProperty("method","websocket");transport.addProperty("session_id",sessionId);
  var req=new JsonObject();req.addProperty("type",type);req.addProperty("version","1");req.add("condition",condition);req.add("transport",transport);
  account.call("/eventsub/subscriptions",req.toString(),1);
 }
 private final class Socket{
  final Account account;final boolean primary;final Plan plan;
  volatile WebSocket ws;volatile String session;volatile long lastMessage;volatile int keepalive=10,attempt;volatile ScheduledFuture<?> reconnecting;volatile boolean up;
  Socket(Account account,boolean primary,Plan plan){this.account=account;this.primary=primary;this.plan=plan;}
  void problem(Reason reason){if(primary)set(State.ERROR,reason);else{redemptions=false;NickLog.warn.accept("Zian Manager streamer: puntos del canal apagados: "+clean(reason.getMessage()));}}
  void start(Loader loader){
   executor.scheduleWithFixedDelay(this::watchdog,5,5,TimeUnit.SECONDS);
   executor.execute(()->boot(loader,null));
  }
  /** Carga los secretos y abre el WebSocket; si faltan o están mal, reintenta con la misma espera creciente (así basta con poner el archivo, sin reiniciar). */
  void boot(Loader loader,String lastProblem){
   if(closed)return;
   try{loader.load();}
   catch(IOException error){
    String message=error.getMessage();if(!Objects.equals(message,lastProblem))problem(reasonOf(error));
    try{executor.schedule(()->boot(loader,message),Math.min(60,1L<<Math.min(attempt++,6)),TimeUnit.SECONDS);}catch(RejectedExecutionException ignored){}
    return;
   }
   connect(wsUrl,false);
  }
  void connect(String url,boolean moving){
   if(closed)return;
   try{http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(10)).buildAsync(URI.create(url),new Handler(this,moving)).whenComplete((w,error)->{if(error!=null){problem(fail("chat_open",(error.getCause()==null?error:error.getCause()).getClass().getSimpleName()));if(!moving)reconnect();}});}
   catch(RuntimeException error){problem(fail("chat_open_plain"));reconnect();}
  }
  void reconnect(){
   if(closed)return;var old=reconnecting;if(old!=null&&old.getDelay(TimeUnit.MILLISECONDS)>0)return;
   long wait=Math.min(60,1L<<Math.min(attempt++,6));session=null;up=false;
   if(primary&&status.state()!=State.ERROR)set(State.CONNECTING,"");
   reconnecting=executor.schedule(()->connect(wsUrl,false),wait,TimeUnit.SECONDS);
  }
  void watchdog(){
   if(closed||!up)return;
   if(System.currentTimeMillis()-lastMessage>(keepalive*2L+5)*1000){problem(fail("chat_silent"));var w=ws;ws=null;up=false;if(w!=null)w.abort();reconnect();}
  }
  void sync(){
   var id=session;if(id==null||closed)return;
   try{plan.sync(this,id);}catch(IOException error){problem(reasonOf(error));var w=ws;ws=null;up=false;if(w!=null)w.abort();reconnect();}
  }
  void lost(WebSocket w){if(closed||ws!=w)return;ws=null;up=false;if(primary&&status.state()==State.CONNECTED)set(State.CONNECTING,"");reconnect();}
  void close(){var w=ws;ws=null;up=false;if(w!=null)w.abort();}
 }
 private volatile long lastUnreadable;
 private final class Handler implements WebSocket.Listener{
  private final Socket socket;private final boolean moving;private final StringBuilder buffer=new StringBuilder();
  Handler(Socket socket,boolean moving){this.socket=socket;this.moving=moving;}
  @Override public void onOpen(WebSocket w){socket.lastMessage=System.currentTimeMillis();if(!moving&&socket.ws==null)socket.ws=w;w.request(1);}
  @Override public CompletionStage<?> onText(WebSocket w,CharSequence data,boolean last){
   buffer.append(data);
   if(last){
    var text=buffer.toString();buffer.setLength(0);String type="?";
    try{var message=JsonParser.parseString(text).getAsJsonObject();try{type=message.getAsJsonObject("metadata").get("message_type").getAsString();}catch(RuntimeException ignored){}handle(w,message);}
    catch(RuntimeException error){unreadable(type,error);}
   }
   w.request(1);return null;
  }
  /** Un mensaje ilegible se descarta, pero se avisa como mucho una vez por minuto: solo el tipo y la clase del error, nunca el contenido. */
  private void unreadable(String type,RuntimeException error){
   long now=System.currentTimeMillis();if(now-lastUnreadable<60_000)return;lastUnreadable=now;
   NickLog.warn.accept("Zian Manager streamer: mensaje de EventSub ilegible descartado (tipo "+clean(type)+", "+error.getClass().getSimpleName()+")");
  }
  private void handle(WebSocket w,JsonObject message){
   socket.lastMessage=System.currentTimeMillis();
   String type=message.getAsJsonObject("metadata").get("message_type").getAsString();var payload=message.has("payload")?message.getAsJsonObject("payload"):new JsonObject();
   switch(type){
    case "session_welcome"->{
     var s=payload.getAsJsonObject("session");if(s.has("keepalive_timeout_seconds")&&!s.get("keepalive_timeout_seconds").isJsonNull())socket.keepalive=Math.max(10,s.get("keepalive_timeout_seconds").getAsInt());
     if(moving){var old=socket.ws;socket.ws=w;socket.up=true;if(old!=null&&old!=w)old.sendClose(WebSocket.NORMAL_CLOSURE,"reconnect");socket.attempt=0;if(socket.primary)set(State.CONNECTED,"");}
     else{socket.ws=w;socket.up=true;socket.plan.reset();socket.session=s.get("id").getAsString();executor.execute(socket::sync);}
    }
    case "session_reconnect"->socket.connect(payload.getAsJsonObject("session").get("reconnect_url").getAsString(),true);
    case "notification"->{
     var type2=payload.getAsJsonObject("subscription").get("type").getAsString();var e=payload.getAsJsonObject("event");
     if(type2.equals("channel.chat.message")){var l=chat;if(l!=null)l.accept(new ChatMessage(e.get("broadcaster_user_login").getAsString().toLowerCase(Locale.ROOT),e.get("chatter_user_id").getAsString(),e.get("chatter_user_login").getAsString(),e.getAsJsonObject("message").get("text").getAsString()));}
     else if(type2.equals("channel.channel_points_custom_reward_redemption.add")){var l=redeem;if(l!=null)l.accept(new Redemption(e.get("user_id").getAsString(),e.get("user_login").getAsString(),e.getAsJsonObject("reward").get("title").getAsString()));}
    }
    case "revocation"->{if(!socket.primary)redemptions=false;else{set(State.ERROR,K+"revoked");w.abort();if(socket.ws==w)socket.ws=null;socket.reconnect();}}
    default->{/* session_keepalive y desconocidos: solo cuentan como señal de vida */}
   }
  }
  @Override public CompletionStage<?> onClose(WebSocket w,int code,String reason){socket.lost(w);return null;}
  @Override public void onError(WebSocket w,Throwable error){socket.lost(w);}
 }
 @Override public void close(){
  closed=true;chat=null;redeem=null;var s=chatSocket;if(s!=null)s.close();var r=redemptionSocket;if(r!=null)r.close();executor.shutdownNow();http.shutdownNow();bot.accessToken="";broadcaster.accessToken="";set(State.OFF,"");
 }
}
