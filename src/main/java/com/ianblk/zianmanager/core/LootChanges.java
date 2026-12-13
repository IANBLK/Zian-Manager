package com.ianblk.zianmanager.core;
import com.google.gson.JsonObject;
import com.ianblk.zianmanager.core.Definitions.LootSpec;
import com.ianblk.zianmanager.nick.NickHistory;
import java.io.IOException;
import java.util.*;
/** Cambios de las tablas de recompensas con copia previa rotada (10), registro JSONL y deshacer del último cambio. Cada copia guarda la tabla tal como estaba (null si era nueva). */
public final class LootChanges{
 public static final String NAME="loot";
 private final ManagerStore store;private final NickHistory history;
 public LootChanges(ManagerStore store,NickHistory history){this.store=store;this.history=history;}
 private static String snapshot(String id,LootSpec old){var o=new JsonObject();o.addProperty("id",id);if(old!=null)o.add("spec",AtomicJson.GSON.toJsonTree(old));return o.toString();}
 /** Guarda la tabla: primero la copia de la anterior, luego el cambio y al final el registro; si el cambio falla la copia se borra. */
 public void save(UUID actor,String actorName,LootSpec next,String summary)throws IOException{
  var old=store.data().loot().get(next.id());
  java.nio.file.Path copy;try{copy=history.backup(NAME,snapshot(next.id(),old));}catch(IOException error){throw new IOException("No se pudo guardar la copia previa de las recompensas; no se cambió nada.",error);}
  try{store.put(next);}catch(IOException|RuntimeException error){history.drop(copy);throw error;}
  history.log(actor,actorName,"botín "+next.id()+": "+summary+" ("+next.entries().size()+" objetos)");
 }
 /** Restaura la copia más reciente y la consume. Devuelve el id de la tabla o null si no hay nada que deshacer. */
 public String undo(UUID actor,String actorName)throws IOException{
  var latest=history.latest(Set.of(NAME));if(latest.isEmpty())return null;
  var b=latest.get();var o=AtomicJson.GSON.fromJson(b.content(),JsonObject.class);String id=o.get("id").getAsString();
  if(o.has("spec"))store.put(AtomicJson.GSON.fromJson(o.get("spec"),LootSpec.class));
  else{
   var d=store.data();if(d.mobs().values().stream().anyMatch(m->m.loot().equals(id))||d.chests().values().stream().anyMatch(c->c.loot().equals(id))||d.zones().values().stream().anyMatch(z->z.completionLoot().equals(id)))throw new IllegalStateException("La tabla "+id+" ya está en uso; no se puede quitar al deshacer su creación.");
   store.remove("loot",id);
  }
  history.drop(b.path());history.log(actor,actorName,"botín "+id+": deshacer último cambio ("+b.name()+")");return id;
 }
}
