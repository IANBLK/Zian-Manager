package com.ianblk.zianmanager.nick;
import com.google.gson.JsonObject;
import com.ianblk.zianmanager.core.AtomicJson;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
/** uuid → apodo, con índice en memoria (uuid→apodo y apodo en minúsculas→uuid) para consultas O(1). Si el archivo no se puede leer, no se escribe nada. */
public final class NickStore{
 public static final int VERSION=1;
 public static final String NAME="nicks.json";
 public record Entry(String nick,UUID setBy,long setAt){}
 private static final UUID NOBODY=new UUID(0,0);
 private final Path file;
 private final Map<UUID,Entry> byUuid=new ConcurrentHashMap<>();
 private final Map<String,UUID> byNick=new ConcurrentHashMap<>();
 private volatile NickProblem blocked;
 public NickStore(Path file){this.file=file;load();}
 private void load(){
  try{var json=NickFiles.read(file,VERSION);if(json!=null)apply(parse(json,NAME));}
  catch(NickException error){blocked=error.problem();NickLog.error.accept("[ZIAN-AUDIT] module=apodos op=load result=BLOCKED reason="+error.getMessage());}
 }
 /** Acepta la versión 0 (sin campo version, apodos como texto plano) y la 1. */
 static Map<UUID,Entry> parse(JsonObject json,String name)throws NickException{
  var out=new LinkedHashMap<UUID,Entry>();var seen=new HashSet<String>();
  try{
   var nicks=json.getAsJsonObject("nicks");if(nicks==null)throw new IllegalArgumentException("sin nicks");
   for(var e:nicks.entrySet()){
    var uuid=UUID.fromString(e.getKey());String nick;UUID by=NOBODY;long at=0;
    if(e.getValue().isJsonPrimitive())nick=e.getValue().getAsString();
    else{var o=e.getValue().getAsJsonObject();nick=o.get("nick").getAsString();if(o.has("setBy"))by=UUID.fromString(o.get("setBy").getAsString());if(o.has("setAt"))at=o.get("setAt").getAsLong();}
    if(!nick.matches("[A-Za-z0-9_]{"+NickRules.MIN+","+NickRules.MAX+"}")||!seen.add(nick.toLowerCase(Locale.ROOT)))throw new IllegalArgumentException("apodo inválido o repetido");
    out.put(uuid,new Entry(nick,by,at));
   }
  }catch(RuntimeException error){throw new NickException(NickProblem.of("zianmanager.nick.err.file_corrupt","El archivo %s está dañado y no se tocará; revísalo o restaura una copia en config/zianmanager/config-backups.",name),error);}
  return out;
 }
 private void apply(Map<UUID,Entry> entries){byUuid.clear();byNick.clear();entries.forEach((u,e)->{byUuid.put(u,e);byNick.put(e.nick().toLowerCase(Locale.ROOT),u);});}
 public NickProblem blocked(){return blocked;}
 private void writable()throws NickException{var b=blocked;if(b!=null)throw new NickException(b);}
 public String nick(UUID player){var e=byUuid.get(player);return e==null?null:e.nick();}
 public Entry entry(UUID player){return byUuid.get(player);}
 public UUID owner(String lowerNick){return byNick.get(lowerNick);}
 public int size(){return byUuid.size();}
 public Map<UUID,String> nicks(){var out=new HashMap<UUID,String>();byUuid.forEach((u,e)->out.put(u,e.nick()));return out;}
 public Map<UUID,Entry> all(){return new TreeMap<>(byUuid);}
 public synchronized String toJson(){return toJson(byUuid);}
 static String toJson(Map<UUID,Entry> entries){
  var root=new JsonObject();root.addProperty("version",VERSION);var nicks=new JsonObject();
  new TreeMap<>(entries).forEach((u,e)->{var o=new JsonObject();o.addProperty("nick",e.nick());o.addProperty("setBy",e.setBy().toString());o.addProperty("setAt",e.setAt());nicks.add(u.toString(),o);});
  root.add("nicks",nicks);return AtomicJson.GSON.toJson(root);
 }
 public void requireWritable()throws NickException{writable();}
 /** Primero escribe el archivo y solo si sale bien actualiza la memoria. */
 public synchronized void put(UUID player,Entry entry)throws NickException{
  writable();var next=new HashMap<>(byUuid);next.put(player,entry);write(next);
  var old=byUuid.put(player,entry);if(old!=null)byNick.remove(old.nick().toLowerCase(Locale.ROOT));byNick.put(entry.nick().toLowerCase(Locale.ROOT),player);
 }
 public synchronized Entry remove(UUID player)throws NickException{
  writable();var old=byUuid.get(player);if(old==null)return null;var next=new HashMap<>(byUuid);next.remove(player);write(next);
  byUuid.remove(player);byNick.remove(old.nick().toLowerCase(Locale.ROOT));return old;
 }
 /** Para deshacer: valida el texto, lo escribe y reemplaza la memoria; devuelve los jugadores cuyo apodo cambió. */
 public synchronized Set<UUID> restore(String json)throws NickException{
  writable();Map<UUID,Entry> next;
  try{next=parse(com.google.gson.JsonParser.parseString(json).getAsJsonObject(),NAME);}catch(RuntimeException error){throw new NickException(NickProblem.of("zianmanager.nick.err.file_corrupt","El archivo %s está dañado y no se tocará; revísalo o restaura una copia en config/zianmanager/config-backups.",NAME),error);}
  write(next);var changed=new HashSet<UUID>();
  for(var u:byUuid.keySet())if(!Objects.equals(nickOf(next,u),nick(u)))changed.add(u);
  for(var u:next.keySet())if(!Objects.equals(nickOf(next,u),nick(u)))changed.add(u);
  apply(next);return changed;
 }
 private static String nickOf(Map<UUID,Entry> map,UUID u){var e=map.get(u);return e==null?null:e.nick();}
 private void write(Map<UUID,Entry> entries)throws NickException{
  try{AtomicJson.writeEncoded(file,toJson(entries));}catch(IOException error){throw new NickException(NickProblem.of("zianmanager.nick.err.write","No se pudo guardar %s; no se cambió nada. Revisa el disco y los permisos.",NAME),error);}
 }
}
