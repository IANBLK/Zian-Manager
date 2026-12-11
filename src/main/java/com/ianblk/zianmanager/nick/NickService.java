package com.ianblk.zianmanager.nick;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Function;
import java.util.function.LongSupplier;
/** Une reglas, apodos, filtro y copias; cada cambio hace copia previa, escribe y registra. Devuelve los jugadores cuyo nombre visible cambió. */
public final class NickService{
 public record Actor(UUID uuid,String name){}
 private final NickStore store;private final NickFilter filter;private final NickHistory history;private final Function<String,UUID> realNames;
 public NickService(Path nicksFile,Path filterFile,Path backups,Path log,Function<String,UUID> realNames,LongSupplier clock){
  store=new NickStore(nicksFile);filter=new NickFilter(filterFile);history=new NickHistory(backups,log,clock);this.realNames=realNames;
 }
 public NickStore store(){return store;}
 public NickFilter filter(){return filter;}
 public NickProblem validate(UUID target,String nick){return NickRules.check(nick,target,realNames,store::owner,filter.words());}
 private Set<UUID> change(Actor actor,String name,String content,String summary,Set<UUID> affected,ThrowingRun run)throws NickException{
  java.nio.file.Path copy;
  try{copy=history.backup(name,content);}catch(IOException error){throw new NickException(NickProblem.of("zianmanager.nick.err.backup","No se pudo usar la copia previa de %s; no se cambió nada. Revisa el disco y los permisos.",name),error);}
  try{run.run();}catch(NickException error){history.drop(copy);throw error;}
  history.log(actor.uuid(),actor.name(),summary);return affected;
 }
 private interface ThrowingRun{void run()throws NickException;}
 public Set<UUID> set(Actor actor,UUID target,String targetName,String nick)throws NickException{
  store.requireWritable();var problem=validate(target,nick);if(problem!=null)throw new NickException(problem);
  var old=store.nick(target);
  return change(actor,NickStore.NAME,store.toJson(),"poner apodo "+nick+" a "+targetName+" ("+target+")"+(old==null?"":" (antes "+old+")"),Set.of(target),()->store.put(target,new NickStore.Entry(nick,actor.uuid()==null?new UUID(0,0):actor.uuid(),System.currentTimeMillis())));
 }
 public Set<UUID> remove(Actor actor,UUID target,String targetName)throws NickException{
  store.requireWritable();var old=store.nick(target);if(old==null)throw new NickException(NickProblem.of("zianmanager.nick.err.none","%s no tiene apodo.",targetName));
  return change(actor,NickStore.NAME,store.toJson(),"quitar apodo "+old+" a "+targetName+" ("+target+")",Set.of(target),()->store.remove(target));
 }
 public Set<UUID> addWord(Actor actor,String word)throws NickException{
  filter.requireWritable();String w=NickFilter.clean(word);
  return change(actor,NickFilter.NAME,filter.toJson(),"añadir palabra al filtro: "+w,Set.of(),()->{if(!filter.add(word))throw new NickException(NickProblem.of("zianmanager.nick.err.word_exists","La palabra ya está en la lista."));});
 }
 public Set<UUID> removeWord(Actor actor,String word)throws NickException{
  filter.requireWritable();
  return change(actor,NickFilter.NAME,filter.toJson(),"quitar palabra del filtro: "+word,Set.of(),()->{if(!filter.remove(word))throw new NickException(NickProblem.of("zianmanager.nick.err.word_missing","Esa palabra no está en la lista."));});
 }
 /** Restaura la copia más reciente (de apodos o del filtro) y la consume. */
 public Set<UUID> undo(Actor actor)throws NickException{
  Optional<NickHistory.Backup> latest;
  try{latest=history.latest(Set.of(NickStore.NAME,NickFilter.NAME));}catch(IOException error){throw new NickException(NickProblem.of("zianmanager.nick.err.backup","No se pudo usar la copia previa de %s; no se cambió nada. Revisa el disco y los permisos.","copias"),error);}
  if(latest.isEmpty())throw new NickException(NickProblem.of("zianmanager.nick.err.nothing_to_undo","No hay ningún cambio que deshacer."));
  var b=latest.get();Set<UUID> changed=Set.of();
  if(b.name().equals(NickStore.NAME))changed=store.restore(b.content());else if(b.name().equals(NickFilter.NAME))filter.restore(b.content());
  else throw new NickException(NickProblem.of("zianmanager.nick.err.file_corrupt","El archivo %s está dañado y no se tocará; revísalo o restaura una copia en config/zianmanager/config-backups.",b.name()));
  history.drop(b.path());history.log(actor.uuid(),actor.name(),"deshacer último cambio ("+b.name()+")");return changed;
 }
}
