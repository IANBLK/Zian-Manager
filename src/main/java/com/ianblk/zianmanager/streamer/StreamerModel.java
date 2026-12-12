package com.ianblk.zianmanager.streamer;
import com.ianblk.zianmanager.nick.*;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.function.IntUnaryOperator;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
/** Modo streamer sin Minecraft: configuración con copias y deshacer, vínculos por código, tiempo de visualización y cola de drops. Se usa solo desde el hilo del servidor. */
public final class StreamerModel{
 public static final long POLL_MS=60_000;
 public static final String MODULE="streamer";
 /** Qué existe hoy en el servidor (lo aporta el mod): objetos y comandos permitidos por la lista blanca. */
 public record Env(Predicate<String> itemExists,Predicate<String> commandAllowed){}
 public record Linked(UUID player,String login,UUID replacedPlayer){}
 /** queued: jugadores a los que este sondeo les ha encolado drops nuevos. */
 public record PollOutcome(boolean live,boolean wentLive,boolean wentOffline,Set<UUID> queued){}
 private final StreamerStore store;private final StreamerLinks links;private final PendingDrops pending;private final LinkCodes codes;private final NickHistory history;private final LongSupplier clock;private final IntUnaryOperator random;private final WatchTime watch=new WatchTime(POLL_MS);
 private volatile boolean live;
 public StreamerModel(Path configFile,Path dataDir,Path backups,Path log,LongSupplier clock){this(configFile,dataDir,backups,log,clock,new LinkCodes(),new java.util.Random()::nextInt);}
 public StreamerModel(Path configFile,Path dataDir,Path backups,Path log,LongSupplier clock,LinkCodes codes,IntUnaryOperator random){
  store=new StreamerStore(configFile);links=new StreamerLinks(dataDir.resolve(StreamerLinks.NAME));pending=new PendingDrops(dataDir.resolve("pending"));this.codes=codes;history=new NickHistory(backups,log,clock,MODULE);this.clock=clock;this.random=random;
 }
 public StreamerStore store(){return store;}
 public StreamerConfig config(){return store.config();}
 public StreamerLinks links(){return links;}
 public PendingDrops pending(){return pending;}
 public boolean live(){return live;}
 public static NickException error(String key,String fallback,Object... args){return new NickException(NickProblem.of(key,fallback,args));}
 private static NickException needOp4(){return error("zianmanager.streamer.err.need_op4","Solo un OP de nivel 4 puede cambiar los drops de tipo comando.");}
 /** Jugador vinculado a la cuenta del propio canal (el streamer), o null. */
 public UUID streamer(String platform){return links.byLogin(platform,config().channel());}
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
 /** Un mensaje del chat: si es «!zian CÓDIGO» con un código vigente, vincula esa cuenta al jugador (sustituye el vínculo anterior de ambos lados). */
 public Optional<Linked> onChat(String platform,StreamPlatform.ChatMessage message)throws NickException{
  var code=codeIn(message.text());if(code==null||message.userId()==null||message.userId().isEmpty())return Optional.empty();
  long now=clock.getAsLong();var player=codes.peek(code,now);if(player==null)return Optional.empty();
  var previous=links.byAccount(platform,message.userId());var link=new StreamerLinks.Link(platform,message.userId(),message.login(),now);
  links.update(s->{var l=new HashMap<>(s.links());if(previous!=null)l.remove(previous);l.put(player,link);return new StreamerLinks.State(l,s.seconds());});
  codes.consume(code);
  history.log(player,platform+":"+message.login(),"vincular cuenta "+platform+" "+message.login()+" ("+message.userId()+") a "+player+(previous!=null&&!previous.equals(player)?" (antes vinculada a "+previous+")":""));
  return Optional.of(new Linked(player,message.login(),previous!=null&&!previous.equals(player)?previous:null));
 }
 public boolean unlink(UUID player,NickService.Actor actor)throws NickException{
  var old=links.get(player);if(old==null)return false;
  links.update(s->{var l=new HashMap<>(s.links());l.remove(player);var q=new HashMap<>(s.seconds());q.remove(player);return new StreamerLinks.State(l,q);});
  history.log(actor.uuid(),actor.name(),"desvincular cuenta "+old.platform()+" "+old.login()+" de "+player);return true;
 }

 /* Tiempo de visualización y sorteo. */
 /** Un sondeo: suma el tiempo a quien está en el chat y vinculado, sortea los drops ganados y los guarda en la cola (primero la cola y después el contador, así un fallo nunca pierde un drop). */
 public PollOutcome onPoll(boolean nowLive,Collection<StreamPlatform.Chatter> chatters,String platform,long now){
  boolean was=live;live=nowLive;var out=new HashSet<UUID>();var cfg=config();
  long secs=watch.step(now,nowLive);
  if(secs>0&&!cfg.drops().isEmpty()&&links.blocked()==null){
   var delta=new HashSet<UUID>();for(var c:chatters){var id=links.byAccount(platform,c.id());if(id!=null)delta.add(id);}
   var seconds=new HashMap<>(links.state().seconds());long per=cfg.intervalSeconds();
   for(var id:delta){
    long total=seconds.getOrDefault(id,0L)+secs;int won=(int)Math.min(total/per,PendingDrops.MAX_PER_PLAYER);long rest=total%per;
    if(won>0){
     var entries=new ArrayList<PendingDrops.Entry>();
     for(int i=0;i<won;i++){var d=cfg.pick(random);entries.add(new PendingDrops.Entry(UUID.randomUUID().toString(),d.id(),d.item(),d.count(),d.command(),now));}
     try{pending.add(id,entries);out.add(id);}
     catch(NickException error){/* no cabe o no se puede guardar: no se gasta el tiempo, se reintenta en el próximo sondeo */NickLog.error.accept("[ZIAN-AUDIT] module=streamer op=queue player="+id+" result=FAILED reason="+error.getMessage());rest=Math.min(total,per);}
    }
    seconds.put(id,rest);
   }
   if(!delta.isEmpty())try{links.update(s->new StreamerLinks.State(s.links(),seconds));}catch(NickException error){NickLog.error.accept("[ZIAN-AUDIT] module=streamer op=save-time result=FAILED reason="+error.getMessage());}
  }
  return new PollOutcome(nowLive,nowLive&&!was,!nowLive&&was,out);
 }
}
