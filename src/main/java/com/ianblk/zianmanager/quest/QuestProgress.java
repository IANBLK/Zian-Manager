package com.ianblk.zianmanager.quest;
import com.google.gson.*;
import com.ianblk.zianmanager.core.AtomicJson;
import com.ianblk.zianmanager.nick.*;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.function.UnaryOperator;
/** Progreso por jugador (world/data/zianmanager/quest_progress.json, versión 1, ligado al UUID). Si el archivo está dañado o es de una versión futura no se escribe nada. */
public final class QuestProgress{
 public static final int VERSION=1;
 public static final String NAME="quest_progress.json";
 public record Active(int step,long since){}
 public record Done(int count,long last){}
 public record Player(Map<String,Active> active,Map<String,Done> done){
  public static final Player EMPTY=new Player(Map.of(),Map.of());
  public Player{active=Map.copyOf(active);done=Map.copyOf(done);}
 }
 private static final String CORRUPT="El archivo %s está dañado y no se tocará; revísalo o restaura una copia en config/zianmanager/config-backups.";
 private final Path file;private volatile Map<UUID,Player> players=Map.of();private volatile NickProblem blocked;
 public QuestProgress(Path file){
  this.file=file;
  try{var json=NickFiles.read(file,VERSION);if(json!=null)players=parse(json);}
  catch(NickException error){blocked=error.problem();NickLog.error.accept("[ZIAN-AUDIT] module=misiones op=load-progress result=BLOCKED reason="+error.getMessage());}
  catch(RuntimeException error){blocked=NickProblem.of("zianmanager.nick.err.file_corrupt",CORRUPT,NAME);NickLog.error.accept("[ZIAN-AUDIT] module=misiones op=load-progress result=BLOCKED reason="+error);}
 }
 static Map<UUID,Player> parse(JsonObject json){
  var out=new HashMap<UUID,Player>();var all=json.has("players")?json.getAsJsonObject("players"):new JsonObject();
  for(var e:all.entrySet()){
   var o=e.getValue().getAsJsonObject();var active=new HashMap<String,Active>();var done=new HashMap<String,Done>();
   if(o.has("active"))for(var a:o.getAsJsonObject("active").entrySet()){var v=a.getValue().getAsJsonObject();int step=v.get("step").getAsInt();if(step<0)throw new IllegalArgumentException("paso negativo");active.put(a.getKey(),new Active(step,v.has("since")?v.get("since").getAsLong():0));}
   if(o.has("done"))for(var a:o.getAsJsonObject("done").entrySet()){var v=a.getValue().getAsJsonObject();done.put(a.getKey(),new Done(Math.max(1,v.get("count").getAsInt()),v.has("last")?v.get("last").getAsLong():0));}
   out.put(UUID.fromString(e.getKey()),new Player(active,done));
  }
  return out;
 }
 static String toJson(Map<UUID,Player> map){
  var root=new JsonObject();root.addProperty("version",VERSION);var all=new JsonObject();
  new TreeMap<>(map).forEach((id,p)->{
   if(p.active().isEmpty()&&p.done().isEmpty())return;var o=new JsonObject();var a=new JsonObject();var d=new JsonObject();
   new TreeMap<>(p.active()).forEach((q,v)->{var x=new JsonObject();x.addProperty("step",v.step());x.addProperty("since",v.since());a.add(q,x);});
   new TreeMap<>(p.done()).forEach((q,v)->{var x=new JsonObject();x.addProperty("count",v.count());x.addProperty("last",v.last());d.add(q,x);});
   o.add("active",a);o.add("done",d);all.add(id.toString(),o);
  });
  root.add("players",all);return AtomicJson.GSON.toJson(root);
 }
 public NickProblem blocked(){return blocked;}
 public Player get(UUID player){return players.getOrDefault(player,Player.EMPTY);}
 public int size(){return players.size();}
 /** Escribe el archivo con el cambio y solo si sale bien actualiza la memoria. */
 public synchronized void update(UUID player,UnaryOperator<Player> change)throws NickException{
  var b=blocked;if(b!=null)throw new NickException(b);
  var next=new HashMap<>(players);next.put(player,change.apply(get(player)));
  try{AtomicJson.writeEncoded(file,toJson(next));}catch(IOException error){throw new NickException(NickProblem.of("zianmanager.nick.err.write","No se pudo guardar %s; no se cambió nada. Revisa el disco y los permisos.",NAME),error);}
  players=next;
 }
}
