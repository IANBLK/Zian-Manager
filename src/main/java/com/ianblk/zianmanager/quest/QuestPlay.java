package com.ianblk.zianmanager.quest;
import com.ianblk.zianmanager.nick.*;
import java.util.*;
/** Reglas de juego: qué misiones ofrece un NPC, empezar, y avanzar con entrega atómica. Sin Minecraft; los ítems llegan por Bag. */
public final class QuestPlay{
 public enum Kind{START,STEP}
 public record Offer(Kind kind,Quest quest,int step){}
 /** Inventario del jugador. take debe quitar todo o nada; give devuelve ítems (al inventario o, si no caben, al suelo). */
 public interface Bag{int count(String item);boolean take(String item,int count);void give(String item,int count);}
 /** completed != null si este avance terminó la misión (el que llama entrega las recompensas). */
 public record Result(NickProblem problem,Quest completed){public boolean ok(){return problem==null;}}
 private final QuestStore store;private final QuestProgress progress;private final java.util.function.IntSupplier maxActive;
 public QuestPlay(QuestStore store,QuestProgress progress){this(store,progress,()->QuestSettings.DEFAULT_MAX_ACTIVE);}
 public QuestPlay(QuestStore store,QuestProgress progress,java.util.function.IntSupplier maxActive){this.store=store;this.progress=progress;this.maxActive=maxActive;}
 public QuestProgress progress(){return progress;}
 public QuestStore store(){return store;}
 private static Result fail(String key,String fallback,Object... args){return new Result(NickProblem.of(key,fallback,args),null);}
 /** Paso que le toca al jugador: si se quitaron pasos de la misión, el último que exista (-1 si no queda ninguno). */
 static int stepOf(Quest q,QuestProgress.Active a){return Math.min(a.step(),q.steps().size()-1);}
 /** Una misión no repetible solo se hace una vez; una repetible respeta su espera. */
 public boolean canStart(Quest q,UUID player,long now){
  var p=progress.get(player);if(p.active().containsKey(q.id()))return false;
  var done=p.done().get(q.id());if(done==null)return true;
  return q.repeatable()&&now-done.last()>=q.cooldownSeconds()*1000L;
 }
 /** Misiones que este NPC ofrece empezar y pasos que este NPC espera, en orden de id. Con el progreso bloqueado no ofrece nada. */
 public List<Offer> offers(UUID player,String npc,long now){
  if(progress.blocked(player)!=null)return List.of();
  var out=new ArrayList<Offer>();var p=progress.get(player);
  for(var q:new TreeMap<>(store.all()).values()){
   var active=p.active().get(q.id());
   if(active!=null){int step=stepOf(q,active);if(step>=0&&q.steps().get(step).npc().equals(npc))out.add(new Offer(Kind.STEP,q,step));}
   else if(q.startNpc().equals(npc)&&canStart(q,player,now))out.add(new Offer(Kind.START,q,0));
  }
  return out;
 }
 public Result start(UUID player,String questId,String npc,long now){
  var q=store.get(questId);
  if(q==null)return fail("zianmanager.quest.err.not_found","La misión %s ya no existe; vuelve a la lista.",String.valueOf(questId));
  if(progress.blocked(player)!=null)return new Result(progress.blocked(player),null);
  if(!q.startNpc().equals(npc))return fail("zianmanager.quest.play.wrong_npc","Esta misión no empieza con este personaje.");
  if(!canStart(q,player,now))return fail("zianmanager.quest.play.cannot_start","No puedes empezar esta misión ahora: ya la tienes en marcha, ya la completaste o aún no puedes repetirla.");
  int max=maxActive.getAsInt();if(progress.get(player).active().size()>=max)return max==1?fail("zianmanager.quest.play.too_many_one","Ya tienes 1 misión en marcha, que es el máximo. Termínala antes de empezar otra."):fail("zianmanager.quest.play.too_many","Ya tienes %s misiones en marcha, que es el máximo. Termina alguna antes de empezar otra.",QuestRules.n(max));
  try{progress.update(player,p->{var a=new HashMap<>(p.active());a.put(q.id(),new QuestProgress.Active(0,now));return new QuestProgress.Player(a,p.done());});}
  catch(NickException error){return new Result(error.problem(),null);}
  return new Result(null,null);
 }
 /** Hablar con el NPC del paso actual: si pide entregas las comprueba y las quita todas o ninguna, y avanza o completa. */
 public Result advance(UUID player,String questId,String npc,Bag bag,long now){
  var q=store.get(questId);
  if(q==null)return fail("zianmanager.quest.err.not_found","La misión %s ya no existe; vuelve a la lista.",String.valueOf(questId));
  if(progress.blocked(player)!=null)return new Result(progress.blocked(player),null);
  var active=progress.get(player).active().get(q.id());
  if(active==null||stepOf(q,active)<0||!q.steps().get(stepOf(q,active)).npc().equals(npc))return fail("zianmanager.quest.play.wrong_step","Esta misión no está en un paso que se resuelva con este personaje.");
  int index=stepOf(q,active);var step=q.steps().get(index);
  for(var d:step.deliveries()){int have=bag.count(d.item());if(have<d.count())return fail("zianmanager.quest.play.missing","Te faltan %s de %s para entregar. No se ha quitado nada.",QuestRules.n(d.count()-have),d.item());}
  var taken=new ArrayList<Quest.Delivery>();
  for(var d:step.deliveries()){
   if(bag.take(d.item(),d.count())){taken.add(d);continue;}
   for(var t:taken)bag.give(t.item(),t.count());
   return fail("zianmanager.quest.play.missing","Te faltan %s de %s para entregar. No se ha quitado nada.",QuestRules.n(d.count()),d.item());
  }
  boolean last=index+1>=q.steps().size();
  try{progress.update(player,p->{
   var a=new HashMap<>(p.active());var done=new HashMap<>(p.done());
   if(last){a.remove(q.id());var old=done.get(q.id());done.put(q.id(),new QuestProgress.Done(old==null?1:old.count()+1,now));}
   else a.put(q.id(),new QuestProgress.Active(index+1,active.since()));
   return new QuestProgress.Player(a,done);});}
  catch(NickException error){for(var t:taken)bag.give(t.item(),t.count());return new Result(error.problem(),null);}
  return new Result(null,last?q:null);
 }
 /** Cancela sin premio las misiones en marcha del jugador cuya definición ya no existe; devuelve sus ids. No hace nada si el archivo de misiones o el progreso están bloqueados. */
 public List<String> cancelOrphans(UUID player){
  if(store.blocked()!=null||progress.blocked(player)!=null)return List.of();
  var gone=progress.get(player).active().keySet().stream().filter(id->store.get(id)==null).sorted().toList();
  if(gone.isEmpty())return gone;
  try{progress.update(player,p->{var a=new HashMap<>(p.active());gone.forEach(a::remove);return new QuestProgress.Player(a,p.done());});}catch(NickException error){return List.of();}
  return gone;
 }
 /** Para el administrador: olvida el progreso de un jugador en una misión (o en todas con id null). */
 public void reset(UUID player,String questId)throws NickException{
  progress.update(player,p->{var a=new HashMap<>(p.active());var d=new HashMap<>(p.done());if(questId==null){a.clear();d.clear();}else{a.remove(questId);d.remove(questId);}return new QuestProgress.Player(a,d);});
 }
}
