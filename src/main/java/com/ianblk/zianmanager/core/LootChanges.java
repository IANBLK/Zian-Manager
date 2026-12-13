package com.ianblk.zianmanager.core;
import com.google.gson.JsonObject;
import com.ianblk.zianmanager.core.Definitions.LootSpec;
import com.ianblk.zianmanager.nick.NickHistory;
import java.io.IOException;
import java.util.*;
/** Cambios de las tablas de recompensas con copia previa rotada (10), registro JSONL y deshacer del último cambio. Cada copia guarda la tabla tal como estaba (sin "spec" si era nueva) y quién hizo el cambio. */
public final class LootChanges{
 public static final String NAME="loot";
 /** La copia que deshacería el próximo Deshacer: nombre de su archivo, tabla y autor del cambio. */
 public record Pending(String file,String table,String by){}
 private final ManagerStore store;private final NickHistory history;
 public LootChanges(ManagerStore store,NickHistory history){this.store=store;this.history=history;}
 private static String snapshot(String id,LootSpec old,String by){var o=new JsonObject();o.addProperty("id",id);o.addProperty("by",by);if(old!=null)o.add("spec",AtomicJson.GSON.toJsonTree(old));return o.toString();}
 private static IOException corrupt(NickHistory.Backup b,Throwable cause){return new IOException("La copia de recompensas está dañada; revisa o borra ese archivo de config/zianmanager/config-backups para poder deshacer cambios anteriores: "+b.path().getFileName(),cause);}
 private static JsonObject parse(NickHistory.Backup b)throws IOException{
  try{var o=AtomicJson.GSON.fromJson(b.content(),JsonObject.class);if(o==null||!o.has("id")||o.get("id").getAsString().isEmpty())throw new IllegalArgumentException("sin id");return o;}
  catch(RuntimeException error){throw corrupt(b,error);}
 }
 private void change(UUID actor,String actorName,String id,LootSpec old,String summary,boolean delete,LootSpec next)throws IOException{
  java.nio.file.Path copy;try{copy=history.backup(NAME,snapshot(id,old,actorName));}catch(IOException error){throw new IOException("No se pudo guardar la copia previa de las recompensas; no se cambió nada.",error);}
  try{if(delete)store.remove("loot",id);else store.put(next);}catch(IOException|RuntimeException error){history.drop(copy);throw error;}
  history.log(actor,actorName,"botín "+id+": "+summary+(delete?"":" ("+next.entries().size()+" objetos)"));
 }
 /** Guarda la tabla: primero la copia de la anterior, luego el cambio y al final el registro; si el cambio falla la copia se borra. */
 public void save(UUID actor,String actorName,LootSpec next,String summary)throws IOException{change(actor,actorName,next.id(),store.data().loot().get(next.id()),summary,false,next);}
 /** Borra la tabla dejando copia de su estado actual, para que Deshacer la restaure tal cual. */
 public void delete(UUID actor,String actorName,String id)throws IOException{
  var old=store.data().loot().get(id);if(old==null)throw new IllegalArgumentException("Esa tabla ya no existe.");change(actor,actorName,id,old,"borrar tabla",true,null);
 }
 /** Lo que deshacería ahora mismo Deshacer, o vacío si no hay copias. */
 public Optional<Pending> pending()throws IOException{
  var latest=history.latest(Set.of(NAME));if(latest.isEmpty())return Optional.empty();
  var b=latest.get();var o=parse(b);return Optional.of(new Pending(b.path().getFileName().toString(),o.get("id").getAsString(),o.has("by")?o.get("by").getAsString():"?"));
 }
 /** Restaura la copia más reciente y la consume, solo si sigue siendo la que el admin vio al confirmar (expectedFile). Devuelve el id de la tabla o null si no hay nada que deshacer. */
 public String undo(UUID actor,String actorName,String expectedFile)throws IOException{
  var latest=history.latest(Set.of(NAME));if(latest.isEmpty())return null;
  var b=latest.get();if(!b.path().getFileName().toString().equals(expectedFile))throw new IllegalStateException("Otro cambio se guardó mientras tanto; vuelve a pulsar Deshacer para revisar cuál se deshará.");
  var o=parse(b);String id=o.get("id").getAsString();LootSpec spec=null;
  if(o.has("spec"))try{spec=AtomicJson.GSON.fromJson(o.get("spec"),LootSpec.class);}catch(RuntimeException error){throw corrupt(b,error);}
  if(spec!=null)store.put(spec);
  else{
   var d=store.data();if(d.mobs().values().stream().anyMatch(m->m.loot().equals(id))||d.chests().values().stream().anyMatch(c->c.loot().equals(id))||d.zones().values().stream().anyMatch(z->z.completionLoot().equals(id)))throw new IllegalStateException("La tabla está en uso; no se puede quitar al deshacer su creación: "+id);
   store.remove("loot",id);
  }
  history.drop(b.path());history.log(actor,actorName,"botín "+id+": deshacer último cambio ("+b.name()+")");return id;
 }
}
