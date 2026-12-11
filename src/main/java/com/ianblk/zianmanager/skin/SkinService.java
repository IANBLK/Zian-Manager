package com.ianblk.zianmanager.skin;
import com.ianblk.zianmanager.core.NpcSkins;
import com.ianblk.zianmanager.nick.*;
import java.io.IOException;
import java.nio.file.Path;
import java.text.Normalizer;
import java.time.Instant;
import java.util.*;
import java.util.function.LongSupplier;
import java.util.function.ToIntFunction;
/** Skins de NPC subidas por OP: subir (queda pendiente), aprobar, rechazar, cambiar slim/normal y deshacer. Cada cambio hace copia previa rotada del índice, escribe de forma atómica y deja una línea en el registro. Sin Minecraft. */
public final class SkinService{
 public static final int MAX_SKINS=200,MAX_PENDING=40;
 private final SkinStore store;private final NickHistory history;private final LongSupplier clock;
 public SkinService(Path dir,Path backups,Path log,LongSupplier clock){store=new SkinStore(dir);history=new NickHistory(backups,log,clock,"skins");this.clock=clock;}
 public SkinStore store(){return store;}
 private static NickException error(String key,String fallback,Object... args){return new NickException(NickProblem.of(key,fallback,args));}
 private interface Run{void run()throws NickException;}
 private void change(NickService.Actor actor,String summary,Run run)throws NickException{
  Path copy;
  try{copy=history.backup(SkinStore.NAME,store.toJson());}catch(IOException error){throw new NickException(NickProblem.of("zianmanager.nick.err.backup","No se pudo usar la copia previa de %s; no se cambió nada. Revisa el disco y los permisos.",SkinStore.NAME),error);}
  try{run.run();}catch(NickException error){history.drop(copy);throw error;}
  history.log(actor.uuid(),actor.name(),summary);
 }
 /** "Mi skin 2" -> custom_mi_skin_2 */
 public static String idFor(String name)throws NickException{
  String slug=Normalizer.normalize(name==null?"":name,Normalizer.Form.NFD).replaceAll("\\p{M}","").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+","_").replaceAll("^_+|_+$","");
  if(slug.length()>32)slug=slug.substring(0,32).replaceAll("_+$","");
  if(slug.isEmpty()||name.length()>32||name.chars().anyMatch(Character::isISOControl))throw error("zianmanager.skin.err.bad_name","El nombre debe tener entre 1 y 32 caracteres e incluir al menos una letra o un número. Ejemplo: Guardia Real");
  return SkinStore.PREFIX+slug;
 }
 /** La skin entra como pendiente: no se puede asignar a ningún NPC hasta que un OP la apruebe. */
 public SkinStore.Entry upload(NickService.Actor actor,String name,boolean slim,byte[] data)throws NickException{
  store.requireWritable();SkinValidator.validate(data);name=name.trim();String id=idFor(name);
  if(store.get(id)!=null)throw error("zianmanager.skin.err.dup_id","Ya existe una skin con ese nombre (%s). Elige otro nombre.",id);
  long pending=store.all().values().stream().filter(s->s.state()==SkinStore.State.PENDING).count();
  if(store.all().size()>=MAX_SKINS||pending>=MAX_PENDING)throw error("zianmanager.skin.err.too_many","Hay demasiadas skins (máximo %s en total y %s pendientes). Aprueba o rechaza alguna antes de subir otra.",MAX_SKINS,MAX_PENDING);
  var entry=new SkinStore.Entry(id,name,slim,SkinStore.State.PENDING,new SkinStore.Who(actor.uuid(),actor.name()),null,SkinValidator.sha256(data),Instant.ofEpochMilli(clock.getAsLong()).toString());
  change(actor,"subir skin "+id+" ("+(slim?"slim":"normal")+", pendiente) sha256="+entry.sha256(),()->{store.writePng(id,data);try{store.put(entry);}catch(NickException error){store.deletePng(id);throw error;}});
  return entry;
 }
 private SkinStore.Entry existing(String id)throws NickException{
  store.requireWritable();var e=store.get(id);
  if(e==null)throw error("zianmanager.skin.err.not_found","La skin %s no existe; actualiza la lista.",id);
  return e;
 }
 public void approve(NickService.Actor actor,String id)throws NickException{
  var e=existing(id);
  if(e.state()==SkinStore.State.APPROVED)throw error("zianmanager.skin.err.already_approved","La skin %s ya está aprobada.",id);
  if(store.bytes(id).isEmpty())throw error("zianmanager.skin.err.png_missing","Falta el archivo PNG de la skin %s o no coincide con lo subido. Recházala y súbela otra vez.",id);
  change(actor,"aprobar skin "+id,()->store.put(e.approved(new SkinStore.Who(actor.uuid(),actor.name()))));
 }
 /** Borra el PNG. Una skin que algún NPC usa no se puede rechazar. */
 public void reject(NickService.Actor actor,String id,ToIntFunction<String> usedBy)throws NickException{
  var e=existing(id);int used=usedBy.applyAsInt(id);
  if(used>0)throw error("zianmanager.skin.err.in_use","La skin %s está en uso en %s NPC. Cámbiales la skin antes de rechazarla.",id,used);
  change(actor,"rechazar skin "+id+" ("+e.state().name().toLowerCase(Locale.ROOT)+", PNG borrado)",()->{store.remove(id);store.deletePng(id);});
 }
 public void setSlim(NickService.Actor actor,String id,boolean slim)throws NickException{
  var e=existing(id);
  if(e.slim()==slim)throw error("zianmanager.skin.err.same_model","La skin %s ya tiene ese modelo.",id);
  change(actor,"cambiar modelo de "+id+" a "+(slim?"slim":"normal"),()->store.put(e.with(slim)));
 }
 /** Restaura la copia más reciente del índice. Un rechazo no se puede deshacer porque su PNG se borró: en ese caso se descarta la copia y se avisa. */
 public void undo(NickService.Actor actor)throws NickException{
  store.requireWritable();
  Optional<NickHistory.Backup> latest;
  try{latest=history.latest(Set.of(SkinStore.NAME));}catch(IOException error){throw new NickException(NickProblem.of("zianmanager.nick.err.backup","No se pudo usar la copia previa de %s; no se cambió nada. Revisa el disco y los permisos.","copias"),error);}
  if(latest.isEmpty())throw error("zianmanager.nick.err.nothing_to_undo","No hay ningún cambio que deshacer.");
  var b=latest.get();var next=store.parseBackup(b.content());
  for(var e:next.values()){
   if(!sameFile(e)){history.drop(b.path());throw error("zianmanager.skin.err.undo_png","No se puede deshacer: la skin %s se rechazó y su PNG ya se borró. Súbela otra vez.",e.id());}
  }
  store.replace(next);history.drop(b.path());history.log(actor.uuid(),actor.name(),"deshacer último cambio de skins");
 }
 private boolean sameFile(SkinStore.Entry e){try{return SkinValidator.sha256(java.nio.file.Files.readAllBytes(store.png(e.id()))).equals(e.sha256());}catch(IOException error){return false;}}
 /** Id de skin que un NPC puede usar: las del jar o las propias aprobadas. */
 public boolean assignable(String id){
  if(NpcSkins.ids().contains(id))return true;
  var e=store.get(id);return e!=null&&e.state()==SkinStore.State.APPROVED;
 }
 public void requireAssignable(String id)throws NickException{
  if(!assignable(id))throw error("zianmanager.skin.err.not_approved","La skin %s no está aprobada, así que no se puede asignar a un NPC. Apruébala primero en Skins.",id);
 }
}
