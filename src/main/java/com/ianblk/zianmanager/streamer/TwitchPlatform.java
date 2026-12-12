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
 * Twitch con solo java.net.http: Helix (directos, espectadores del chat, ids), refresco del token y chat/canjes por EventSub WebSocket.
 * Un solo token, el del canal principal (ZIANBLK). Para leer los espectadores de otro canal, ese token debe ser moderador de él (Helix da 403 -> {@link Forbidden}).
 * Los secretos viven en config/zianmanager/secrets/twitch.json (client_id, client_secret, refresh_token) y NUNCA se muestran ni se registran:
 * todo texto que sale de aquí (estado, excepciones, registro) pasa por {@link #clean}. Solo se reescribe refresh_token, de forma atómica.
 * Scopes del token: moderator:read:chatters user:read:chat channel:read:redemptions (sin el último solo faltan los canjes).
 */
public final class TwitchPlatform implements StreamPlatform{
 public static final String API="https://api.twitch.tv/helix",TOKEN_URL="https://id.twitch.tv/oauth2/token",WS_URL="wss://eventsub.wss.twitch.tv/ws";
 private static final Duration TIMEOUT=Duration.ofSeconds(15);
 private static final long RETRY_MS=5*60_000L;
 private final Path secretsFile;private final String mainChannel,api,tokenUrl,wsUrl;private final HttpClient http;
 private final ScheduledExecutorService executor=Executors.newSingleThreadScheduledExecutor(r->{var t=new Thread(r,"zian-streamer-twitch");t.setDaemon(true);return t;});
 private volatile String clientId="",clientSecret="",refreshToken="",accessToken="",userId;
 private final Map<String,String> ids=new ConcurrentHashMap<>();
 private volatile Status status=new Status(State.OFF,"");private volatile boolean closed,redemptions=true;
 private volatile Consumer<ChatMessage> chat;private volatile Consumer<Redemption> redeem;private volatile List<Channel> wanted=List.of();
 private volatile WebSocket socket;private volatile String session;private volatile long lastMessage;private volatile int keepaliveSeconds=10,attempt;private volatile ScheduledFuture<?> reconnecting;
 private final Set<String> subscribed=ConcurrentHashMap.newKeySet();private final Map<String,Long> lastTry=new ConcurrentHashMap<>();private volatile boolean redemptionSubscribed;
 public TwitchPlatform(Path secretsFile,String mainChannel){this(secretsFile,mainChannel,API,TOKEN_URL,WS_URL,HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build());}
 TwitchPlatform(Path secretsFile,String mainChannel,String api,String tokenUrl,String wsUrl,HttpClient http){this.secretsFile=secretsFile;this.mainChannel=mainChannel;this.api=api;this.tokenUrl=tokenUrl;this.wsUrl=wsUrl;this.http=http;}
 @Override public String name(){return "twitch";}
 @Override public Status status(){return status;}
 @Override public boolean redemptionsAvailable(){return redemptions;}
 private void set(State state,String detail){var next=new Status(state,clean(detail));if(!next.equals(status)&&state==State.ERROR)NickLog.warn.accept("Zian Manager streamer: Twitch "+next.detail());status=next;}

 /** Quita de un texto cualquier secreto conocido y lo deja corto y en una línea. */
 String clean(String text){
  if(text==null)return "";var out=text;
  for(var s:new String[]{clientSecret,refreshToken,accessToken,clientId})if(s!=null&&s.length()>3)out=out.replace(s,"***");
  out=out.replaceAll("(?i)(access_token|refresh_token|client_secret|authorization|bearer)([\"'=: ]+)[A-Za-z0-9_\\-.]{8,}","$1$2***").replaceAll("\\s+"," ").trim();
  return out.length()>160?out.substring(0,160)+"…":out;
 }
 private IOException fail(String message){return new IOException(clean(message));}

 /** Lee el archivo de secretos; el mensaje de error nombra el campo que falta, nunca su valor. */
 synchronized void loadSecrets()throws IOException{
  JsonObject json;
  try{json=AtomicJson.read(secretsFile,JsonObject.class,null);}catch(IOException|RuntimeException error){throw fail("el archivo de secretos no se puede leer");}
  if(json==null)throw fail("falta el archivo de secretos config/zianmanager/secrets/"+secretsFile.getFileName());
  String[] values=new String[3];String[] fields={"client_id","client_secret","refresh_token"};
  for(int i=0;i<3;i++){try{values[i]=json.has(fields[i])?json.get(fields[i]).getAsString().trim():"";}catch(RuntimeException error){values[i]="";}if(values[i].isEmpty())throw fail("falta el campo "+fields[i]+" en el archivo de secretos");}
  clientId=values[0];clientSecret=values[1];refreshToken=values[2];
 }
 private static String form(Map<String,String> values){var b=new StringBuilder();values.forEach((k,v)->{if(b.length()>0)b.append('&');b.append(URLEncoder.encode(k,StandardCharsets.UTF_8)).append('=').append(URLEncoder.encode(v,StandardCharsets.UTF_8));});return b.toString();}
 private JsonObject body(HttpResponse<String> response){try{return JsonParser.parseString(response.body()).getAsJsonObject();}catch(RuntimeException error){return new JsonObject();}}
 private String message(JsonObject o){return o.has("message")&&o.get("message").isJsonPrimitive()?o.get("message").getAsString():"";}
 private HttpResponse<String> send(HttpRequest request)throws IOException{
  try{return http.send(request,HttpResponse.BodyHandlers.ofString());}
  catch(InterruptedException error){Thread.currentThread().interrupt();throw fail("interrumpido");}
  catch(IOException error){throw fail("sin conexión con Twitch ("+error.getClass().getSimpleName()+")");}
 }

 /** Pide un access token nuevo. Si Twitch cambia el refresh_token, lo guarda en el archivo de secretos (atómico, sin tocar el resto). */
 synchronized void refresh()throws IOException{
  if(clientId.isEmpty())loadSecrets();
  var request=HttpRequest.newBuilder(URI.create(tokenUrl)).timeout(TIMEOUT).header("Content-Type","application/x-www-form-urlencoded")
   .POST(HttpRequest.BodyPublishers.ofString(form(Map.of("client_id",clientId,"client_secret",clientSecret,"grant_type","refresh_token","refresh_token",refreshToken)))).build();
  var response=send(request);var json=body(response);
  if(response.statusCode()!=200||!json.has("access_token"))throw fail("no se pudo renovar el token (HTTP "+response.statusCode()+" "+message(json)+"); revisa el archivo de secretos");
  accessToken=json.get("access_token").getAsString();
  if(json.has("refresh_token")){
   String next=json.get("refresh_token").getAsString();
   if(!next.isEmpty()&&!next.equals(refreshToken)){
    refreshToken=next;
    try{var file=AtomicJson.read(secretsFile,JsonObject.class,new JsonObject());file.addProperty("refresh_token",next);AtomicJson.write(secretsFile,file);}
    catch(IOException|RuntimeException error){throw fail("Twitch cambió el refresh_token y no se pudo guardar en el archivo de secretos; actualízalo a mano");}
   }
  }
 }
 private JsonObject call(String path,String json,int attempts)throws IOException{
  if(accessToken.isEmpty())refresh();
  var builder=HttpRequest.newBuilder(URI.create(api+path)).timeout(TIMEOUT).header("Authorization","Bearer "+accessToken).header("Client-Id",clientId);
  if(json==null)builder.GET();else builder.header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(json));
  var response=send(builder.build());
  if(response.statusCode()==401&&attempts>0){accessToken="";refresh();return call(path,json,attempts-1);}
  var out=body(response);
  if(response.statusCode()==403)throw new Forbidden(clean("Twitch respondió HTTP 403 "+message(out)));
  if(response.statusCode()/100!=2)throw fail("Twitch respondió HTTP "+response.statusCode()+" "+message(out));
  return out;
 }
 private JsonObject get(String path)throws IOException{return call(path,null,1);}
 private static String q(String s){return URLEncoder.encode(s,StandardCharsets.UTF_8);}
 private JsonArray data(JsonObject o){return o.has("data")&&o.get("data").isJsonArray()?o.getAsJsonArray("data"):new JsonArray();}
 private synchronized String user()throws IOException{
  if(userId==null){var d=data(get("/users"));if(d.isEmpty())throw fail("Twitch no conoce al usuario del token");userId=d.get(0).getAsJsonObject().get("id").getAsString();}
  return userId;
 }
 /** Ids de los canales dados (los que no se conocen se piden juntos, hasta 100 por llamada). */
 private void resolve(Collection<Channel> channels)throws IOException{
  var missing=new ArrayList<String>();
  for(var c:channels){if(!c.id().isEmpty())ids.put(c.login(),c.id());else if(!ids.containsKey(c.login()))missing.add(c.login());}
  for(int i=0;i<missing.size();i+=100){
   var path=new StringBuilder("/users?");for(var l:missing.subList(i,Math.min(missing.size(),i+100)))path.append("login=").append(q(l)).append('&');
   for(var e:data(get(path.toString())))ids.put(e.getAsJsonObject().get("login").getAsString().toLowerCase(Locale.ROOT),e.getAsJsonObject().get("id").getAsString());
  }
 }
 private String idOf(Channel c)throws IOException{resolve(List.of(c));var id=ids.get(c.login());if(id==null)throw fail("Twitch no conoce el canal "+c.login());return id;}

 @Override public Set<String> live(List<Channel> channels)throws IOException{
  try{
   var out=new HashSet<String>();
   for(int i=0;i<channels.size();i+=100){
    var path=new StringBuilder("/streams?first=100");for(var c:channels.subList(i,Math.min(channels.size(),i+100)))path.append("&user_login=").append(q(c.login()));
    for(var e:data(get(path.toString()))){var o=e.getAsJsonObject();if("live".equals(o.has("type")?o.get("type").getAsString():""))out.add(o.get("user_login").getAsString().toLowerCase(Locale.ROOT));}
   }
   if(status.state()==State.ERROR&&socket!=null)set(State.CONNECTED,"");
   return out;
  }catch(IOException error){set(State.ERROR,error.getMessage());throw error;}
 }
 @Override public List<Chatter> chatters(Channel channel)throws IOException{
  try{
   String broadcaster=idOf(channel),moderator=user();var out=new ArrayList<Chatter>();String cursor=null;
   for(int page=0;page<50;page++){
    var o=get("/chatters?broadcaster_id="+q(broadcaster)+"&moderator_id="+q(moderator)+"&first=1000"+(cursor==null?"":"&after="+q(cursor)));
    for(var e:data(o)){var c=e.getAsJsonObject();out.add(new Chatter(c.get("user_id").getAsString(),c.get("user_login").getAsString()));}
    cursor=o.has("pagination")&&o.getAsJsonObject("pagination").has("cursor")?o.getAsJsonObject("pagination").get("cursor").getAsString():null;
    if(cursor==null||cursor.isEmpty())break;
   }
   return out;
  }catch(Forbidden error){throw error;}
  catch(IOException error){set(State.ERROR,error.getMessage());throw error;}
 }

 /* Chat y canjes: EventSub por WebSocket. keepalive y reconexión con espera creciente; session_reconnect abre el nuevo antes de cerrar el viejo. */
 @Override public void setChannels(List<Channel> channels){wanted=List.copyOf(channels);if(session!=null&&!closed)executor.execute(this::sync);}
 @Override public void listen(Consumer<ChatMessage> onMessage,Consumer<Redemption> onRedemption){
  chat=onMessage;redeem=onRedemption;set(State.CONNECTING,"");
  executor.scheduleWithFixedDelay(this::watchdog,5,5,TimeUnit.SECONDS);
  executor.execute(()->{try{loadSecrets();}catch(IOException error){set(State.ERROR,error.getMessage());return;}connect(wsUrl,false);});
 }
 private void connect(String url,boolean moving){
  if(closed)return;
  try{http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(10)).buildAsync(URI.create(url),new Handler(moving)).whenComplete((ws,error)->{if(error!=null){set(State.ERROR,"no se pudo abrir el chat ("+(error.getCause()==null?error:error.getCause()).getClass().getSimpleName()+")");if(!moving)scheduleReconnect();}});}
  catch(RuntimeException error){set(State.ERROR,"no se pudo abrir el chat");scheduleReconnect();}
 }
 private void scheduleReconnect(){
  if(closed)return;var old=reconnecting;if(old!=null&&old.getDelay(TimeUnit.MILLISECONDS)>0)return;
  long wait=Math.min(60,1L<<Math.min(attempt++,6));session=null;
  if(status.state()!=State.ERROR)set(State.CONNECTING,"");
  reconnecting=executor.schedule(()->connect(wsUrl,false),wait,TimeUnit.SECONDS);
 }
 private void watchdog(){
  if(closed||status.state()!=State.CONNECTED)return;
  if(System.currentTimeMillis()-lastMessage>(keepaliveSeconds*2L+5)*1000){set(State.ERROR,"el chat dejó de responder; reconectando");var ws=socket;socket=null;if(ws!=null)ws.abort();scheduleReconnect();}
 }
 private void subscription(String type,JsonObject condition,String sessionId)throws IOException{
  var transport=new JsonObject();transport.addProperty("method","websocket");transport.addProperty("session_id",sessionId);
  var req=new JsonObject();req.addProperty("type",type);req.addProperty("version","1");req.add("condition",condition);req.add("transport",transport);
  call("/eventsub/subscriptions",req.toString(),1);
 }
 /** Suscribe el chat de cada canal que falta (un fallo en uno no afecta a los demás; se reintenta cada 5 minutos) y, una vez por sesión, los canjes del canal principal. */
 private void sync(){
  var id=session;if(id==null||closed)return;
  try{
   String me=user();var all=wanted;resolve(all);long now=System.currentTimeMillis();boolean main=false;
   for(var c:all){
    if(subscribed.contains(c.login())){if(c.login().equalsIgnoreCase(mainChannel))main=true;continue;}
    var last=lastTry.get(c.login());if(last!=null&&now-last<RETRY_MS)continue;lastTry.put(c.login(),now);
    var cond=new JsonObject();cond.addProperty("broadcaster_user_id",ids.get(c.login()));cond.addProperty("user_id",me);
    try{subscription("channel.chat.message",cond,id);subscribed.add(c.login());lastTry.remove(c.login());if(c.login().equalsIgnoreCase(mainChannel))main=true;}
    catch(IOException error){NickLog.warn.accept("Zian Manager streamer: no se pudo escuchar el chat de "+c.login()+": "+error.getMessage());}
   }
   if(main&&!redemptionSubscribed){
    redemptionSubscribed=true;var cond=new JsonObject();cond.addProperty("broadcaster_user_id",ids.get(mainChannel.toLowerCase(Locale.ROOT)));
    try{subscription("channel.channel_points_custom_reward_redemption.add",cond,id);}
    catch(IOException error){redemptions=false;NickLog.warn.accept("Zian Manager streamer: sin canjes de puntos (¿falta el scope channel:read:redemptions?): "+error.getMessage());}
   }
   if(subscribed.size()>0){attempt=0;set(State.CONNECTED,"");}
   else if(!all.isEmpty())set(State.ERROR,"no se pudo escuchar ningún chat");
  }catch(IOException error){set(State.ERROR,"no se pudo suscribir al chat: "+error.getMessage());var ws=socket;socket=null;if(ws!=null)ws.abort();scheduleReconnect();}
 }
 private final class Handler implements WebSocket.Listener{
  private final boolean moving;private final StringBuilder buffer=new StringBuilder();
  Handler(boolean moving){this.moving=moving;}
  @Override public void onOpen(WebSocket ws){lastMessage=System.currentTimeMillis();if(!moving&&socket==null)socket=ws;ws.request(1);}
  @Override public CompletionStage<?> onText(WebSocket ws,CharSequence data,boolean last){
   buffer.append(data);
   if(last){var text=buffer.toString();buffer.setLength(0);try{handle(ws,JsonParser.parseString(text).getAsJsonObject());}catch(RuntimeException error){/* mensaje ilegible: se ignora */}}
   ws.request(1);return null;
  }
  private void handle(WebSocket ws,JsonObject message){
   lastMessage=System.currentTimeMillis();
   String type=message.getAsJsonObject("metadata").get("message_type").getAsString();var payload=message.has("payload")?message.getAsJsonObject("payload"):new JsonObject();
   switch(type){
    case "session_welcome"->{
     var s=payload.getAsJsonObject("session");if(s.has("keepalive_timeout_seconds")&&!s.get("keepalive_timeout_seconds").isJsonNull())keepaliveSeconds=Math.max(10,s.get("keepalive_timeout_seconds").getAsInt());
     if(moving){var old=socket;socket=ws;if(old!=null&&old!=ws)old.sendClose(WebSocket.NORMAL_CLOSURE,"reconnect");attempt=0;set(State.CONNECTED,"");}
     else{socket=ws;subscribed.clear();lastTry.clear();redemptionSubscribed=false;session=s.get("id").getAsString();executor.execute(TwitchPlatform.this::sync);}
    }
    case "session_reconnect"->connect(payload.getAsJsonObject("session").get("reconnect_url").getAsString(),true);
    case "notification"->{
     var type2=payload.getAsJsonObject("subscription").get("type").getAsString();var e=payload.getAsJsonObject("event");
     if(type2.equals("channel.chat.message")){var l=chat;if(l!=null)l.accept(new ChatMessage(e.get("broadcaster_user_login").getAsString().toLowerCase(Locale.ROOT),e.get("chatter_user_id").getAsString(),e.get("chatter_user_login").getAsString(),e.getAsJsonObject("message").get("text").getAsString()));}
     else if(type2.equals("channel.channel_points_custom_reward_redemption.add")){var l=redeem;if(l!=null)l.accept(new Redemption(e.get("user_id").getAsString(),e.get("user_login").getAsString(),e.getAsJsonObject("reward").get("title").getAsString()));}
    }
    case "revocation"->{var t=payload.getAsJsonObject("subscription").get("type").getAsString();if(t.startsWith("channel.channel_points")){redemptions=false;}else{set(State.ERROR,"Twitch revocó la suscripción al chat");ws.abort();if(socket==ws)socket=null;scheduleReconnect();}}
    default->{/* session_keepalive y desconocidos: solo cuentan como señal de vida */}
   }
  }
  @Override public CompletionStage<?> onClose(WebSocket ws,int code,String reason){lost(ws);return null;}
  @Override public void onError(WebSocket ws,Throwable error){lost(ws);}
  private void lost(WebSocket ws){if(closed||socket!=ws)return;socket=null;if(status.state()==State.CONNECTED)set(State.CONNECTING,"");scheduleReconnect();}
 }
 @Override public void close(){
  closed=true;chat=null;redeem=null;var ws=socket;socket=null;if(ws!=null)ws.abort();executor.shutdownNow();accessToken="";set(State.OFF,"");
 }
}
