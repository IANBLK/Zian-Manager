package com.ianblk.zianmanager.quest;
import com.ianblk.zianmanager.nick.NickProblem;
import java.text.NumberFormat;
import java.util.*;
import java.util.function.Predicate;
/** Validación de una misión: devuelve todos los problemas, cada uno con una clave de idioma y el texto en español que dice cómo arreglarlo. */
public final class QuestRules{
 public static final int MAX_STEPS=16,MAX_DELIVERIES=8,MAX_REWARDS=12,MAX_COUNT=2304,MAX_TEXT=400,MAX_NAME=48;
 public static final long MAX_COOLDOWN=30L*86400;
 /** Qué existe hoy en el servidor; en las pruebas y al cargar el archivo se usa LENIENT para validar solo la forma. */
 public record Context(Predicate<String> npcExists,Predicate<String> itemExists,Predicate<String> commandAllowed){
  public static final Context LENIENT=new Context(s->true,s->true,s->true);
 }
 private QuestRules(){}
 static String n(long v){return NumberFormat.getIntegerInstance(Locale.ROOT).format(v);}
 public static boolean validId(String id){return id!=null&&id.matches("[a-z0-9_]{1,32}");}
 public static List<NickProblem> validate(Quest q,Context c){
  var out=new ArrayList<NickProblem>();
  if(!validId(q.id())){out.add(NickProblem.of("zianmanager.quest.err.bad_id","El id «%s» no vale: usa de 1 a 32 letras minúsculas sin tilde, números o _. Ejemplo: guardian_1",String.valueOf(q.id())));return out;}
  if(q.name()==null||q.name().isBlank()||q.name().length()>MAX_NAME)out.add(NickProblem.of("zianmanager.quest.err.bad_name","La misión %s necesita un nombre de 1 a 48 caracteres.",q.id()));
  if(q.startNpc()==null||!c.npcExists().test(q.startNpc()))out.add(NickProblem.of("zianmanager.quest.err.no_start_npc","La misión %s no tiene un NPC de inicio válido: elígelo de la lista de NPC.",q.id()));
  if(q.steps().isEmpty()||q.steps().size()>MAX_STEPS)out.add(NickProblem.of("zianmanager.quest.err.steps","La misión %s necesita de 1 a 16 pasos; ahora tiene %s.",q.id(),n(q.steps().size())));
  int i=0;
  for(var s:q.steps()){i++;
   if(s.npc()==null||s.npc().isEmpty()||!c.npcExists().test(s.npc()))out.add(NickProblem.of("zianmanager.quest.err.step_no_npc","El paso %s no tiene un NPC válido: elígelo de la lista de NPC.",n(i)));
   if(s.text()!=null&&s.text().length()>MAX_TEXT)out.add(NickProblem.of("zianmanager.quest.err.step_text","El texto del paso %s supera los 400 caracteres: acórtalo.",n(i)));
   if(s.deliveries().size()>MAX_DELIVERIES)out.add(NickProblem.of("zianmanager.quest.err.deliveries","El paso %s tiene más de 8 entregas: quita las que sobren.",n(i)));
   var seen=new HashSet<String>();
   for(var d:s.deliveries()){
    if(d.count()<1||d.count()>MAX_COUNT)out.add(NickProblem.of("zianmanager.quest.err.delivery_count","Una entrega del paso %s pide %s unidades: debe ser de 1 a 2.304.",n(i),n(d.count())));
    if(d.item()==null||d.item().isEmpty()||!c.itemExists().test(d.item()))out.add(NickProblem.of("zianmanager.quest.err.delivery_item","El objeto «%s» de una entrega del paso %s no existe: usa «Añadir objeto de la mano».",String.valueOf(d.item()),n(i)));
    else if(!seen.add(d.item()))out.add(NickProblem.of("zianmanager.quest.err.delivery_dup","El objeto «%s» está repetido en el paso %s: junta las cantidades en una sola entrega.",d.item(),n(i)));
   }
  }
  if(q.rewards().size()>MAX_REWARDS)out.add(NickProblem.of("zianmanager.quest.err.rewards","La misión %s tiene más de 12 recompensas: quita las que sobren.",q.id()));
  for(var r:q.rewards()){
   boolean hasItem=r.item()!=null&&!r.item().isEmpty();
   if(hasItem&&r.isCommand())out.add(NickProblem.of("zianmanager.quest.err.reward_both","Una recompensa no puede ser objeto y comando a la vez: sepáralas."));
   else if(r.isCommand()){if(!c.commandAllowed().test(r.command()))out.add(NickProblem.of("zianmanager.quest.err.reward_command","El comando «%s» no está en la lista blanca: pide a un OP 4 que lo añada o elige otro.",r.command()));}
   else if(!hasItem||!c.itemExists().test(r.item()))out.add(NickProblem.of("zianmanager.quest.err.reward_item","El objeto «%s» de una recompensa no existe: usa «Añadir objeto de la mano».",String.valueOf(r.item())));
   else if(r.count()<1||r.count()>MAX_COUNT)out.add(NickProblem.of("zianmanager.quest.err.reward_count","Una recompensa pide %s unidades: debe ser de 1 a 2.304.",n(r.count())));
  }
  if(q.cooldownSeconds()<0||q.cooldownSeconds()>MAX_COOLDOWN)out.add(NickProblem.of("zianmanager.quest.err.cooldown","La espera de la misión %s (%s s) debe estar entre 0 y 2.592.000 s (30 días).",q.id(),n(q.cooldownSeconds())));
  return out;
 }
}
