package com.ianblk.zianmanager.streamer;
import com.google.gson.*;
import com.ianblk.zianmanager.core.AtomicJson;
import com.ianblk.zianmanager.nick.*;
import com.ianblk.zianmanager.storage.StorageFiles;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
/** Cola de drops por jugador: un archivo world/data/zianmanager/streamer/pending/<uuid>.json (versión 1). Sirve también para jugadores desconectados. Un archivo dañado o de versión futura solo bloquea a ese jugador. */
public final class PendingDrops{
 public static final int VERSION=1,MAX_PER_PLAYER=200;
 /** Copia del drop tal como se sorteó (item+count o command), para que cambiar la configuración después no altere lo que ya se ganó. */
 public record Entry(String id,String drop,String item,int count,String command,long at){public boolean isCommand(){return !command.isEmpty();}}
 private static final String CORRUPT="El archivo %s está dañado y no se tocará; revísalo o restaura una copia en config/zianmanager/config-backups.";
 private final Path dir;private final Map<UUID,List<Entry>> queues=new ConcurrentHashMap<>();private final Map<UUID,NickProblem> bad=new ConcurrentHashMap<>();private volatile NickProblem all;
 public PendingDrops(Path dir){
  this.dir=dir;
  try(var files=StorageFiles.exists(dir)?StorageFiles.list(dir):java.util.stream.Stream.<Path>empty()){
   for(var f:files.toList()){
    String name=f.getFileName().toString();if(!name.endsWith(".json"))continue;
    UUID id;try{id=UUID.fromString(name.substring(0,name.length()-5));}catch(IllegalArgumentException ignored){continue;}
    try{var json=NickFiles.read(f,VERSION);if(json!=null){var list=parse(json);if(!list.isEmpty())queues.put(id,list);}}
    catch(NickException error){bad.put(id,error.problem());NickLog.error.accept("[ZIAN-AUDIT] module=streamer op=load-pending player="+id+" result=BLOCKED reason="+error.getMessage());}
    catch(RuntimeException error){bad.put(id,NickProblem.of("zianmanager.nick.err.file_corrupt",CORRUPT,name));NickLog.error.accept("[ZIAN-AUDIT] module=streamer op=load-pending player="+id+" result=BLOCKED reason="+error);}
   }
  }catch(IOException|RuntimeException error){all=NickProblem.of("zianmanager.streamer.err.pending_unreadable","No se pudo leer la carpeta de colas de drops (%s); no se guardará ninguna cola hasta arreglarla y reiniciar.",error.getClass().getSimpleName());NickLog.error.accept("[ZIAN-AUDIT] module=streamer op=load-pending result=BLOCKED reason="+error);}
 }
 static List<Entry> parse(JsonObject json){
  var out=new ArrayList<Entry>();
  if(json.has("drops"))for(var e:json.getAsJsonArray("drops")){
   var o=e.getAsJsonObject();var x=new Entry(o.get("id").getAsString(),o.get("drop").getAsString(),o.has("item")?o.get("item").getAsString():"",o.has("count")?o.get("count").getAsInt():0,o.has("command")?o.get("command").getAsString():"",o.has("at")?o.get("at").getAsLong():0);
   if(x.command().isEmpty()&&(x.item().isEmpty()||x.count()<1))throw new IllegalArgumentException("entrega inválida");out.add(x);
  }
  return out;
 }
 static String toJson(List<Entry> list){
  var root=new JsonObject();root.addProperty("version",VERSION);var a=new JsonArray();
  for(var x:list){var o=new JsonObject();o.addProperty("id",x.id());o.addProperty("drop",x.drop());if(x.isCommand())o.addProperty("command",x.command());else{o.addProperty("item",x.item());o.addProperty("count",x.count());}o.addProperty("at",x.at());a.add(o);}
  root.add("drops",a);return AtomicJson.GSON.toJson(root);
 }
 private Path file(UUID id){return dir.resolve(id+".json");}
 public List<Entry> get(UUID player){return queues.getOrDefault(player,List.of());}
 public int size(UUID player){return get(player).size();}
 public Set<UUID> players(){return Set.copyOf(queues.keySet());}
 public NickProblem blocked(UUID player){var b=bad.get(player);return b!=null?b:all;}
 /** Motivo por el que no se puede escribir ninguna cola (carpeta ilegible al arrancar), o null. */
 public NickProblem blockedAll(){return all;}
 private void write(UUID player,List<Entry> next)throws NickException{
  var b=blocked(player);if(b!=null)throw new NickException(b);
  try{if(next.isEmpty())StorageFiles.deleteIfExists(file(player));else AtomicJson.writeEncoded(file(player),toJson(next));}
  catch(IOException error){throw new NickException(NickProblem.of("zianmanager.nick.err.write","No se pudo guardar %s; no se cambió nada. Revisa el disco y los permisos.",player+".json"),error);}
  if(next.isEmpty())queues.remove(player);else queues.put(player,List.copyOf(next));
 }
 /** Añade al final de la cola y guarda. Falla (sin cambiar nada) si no cabe o no se puede escribir. */
 public synchronized void add(UUID player,List<Entry> more)throws NickException{
  var next=new ArrayList<>(get(player));next.addAll(more);
  if(next.size()>MAX_PER_PLAYER)throw new NickException(NickProblem.of("zianmanager.streamer.err.queue_full","La cola de drops de %s está llena (200).",player.toString()));
  write(player,next);
 }
 /** Quita y devuelve el primero, guardando antes la cola sin él: si falla la escritura no se entrega nada. null si no hay. */
 public synchronized Entry pop(UUID player)throws NickException{
  var list=get(player);if(list.isEmpty())return null;
  write(player,new ArrayList<>(list.subList(1,list.size())));return list.get(0);
 }
}
