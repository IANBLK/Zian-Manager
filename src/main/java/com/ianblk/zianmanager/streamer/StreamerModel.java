package com.ianblk.zianmanager.streamer;
import com.ianblk.zianmanager.nick.*;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.function.IntUnaryOperator;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
/** Modo streamer sin Minecraft: configuración con copias y deshacer, vínculos por código, tiempo de visualización y cola de drops. Se usa desde el hilo del servidor; solo channels() se lee también desde el hilo de sondeo (es seguro: el estado de los vínculos es inmutable y volátil). */
public final class StreamerModel{
 public static final long POLL_MS=60_000;public static final int MAX_CHANNELS=99;
 public static final String MODULE="streamer";
 /** Qué existe hoy en el servidor (lo aporta el mod): objetos y comandos permitidos por la lista blanca. */
 public record Env(Predicate<String> itemExists,Predicate<String> commandAllowed){}
 public record Linked(UUID player,String login,UUID replacedPlayer){}
 /** Lo que se vio en un sondeo: canales en directo y espectadores de cada uno. */
 public record Sample(Set<String> live,Map<String,List<StreamPlatform.Chatter>> chatters){}
 /** queued: jugadores a los que este sondeo les ha encolado premios nuevos. full: jugadores cuya cola llena se avisa ahora por primera vez (una sola vez hasta que su cola baje a la mitad). */
 public record PollOutcome(Set<String> live,Set<String> wentLive,Set<String> wentOffline,Set<UUID> queued,Set<UUID> full){}
 public record Redeemed(UUID player,PendingDrops.Entry entry){}
 private final StreamerStore store;private final StreamerLinks links;private final PendingDrops pending;private final LinkCodes codes;private final NickHistory history;private final LongSupplier clock;private final IntUnaryOperator random;private final WatchTime watch=new WatchTime(POLL_MS);
 private final Set<UUID> fullWarned=new HashSet<>();private volatile Set<String> live=Set.of();private volatile Map<String,Set<UUID>> watching=Map.of();
 public StreamerModel(Path configFile,Path dataDir,Path backups,Path log,LongSupplier clock){this(configFile,dataDir,backups,log,clock,new LinkCodes(),new java.util.Random()::nextInt);}
 public StreamerModel(Path configFile,Path dataDir,Path backups,Path log,LongSupplier clock,LinkCodes codes,IntUnaryOperator random){
  store=new StreamerStore(configFile);links=new StreamerLinks(dataDir.resolve(StreamerLinks.NAME));pending=new PendingDrops(dataDir.resolve("pending"));this.codes=codes;history=new NickHistory(backups,log,clock,MODULE);this.clock=clock;this.random=random;
 }
 public StreamerStore store(){return store;}
 public StreamerConfig config(){return store.config();}
 public StreamerLinks links(){return links;}
 public PendingDrops pending(){return pending;}
 public Set<String> live(){return live;}
 public static NickException error(String key,String fallback,Object... args){return new NickException(NickProblem.of(key,fallback,args));}
 private static NickException needOp4(){return error("zianmanager.streamer.err.need_op4","Solo un OP de nivel 4 puede cambiar los drops de tipo comando.");}
 /** Jugador vinculado a la cuenta de ese canal (su streamer), o null. */
 public UUID owner(String platform,String channel){return links.byLogin(platform,channel);}
 /** Canales vigilados: el principal (siempre) y los registrados por creadores con Twitch vinculado. */
 public List<StreamPlatform.Channel> channels(String platform){
  var out=new LinkedHashMap<String,StreamPlatform.Channel>();String main=config().channel().toLowerCase(Locale.ROOT);var mainOwner=links.byLogin(platform,main);
  out.put(main,new StreamPlatform.Channel(mainOwner==null?"":links.get(mainOwner).accountId(),main));
  for(var id:links.state().channels()){var l=links.get(id);if(l!=null&&l.platform().equals(platform))out.putIfAbsent(l.login().toLowerCase(Locale.ROOT),new StreamPlatform.Channel(l.accountId(),l.login().toLowerCase(Locale.ROOT)));}
  return List.copyOf(out.values());
 }
 public boolean watched(String platform,String login){return login!=null&&channels(platform).stream().anyMatch(c->c.login().equalsIgnoreCase(login));}
 /** Jugadores cuyo canal está en directo ahora (reciben visión nocturna). */
 public Set<UUID> liveStreamers(String platform){var out=new HashSet<UUID>();for(var c:live){var id=links.byLogin(platform,c);if(id!=null)out.add(id);}return out;}
 public boolean usesCommand(String command){return config().commands().contains(command);}

 /* Configuración: cada cambio hace copia previa rotada, escribe de forma atómica y deja una línea en el registro común. */
 private interface Run{void run()throws NickException;}
 private void change(NickService.Actor actor,String content,String summary,Run run)throws NickException{
  java.nio.file.Path copy;
  try{copy=history.backup(StreamerConfig.NAME,content);}catch(IOException error){throw new NickException(NickProblem.of("zianmanager.nick.err.backup","No se pudo usar la copia previa de %s; no se cambió nada. Revisa el disco y los permisos.",StreamerConfig.NAME),error);}
  try{run.run();}catch(NickException error){history.drop(copy);throw error;}
  history.log(actor.uuid(),actor.name(),summary);
 }
 /** op4: el actor es OP 4 comprobado en el servidor en esta misma acción; cambiar los comandos de los drops lo exige. */
 public void save(NickService.Actor actor,StreamerConfig next,Env env,boolean op4,String summary)throws NickException{
  store.requireWritable();
  if(!op4&&!config().commands().equals(next.commands()))throw needOp4();
  var problem=next.problem(env.itemExists(),env.commandAllowed());if(problem!=null)throw new NickException(problem);
  change(actor,store.toJson(),summary,()->store.set(next));
 }
 /** Restaura la copia más reciente de la configuración y la consume. Nunca deja un comando que ya no está permitido. */
 public void undo(NickService.Actor actor,Env env,boolean op4)throws NickException{
  Optional<NickHistory.Backup> latest;
  try{latest=history.latest(Set.of(StreamerConfig.NAME));}catch(IOException error){throw new NickException(NickProblem.of("zianmanager.nick.err.backup","No se pudo usar la copia previa de %s; no se cambió nada. Revisa el disco y los permisos.","copias"),error);}
  if(latest.isEmpty())throw error("zianmanager.nick.err.nothing_to_undo","No hay ningún cambio que deshacer.");
  store.requireWritable();var b=latest.get();var next=store.parseBackup(b.content());
  for(var c:next.commands())if(!env.commandAllowed().test(c))throw error("zianmanager.streamer.err.undo_commands","No se puede deshacer: la copia usa el comando «%s», que ya no está en la lista blanca.",c);
  if(!op4&&!config().commands().equals(next.commands()))throw needOp4();
  store.set(next);history.drop(b.path());history.log(actor.uuid(),actor.name(),"deshacer último cambio ("+b.name()+")");
 }

 /* Vinculación por código. */
 public String issueCode(UUID player){return codes.issue(player,clock.getAsLong());}
 private static String codeIn(String text){
  if(text==null)return null;var t=text.trim();if(t.length()<6||!t.regionMatches(true,0,"!zian",0,5)||!(t.length()==5||Character.isWhitespace(t.charAt(5))))return null;
  var rest=t.substring(5).trim();return rest.length()==LinkCodes.LENGTH?rest:null;
 }
 /** Un mensaje del chat de un canal vigilado: si es «!zian CÓDIGO» con un código vigente, vincula esa cuenta al jugador (sustituye el vínculo anterior de ambos lados y quita el canal registrado que dependía de él). */
 public Optional<Linked> onChat(String platform,StreamPlatform.ChatMessage message)throws NickException{
  var code=codeIn(message.text());if(code==null||message.userId()==null||message.userId().isEmpty()||!watched(platform,message.channel()))return Optional.empty();
  long now=clock.getAsLong();var player=codes.peek(code,now);if(player==null)return Optional.empty();
  var previous=links.byAccount(platform,message.userId());var link=new StreamerLinks.Link(platform,message.userId(),message.login(),now);
  links.update(s->{var l=new HashMap<>(s.links());var c=new HashSet<>(s.channels());if(previous!=null){l.remove(previous);c.remove(previous);}l.put(player,link);c.remove(player);return new StreamerLinks.State(l,s.seconds(),c);});
  codes.consume(code);
  history.log(player,platform+":"+message.login(),"vincular cuenta "+platform+" "+message.login()+" ("+message.userId()+") a "+player+(previous!=null&&!previous.equals(player)?" (antes vinculada a "+previous+")":""));
  return Optional.of(new Linked(player,message.login(),previous!=null&&!previous.equals(player)?previous:null));
 }
 public boolean unlink(UUID player,NickService.Actor actor)throws NickException{
  var old=links.get(player);if(old==null)return false;
  links.update(s->{var l=new HashMap<>(s.links());l.remove(player);var q=new HashMap<>(s.seconds());q.remove(player);var c=new HashSet<>(s.channels());c.remove(player);return new StreamerLinks.State(l,q,c);});
  history.log(actor.uuid(),actor.name(),"desvincular cuenta "+old.platform()+" "+old.login()+" de "+player);return true;
 }
 /** Registra como canal vigilado la cuenta vinculada del jugador. Quien llama ya comprobó el permiso de creador o de admin. */
 public void registerChannel(UUID player,NickService.Actor actor,String platform)throws NickException{
  var l=links.get(player);if(l==null)throw error("zianmanager.streamer.err.need_link","Primero vincula tu cuenta de Twitch con /zianmanager streamer vincular.");
  if(l.login().equalsIgnoreCase(config().channel())||links.state().channels().contains(player))throw error("zianmanager.streamer.err.channel_exists","Ese canal ya está registrado.");
  if(links.state().channels().size()>=MAX_CHANNELS)throw error("zianmanager.streamer.err.channel_full","Ya hay 99 canales registrados; quita alguno antes.");
  links.update(s->{var c=new HashSet<>(s.channels());c.add(player);return new StreamerLinks.State(s.links(),s.seconds(),c);});
  history.log(actor.uuid(),actor.name(),"registrar canal "+l.login()+" de "+player);
 }
 public void removeChannel(UUID player,NickService.Actor actor)throws NickException{
  if(!links.state().channels().contains(player))throw error("zianmanager.streamer.err.channel_missing","Ese canal no está registrado.");
  var l=links.get(player);links.update(s->{var c=new HashSet<>(s.channels());c.remove(player);return new StreamerLinks.State(s.links(),s.seconds(),c);});
  history.log(actor.uuid(),actor.name(),"quitar canal "+(l==null?"?":l.login())+" de "+player);
 }

 /* Tiempo de visualización, sorteo, canjes. */
 private PendingDrops.Entry entry(StreamerConfig.Drop d,String label,long now){return new PendingDrops.Entry(UUID.randomUUID().toString(),label,d.item(),d.count(),d.command(),now);}
 /** Premios de un intervalo cumplido: todos los fijos y, con la probabilidad configurada, un drop sorteado. */
 private List<PendingDrops.Entry> interval(StreamerConfig cfg,long now){
  var out=new ArrayList<PendingDrops.Entry>();
  for(var d:cfg.fixed())out.add(entry(d,"fixed."+d.id(),now));
  if(!cfg.drops().isEmpty()&&random.applyAsInt(100)<cfg.dropChance()){var d=cfg.pick(random);if(d!=null)out.add(entry(d,d.id(),now));}
  return out;
 }
 /** Un sondeo: suma el tiempo a quien está en el chat de un canal en directo y vinculado (una sola vez aunque esté en varios; el streamer no gana en su propio canal), y encola los premios ganados (primero la cola y después el contador, así un fallo nunca pierde un premio). */
 public PollOutcome onPoll(Sample sample,String platform,long now){
  var cfg=config();var was=live;var nowLive=Set.copyOf(sample.live());
  var wentLive=new TreeSet<>(nowLive);wentLive.removeAll(was);var wentOffline=new TreeSet<>(was);wentOffline.removeAll(nowLive);
  live=nowLive;var out=new HashSet<UUID>();var full=new HashSet<UUID>();fullWarned.removeIf(id->pending.size(id)<PendingDrops.MAX_PER_PLAYER/2);var seen=new HashMap<String,Set<UUID>>();var viewers=new HashSet<UUID>();
  for(var channel:nowLive){
    var owner=links.byLogin(platform,channel);var here=new HashSet<UUID>();
    for(var c:sample.chatters().getOrDefault(channel,List.of())){var id=links.byAccount(platform,c.id());if(id!=null&&!id.equals(owner))here.add(id);}
    seen.put(channel,here);viewers.addAll(here);
  }
  watching=seen;
  long secs=watch.step(now,!nowLive.isEmpty());
  if(secs>0&&(!cfg.drops().isEmpty()||!cfg.fixed().isEmpty())&&links.blocked()==null&&!viewers.isEmpty()){
   var seconds=new HashMap<>(links.state().seconds());long per=cfg.intervalSeconds();var queued=new LinkedHashMap<UUID,List<PendingDrops.Entry>>();var back=new HashMap<UUID,Long>();
   for(var id:viewers){
    long total=seconds.getOrDefault(id,0L)+secs;int won=(int)Math.min(total/per,50);long rest=total%per;
    if(won>0){
     var entries=new ArrayList<PendingDrops.Entry>();for(int i=0;i<won;i++)entries.addAll(interval(cfg,now));
     if(!entries.isEmpty()){queued.put(id,entries);back.put(id,Math.min(total,per));}
    }
    seconds.put(id,rest);
   }
   /* primero el contador con los segundos descontados y después la cola: si el servidor cae entre las dos escrituras se pierde como mucho un drop, nunca se duplica */
   boolean saved=true;
   try{links.update(s->new StreamerLinks.State(s.links(),seconds,s.channels()));}catch(NickException error){saved=false;NickLog.error.accept("[ZIAN-AUDIT] module=streamer op=save-time result=FAILED reason="+error.getMessage());}
   if(saved){
    var refund=new HashMap<UUID,Long>();
    for(var q:queued.entrySet()){
     var id=q.getKey();
     try{pending.add(id,q.getValue());out.add(id);}
     catch(NickException error){
      refund.put(id,back.get(id));
      if(pending.size(id)+q.getValue().size()>PendingDrops.MAX_PER_PLAYER){if(fullWarned.add(id))full.add(id);}
      else NickLog.error.accept("[ZIAN-AUDIT] module=streamer op=queue player="+id+" result=FAILED reason="+error.getMessage());
     }
    }
    if(!refund.isEmpty()){
     try{links.update(s->{var m=new HashMap<>(s.seconds());m.putAll(refund);return new StreamerLinks.State(s.links(),m,s.channels());});}
     catch(NickException error){NickLog.error.accept("[ZIAN-AUDIT] module=streamer op=refund-time result=LOST players="+refund.keySet()+" reason="+error.getMessage());}
    }
   }
  }
  return new PollOutcome(nowLive,wentLive,wentOffline,out,full);
 }
 /** Canje de puntos: null si ningún canje configurado tiene ese título; con el jugador sin vincular devuelve player=null (se ignora). Si está vinculado, el premio entra en su cola. */
 public Redeemed redeem(String platform,StreamPlatform.Redemption r)throws NickException{
  var match=config().redemptions().stream().filter(x->x.title().equals(r.title())).findFirst();if(match.isEmpty())return null;
  var player=links.byAccount(platform,r.userId());if(player==null)return new Redeemed(null,null);
  var e=entry(match.get().reward(),"points."+match.get().reward().id(),clock.getAsLong());pending.add(player,List.of(e));return new Redeemed(player,e);
 }
 /** Sorteo de un admin: un jugador vinculado que está viendo ahora un canal en directo (el dado o cualquiera) recibe un drop sorteado. */
 public Redeemed draw(String channel)throws NickException{
  var pool=new TreeSet<UUID>();
  for(var e:watching.entrySet())if(channel==null||e.getKey().equalsIgnoreCase(channel))pool.addAll(e.getValue());
  if(pool.isEmpty())throw error("zianmanager.streamer.err.draw_none","No hay ningún jugador vinculado viendo un canal en directo.");
  var d=config().pick(random);if(d==null)throw error("zianmanager.streamer.err.draw_no_drops","No hay drops configurados para sortear.");
  var player=new ArrayList<>(pool).get(random.applyAsInt(pool.size()));var e=entry(d,"draw."+d.id(),clock.getAsLong());pending.add(player,List.of(e));return new Redeemed(player,e);
 }
}
