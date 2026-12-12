package com.ianblk.zianmanager.quest;
import com.ianblk.zianmanager.nick.*;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
/** Edición segura de misiones y lista blanca: cada cambio hace copia previa rotada, escribe de forma atómica y deja una línea en el registro. Sin Minecraft. */
public final class QuestService{
 /** Qué NPC y objetos existen hoy (lo aporta el mod). */
 public record Env(Predicate<String> npcExists,Predicate<String> itemExists){}
 private volatile Predicate<String> otherUse=c->false;
 private final QuestStore store;private final CommandList commands;private final QuestSettings settings;private final NickHistory history;
 public QuestService(Path questsFile,Path commandsFile,Path backups,Path log,LongSupplier clock){
  store=new QuestStore(questsFile);commands=new CommandList(commandsFile);settings=new QuestSettings(questsFile.resolveSibling(QuestSettings.NAME));history=new NickHistory(backups,log,clock,"misiones");
 }
 /** Otro módulo que también ejecuta comandos de la lista blanca (el streamer): no se podrán quitar mientras los use. */
 public void extraUsers(Predicate<String> uses){otherUse=uses;}
 public QuestStore store(){return store;}
 public CommandList commands(){return commands;}
 public QuestSettings settings(){return settings;}
 public static NickException error(String key,String fallback,Object... args){return new NickException(NickProblem.of(key,fallback,args));}
 private static NickException needOp4(){return error("zianmanager.quest.err.need_op4","Solo un OP de nivel 4 puede cambiar la lista blanca o las recompensas de tipo comando.");}
 public List<NickProblem> validate(Quest q,Env env){return QuestRules.validate(q,new QuestRules.Context(env.npcExists(),env.itemExists(),commands::allowed));}
 private interface Run{void run()throws NickException;}
 private void change(NickService.Actor actor,String name,String content,String summary,Run run)throws NickException{
  Path copy;
  try{copy=history.backup(name,content);}catch(IOException error){throw new NickException(NickProblem.of("zianmanager.nick.err.backup","No se pudo usar la copia previa de %s; no se cambió nada. Revisa el disco y los permisos.",name),error);}
  try{run.run();}catch(NickException error){history.drop(copy);throw error;}
  history.log(actor.uuid(),actor.name(),summary);
 }
 /** op4: el actor es OP 4 comprobado en el servidor en esta misma acción; cambiar los comandos de recompensa lo exige. */
 public void save(NickService.Actor actor,Quest q,boolean create,Env env,boolean op4)throws NickException{
  store.requireWritable();var old=store.get(q.id());
  if(create&&old!=null)throw error("zianmanager.quest.err.dup_id","Ya existe una misión con el id %s: elige otro.",q.id());
  if(!create&&old==null)throw error("zianmanager.quest.err.not_found","La misión %s ya no existe; vuelve a la lista.",q.id());
  if(!op4&&!(old==null?Set.<String>of():old.commands()).equals(q.commands()))throw needOp4();
  var problems=validate(q,env);if(!problems.isEmpty())throw new NickException(problems.get(0));
  change(actor,QuestStore.NAME,store.toJson(),(create?"crear":"editar")+" misión "+q.id()+" ("+q.steps().size()+" pasos, "+q.rewards().size()+" recompensas)",()->store.put(q));
 }
 public void delete(NickService.Actor actor,String id)throws NickException{
  store.requireWritable();if(store.get(id)==null)throw error("zianmanager.quest.err.not_found","La misión %s ya no existe; vuelve a la lista.",id);
  change(actor,QuestStore.NAME,store.toJson(),"borrar misión "+id,()->store.remove(id));
 }
 public void addCommand(NickService.Actor actor,String command,boolean op4)throws NickException{
  if(!op4)throw needOp4();commands.requireWritable();
  change(actor,CommandList.NAME,commands.toJson(),"añadir comando a la lista blanca: "+command,()->commands.add(command));
 }
 public void setMaxActive(NickService.Actor actor,int n)throws NickException{
  change(actor,QuestSettings.NAME,settings.toJson(),"máximo de misiones activas por jugador: "+n,()->settings.set(n));
 }
 /** Ids de las misiones que usan ese comando. */
 public List<String> usedBy(String command){var out=new ArrayList<>(store.all().values().stream().filter(q->q.commands().contains(command)).map(Quest::id).sorted().toList());if(otherUse.test(command))out.add("streamer");return out;}
 public void removeCommand(NickService.Actor actor,String command,boolean op4)throws NickException{
  if(!op4)throw needOp4();commands.requireWritable();
  var used=usedBy(command);if(!used.isEmpty())throw error("zianmanager.quest.err.cmd_in_use","No se puede quitar: lo usan las misiones %s. Quita antes esa recompensa.",String.join(", ",used));
  change(actor,CommandList.NAME,commands.toJson(),"quitar comando de la lista blanca: "+command,()->commands.remove(command));
 }
 /** Restaura la copia más reciente de misiones o de la lista blanca y la consume. Nunca deja una misión con un comando que ya no está permitido. */
 public void undo(NickService.Actor actor,boolean op4)throws NickException{
  Optional<NickHistory.Backup> latest;
  try{latest=history.latest(Set.of(QuestStore.NAME,CommandList.NAME,QuestSettings.NAME));}catch(IOException error){throw new NickException(NickProblem.of("zianmanager.nick.err.backup","No se pudo usar la copia previa de %s; no se cambió nada. Revisa el disco y los permisos.","copias"),error);}
  if(latest.isEmpty())throw error("zianmanager.nick.err.nothing_to_undo","No hay ningún cambio que deshacer.");
  var b=latest.get();
  if(b.name().equals(QuestSettings.NAME))settings.set(settings.parseBackup(b.content()));
  else if(b.name().equals(CommandList.NAME)){
   if(!op4)throw needOp4();commands.requireWritable();var next=commands.parseBackup(b.content());
   for(var q:store.all().values())for(var c:q.commands())if(!next.contains(c))throw error("zianmanager.quest.err.cmd_in_use","No se puede quitar: lo usan las misiones %s. Quita antes esa recompensa.",q.id());
   for(var c:commands.commands())if(!next.contains(c)&&otherUse.test(c))throw error("zianmanager.quest.err.cmd_in_use","No se puede quitar: lo usan las misiones %s. Quita antes esa recompensa.","streamer");
   commands.replace(next);
  }else{
   store.requireWritable();var next=store.parseBackup(b.content());var wanted=new TreeSet<String>();var current=new TreeSet<String>();
   next.values().forEach(q->wanted.addAll(q.commands()));store.all().values().forEach(q->current.addAll(q.commands()));
   for(var c:wanted)if(!commands.allowed(c))throw error("zianmanager.quest.err.undo_commands","No se puede deshacer: la copia usa el comando «%s», que ya no está en la lista blanca.",c);
   if(!op4&&!wanted.equals(current))throw needOp4();
   store.replace(next);
  }
  history.drop(b.path());history.log(actor.uuid(),actor.name(),"deshacer último cambio ("+b.name()+")");
 }
}
