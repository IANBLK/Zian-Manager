package com.ianblk.zianmanager.quest;
import com.google.gson.*;
import com.ianblk.zianmanager.core.AtomicJson;
import com.ianblk.zianmanager.nick.*;
import com.ianblk.zianmanager.storage.StorageFiles;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.UnaryOperator;
/** Progreso por jugador: un archivo world/data/zianmanager/quest_progress/<uuid>.json (versión 1). Un archivo dañado o de versión futura solo bloquea a ese jugador y nunca se sobrescribe. */
public final class QuestProgress{
 public static final int VERSION=1;
 public static final String LEGACY="quest_progress.json";
 public record Active(int step,long since){}
 public record Done(int count,long last){}
 public record Player(Map<String,Active> active,Map<String,Done> done){
  public static final Player EMPTY=new Player(Map.of(),Map.of());
  public Player{active=Map.copyOf(active);done=Map.copyOf(done);}
 }
 private static final String CORRUPT="El archivo %s está dañado y no se tocará; revísalo o restaura una copia en config/zianmanager/config-backups.";
 private final Path dir;private final Map<UUID,Player> players=new ConcurrentHashMap<>();private final Map<UUID,NickProblem> bad=new ConcurrentHashMap<>();private volatile NickProblem blocked;
 public QuestProgress(Path dir){this(dir,null);}
 /** legacy: el quest_progress.json único de la versión anterior; se lee una vez, se reparte en archivos por jugador y se renombra a .migrated. */
 public QuestProgress(Path dir,Path legacy){
  this.dir=dir;
  try(var files=StorageFiles.exists(dir)?StorageFiles.list(dir):java.util.stream.Stream.<Path>empty()){
   for(var f:files.toList()){
    String name=f.getFileName().toString();if(!name.endsWith(".json"))continue;
    UUID id;try{id=UUID.fromString(name.substring(0,name.length()-5));}catch(IllegalArgumentException ignored){continue;}
    try{var json=NickFiles.read(f,VERSION);if(json!=null)players.put(id,parsePlayer(json));}
    catch(NickException error){bad.put(id,error.problem());NickLog.error.accept("[ZIAN-AUDIT] module=misiones op=load-progress player="+id+" result=BLOCKED reason="+error.getMessage());}
    catch(RuntimeException error){bad.put(id,NickProblem.of("zianmanager.nick.err.file_corrupt",CORRUPT,name));NickLog.error.accept("[ZIAN-AUDIT] module=misiones op=load-progress player="+id+" result=BLOCKED reason="+error);}
   }
  }catch(IOException|RuntimeException error){blocked=NickProblem.of("zianmanager.nick.err.file_corrupt",CORRUPT,dir.getFileName().toString());NickLog.error.accept("[ZIAN-AUDIT] module=misiones op=load-progress result=BLOCKED reason="+error);}
  if(blocked==null&&legacy!=null)migrate(legacy);
 }
 private void migrate(Path legacy){
  try{
   if(!StorageFiles.exists(legacy))return;
   var json=NickFiles.read(legacy,VERSION);if(json==null)return;
   var all=json.has("players")?json.getAsJsonObject("players"):new JsonObject();var moved=new HashMap<UUID,Player>();
   for(var e:all.entrySet())moved.put(UUID.fromString(e.getKey()),parsePlayer(e.getValue().getAsJsonObject()));
   for(var e:moved.entrySet()){if(players.containsKey(e.getKey())||bad.containsKey(e.getKey()))continue;AtomicJson.writeEncoded(file(e.getKey()),toJson(e.getValue()));players.put(e.getKey(),e.getValue());}
   StorageFiles.move(legacy,legacy.resolveSibling(legacy.getFileName()+".migrated"),StandardCopyOption.REPLACE_EXISTING);
   NickLog.warn.accept("[ZIAN-AUDIT] module=misiones op=migrate-progress result=DONE players="+moved.size());
  }catch(NickException error){blocked=error.problem();NickLog.error.accept("[ZIAN-AUDIT] module=misiones op=migrate-progress result=BLOCKED reason="+error.getMessage()+"; el archivo anterior se conserva");}
  catch(IOException|RuntimeException error){blocked=NickProblem.of("zianmanager.nick.err.file_corrupt",CORRUPT,legacy.getFileName().toString());NickLog.error.accept("[ZIAN-AUDIT] module=misiones op=migrate-progress result=BLOCKED reason="+error+"; el archivo anterior se conserva");}
 }
 private Path file(UUID id){return dir.resolve(id+".json");}
 static Player parsePlayer(JsonObject o){
  var active=new HashMap<String,Active>();var done=new HashMap<String,Done>();
  if(o.has("active"))for(var a:o.getAsJsonObject("active").entrySet()){var v=a.getValue().getAsJsonObject();int step=v.get("step").getAsInt();if(step<0)throw new IllegalArgumentException("paso negativo");active.put(a.getKey(),new Active(step,v.has("since")?v.get("since").getAsLong():0));}
  if(o.has("done"))for(var a:o.getAsJsonObject("done").entrySet()){var v=a.getValue().getAsJsonObject();done.put(a.getKey(),new Done(Math.max(1,v.get("count").getAsInt()),v.has("last")?v.get("last").getAsLong():0));}
  return new Player(active,done);
 }
 static String toJson(Player p){
  var root=new JsonObject();root.addProperty("version",VERSION);var a=new JsonObject();var d=new JsonObject();
  new TreeMap<>(p.active()).forEach((q,v)->{var x=new JsonObject();x.addProperty("step",v.step());x.addProperty("since",v.since());a.add(q,x);});
  new TreeMap<>(p.done()).forEach((q,v)->{var x=new JsonObject();x.addProperty("count",v.count());x.addProperty("last",v.last());d.add(q,x);});
  root.add("active",a);root.add("done",d);return AtomicJson.GSON.toJson(root);
 }
 /** Problema global (la carpeta no se pudo leer); null si todo bien. */
 public NickProblem blocked(){return blocked;}
 /** Problema que afecta a este jugador (global o de su archivo); null si puede jugar. */
 public NickProblem blocked(UUID player){var b=blocked;return b!=null?b:bad.get(player);}
 public Player get(UUID player){return players.getOrDefault(player,Player.EMPTY);}
 public int size(){return players.size();}
 /** Escribe el archivo del jugador con el cambio y solo si sale bien actualiza la memoria. */
 public synchronized void update(UUID player,UnaryOperator<Player> change)throws NickException{
  var b=blocked(player);if(b!=null)throw new NickException(b);
  var next=change.apply(get(player));
  try{AtomicJson.writeEncoded(file(player),toJson(next));}catch(IOException error){throw new NickException(NickProblem.of("zianmanager.nick.err.write","No se pudo guardar %s; no se cambió nada. Revisa el disco y los permisos.",player+".json"),error);}
  players.put(player,next);
 }
}
