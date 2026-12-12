package com.ianblk.zianmanager.skin;
import com.google.gson.*;
import com.ianblk.zianmanager.core.AtomicJson;
import com.ianblk.zianmanager.nick.*;
import com.ianblk.zianmanager.storage.StorageFiles;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;
/** Almacén de skins propias: world/data/zianmanager/skins/index.json (versión 1) y un PNG por id. Si el índice está dañado o es de una versión futura no se escribe nada (falla cerrado). */
public final class SkinStore{
 public static final int VERSION=1;
 public static final String NAME="skins-index.json";
 public static final String PREFIX="custom_";
 public static final Pattern ID=Pattern.compile("custom_[a-z0-9_]{1,40}");
 public enum State{PENDING,APPROVED}
 public record Who(UUID uuid,String name){}
 public record Entry(String id,String name,boolean slim,State state,Who uploadedBy,Who approvedBy,String sha256,String at){
  public Entry with(boolean slim){return new Entry(id,name,slim,state,uploadedBy,approvedBy,sha256,at);}
  public Entry approved(Who by){return new Entry(id,name,slim,State.APPROVED,uploadedBy,by,sha256,at);}
 }
 private static final String CORRUPT="El archivo %s está dañado y no se tocará; revísalo o restaura una copia en config/zianmanager/config-backups.";
 private record Cached(String sha,byte[] data){}
 private static final int CACHE_MAX=64;
 /* bytes ya verificados por id+sha: las peticiones de los clientes no tocan el disco; se vacía en cualquier escritura o borrado */
 private final Map<String,Cached> cache=new java.util.concurrent.ConcurrentHashMap<>();
 private final Path dir,index;private volatile Map<String,Entry> skins=Map.of();private volatile NickProblem blocked;
 public SkinStore(Path dir){
  this.dir=dir;index=dir.resolve("index.json");
  try{var json=NickFiles.read(index,VERSION);if(json!=null)skins=Collections.unmodifiableMap(parse(json));}
  catch(NickException error){blocked=error.problem();NickLog.error.accept("[ZIAN-AUDIT] module=skins op=load result=BLOCKED reason="+error.getMessage());}
  catch(RuntimeException error){blocked=NickProblem.of("zianmanager.nick.err.file_corrupt",CORRUPT,"index.json");NickLog.error.accept("[ZIAN-AUDIT] module=skins op=load result=BLOCKED reason="+error);}
 }
 public NickProblem blocked(){return blocked;}
 public void requireWritable()throws NickException{var b=blocked;if(b!=null)throw new NickException(b);}
 public Map<String,Entry> all(){return skins;}
 public Entry get(String id){return skins.get(id);}
 public Path png(String id){return dir.resolve(id+".png");}
 /** El archivo de formato anterior (sin "version") se lee igual; al escribir queda con versión 1. */
 static Map<String,Entry> parse(JsonObject json){
  var out=new LinkedHashMap<String,Entry>();
  if(json.has("skins"))for(var e:json.getAsJsonArray("skins")){
   var o=e.getAsJsonObject();String id=o.get("id").getAsString();
   if(!ID.matcher(id).matches()||out.containsKey(id))throw new IllegalArgumentException("id de skin inválido: "+id);
   String name=o.get("name").getAsString(),sha=o.get("sha256").getAsString();
   if(name.isBlank()||name.length()>32||!sha.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("skin inválida: "+id);
   var state=State.valueOf(o.get("state").getAsString().toUpperCase(Locale.ROOT));
   out.put(id,new Entry(id,name,o.get("slim").getAsBoolean(),state,who(o,"uploadedBy"),who(o,"approvedBy"),sha,o.has("at")?o.get("at").getAsString():""));
  }
  return out;
 }
 private static Who who(JsonObject o,String key){
  if(!o.has(key)||o.get(key).isJsonNull())return null;var w=o.getAsJsonObject(key);
  return new Who(UUID.fromString(w.get("uuid").getAsString()),w.get("name").getAsString());
 }
 private static JsonObject json(Who w){if(w==null)return null;var o=new JsonObject();o.addProperty("uuid",w.uuid().toString());o.addProperty("name",w.name());return o;}
 static String toJson(Map<String,Entry> map){
  var root=new JsonObject();root.addProperty("version",VERSION);var list=new JsonArray();
  map.values().stream().sorted(Comparator.comparing(Entry::id)).forEach(s->{
   var o=new JsonObject();o.addProperty("id",s.id());o.addProperty("name",s.name());o.addProperty("slim",s.slim());o.addProperty("state",s.state().name().toLowerCase(Locale.ROOT));
   o.add("uploadedBy",json(s.uploadedBy()));o.add("approvedBy",json(s.approvedBy()));o.addProperty("sha256",s.sha256());o.addProperty("at",s.at());list.add(o);
  });
  root.add("skins",list);return AtomicJson.GSON.toJson(root);
 }
 public String toJson(){return toJson(skins);}
 public Map<String,Entry> parseBackup(String json)throws NickException{
  try{return parse(JsonParser.parseString(json).getAsJsonObject());}
  catch(RuntimeException error){throw new NickException(NickProblem.of("zianmanager.nick.err.file_corrupt",CORRUPT,NAME),error);}
 }
 /** Guarda el PNG de forma atómica (archivo temporal y movimiento). */
 public void writePng(String id,byte[] data)throws NickException{
  cache.clear();
  try{
   StorageFiles.createDirectories(dir);var temp=StorageFiles.createTempFile(dir,"skin-",".tmp");
   try{StorageFiles.write(temp,data);StorageFiles.move(temp,png(id),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
   catch(IOException error){StorageFiles.deleteIfExists(temp);throw error;}
  }catch(IOException error){throw new NickException(NickProblem.of("zianmanager.nick.err.write","No se pudo guardar %s; no se cambió nada. Revisa el disco y los permisos.","skins/"+id+".png"),error);}
 }
 public void deletePng(String id){cache.clear();try{StorageFiles.deleteIfExists(png(id));}catch(IOException error){NickLog.warn.accept("No se pudo borrar "+png(id)+": "+error);}}
 /** Los bytes del PNG solo si existen y coinciden con el hash del índice. */
 public Optional<byte[]> bytes(String id){
  var e=skins.get(id);if(e==null)return Optional.empty();
  var hit=cache.get(id);if(hit!=null&&hit.sha().equals(e.sha256()))return Optional.of(hit.data());
  try{if(!StorageFiles.exists(png(id))||StorageFiles.size(png(id))>SkinValidator.MAX_BYTES)return Optional.empty();var data=StorageFiles.readAllBytes(png(id));if(!SkinValidator.sha256(data).equals(e.sha256()))return Optional.empty();if(cache.size()>=CACHE_MAX)cache.clear();cache.put(id,new Cached(e.sha256(),data));return Optional.of(data);}
  catch(IOException error){return Optional.empty();}
 }
 /** Escribe primero el índice y solo si sale bien cambia la memoria. */
 public synchronized void write(Map<String,Entry> next)throws NickException{
  requireWritable();cache.clear();
  try{AtomicJson.writeEncoded(index,toJson(next));}
  catch(IOException error){throw new NickException(NickProblem.of("zianmanager.nick.err.write","No se pudo guardar %s; no se cambió nada. Revisa el disco y los permisos.",NAME),error);}
  skins=Collections.unmodifiableMap(new LinkedHashMap<>(next));
 }
 public synchronized void put(Entry e)throws NickException{var next=new LinkedHashMap<>(skins);next.put(e.id(),e);write(next);}
 public synchronized void remove(String id)throws NickException{var next=new LinkedHashMap<>(skins);next.remove(id);write(next);}
 /** Restaura un índice anterior y borra los PNG de las skins que ya no están. */
 public synchronized void replace(Map<String,Entry> next)throws NickException{
  var gone=new ArrayList<>(skins.keySet());gone.removeAll(next.keySet());write(next);gone.forEach(this::deletePng);
 }
}
