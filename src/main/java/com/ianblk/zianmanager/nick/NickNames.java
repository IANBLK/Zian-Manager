package com.ianblk.zianmanager.nick;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.ianblk.zianmanager.core.AtomicJson;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
/** Nombres reales vistos al conectar (uuid→nombre y nombre en minúsculas→uuid), sin red ni GameProfileCache. Primer arranque: se siembra leyendo usercache.json como archivo. Falla cerrado: si el archivo está mal, no se escribe. */
public final class NickNames{
 public static final int VERSION=1;
 public static final String NAME="known-names.json";
 private final Path file;
 private final Map<UUID,String> byUuid=new ConcurrentHashMap<>();
 private final Map<String,UUID> byName=new ConcurrentHashMap<>();
 private volatile NickProblem blocked;
 public NickNames(Path file,Path userCache){
  this.file=file;
  try{
   var json=NickFiles.read(file,VERSION);
   if(json!=null)parse(json);else{seed(userCache);save();}
  }catch(NickException error){blocked=error.problem();NickLog.error.accept("[ZIAN-AUDIT] module=apodos op=load-names result=BLOCKED reason="+error.getMessage());}
 }
 private void parse(JsonObject json)throws NickException{
  try{for(var e:json.getAsJsonObject("names").entrySet())put(UUID.fromString(e.getKey()),e.getValue().getAsString());}
  catch(RuntimeException error){byUuid.clear();byName.clear();throw new NickException(NickProblem.of("zianmanager.nick.err.file_corrupt","El archivo %s está dañado y no se tocará; revísalo o restaura una copia en config/zianmanager/config-backups.",NAME),error);}
 }
 private void seed(Path userCache){
  try{
   if(userCache==null||!java.nio.file.Files.isRegularFile(userCache))return;
   JsonArray array;try(var in=java.nio.file.Files.newBufferedReader(userCache)){array=com.google.gson.JsonParser.parseReader(in).getAsJsonArray();}
   for(var item:array)try{var o=item.getAsJsonObject();put(UUID.fromString(o.get("uuid").getAsString()),o.get("name").getAsString());}catch(RuntimeException skip){/* entrada mala: se ignora */}
  }catch(IOException|RuntimeException error){NickLog.warn.accept("No se pudo leer usercache.json para sembrar los nombres conocidos: "+error);}
 }
 private void put(UUID id,String name){
  var old=byUuid.put(id,name);if(old!=null)byName.remove(old.toLowerCase(Locale.ROOT),id);
  var other=byName.put(name.toLowerCase(Locale.ROOT),id);if(other!=null&&!other.equals(id))byUuid.remove(other);
 }
 private void save(){
  if(blocked!=null)return;
  var root=new JsonObject();root.addProperty("version",VERSION);var names=new JsonObject();new TreeMap<>(byUuid).forEach((u,n)->names.addProperty(u.toString(),n));root.add("names",names);
  try{AtomicJson.writeEncoded(file,AtomicJson.GSON.toJson(root));}catch(IOException error){NickLog.error.accept("No se pudo guardar "+NAME+": "+error);}
 }
 /** Al conectar: guarda el nombre si es nuevo o cambió; quita el nombre a otro uuid que lo tuviera. */
 public synchronized void seen(UUID id,String name){
  if(name==null||name.isBlank()||name.equals(byUuid.get(id)))return;
  put(id,name);save();
 }
 public UUID uuid(String name){return name==null?null:byName.get(name.toLowerCase(Locale.ROOT));}
 public String name(UUID id){return byUuid.get(id);}
 public int size(){return byUuid.size();}
}
