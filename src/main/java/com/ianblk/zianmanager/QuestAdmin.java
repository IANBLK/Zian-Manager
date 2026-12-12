package com.ianblk.zianmanager;
import com.google.gson.*;
import com.ianblk.zianmanager.nick.*;
import com.ianblk.zianmanager.permission.ManagerPermissions;
import com.ianblk.zianmanager.quest.*;
import net.minecraft.server.level.ServerPlayer;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Pantallas «Misiones», editor y lista blanca del panel de admin, más las operaciones comunes con los comandos. Cada acción vuelve a comprobar el permiso en el servidor. */
final class QuestAdmin{
 static final int PAGE=6;
 private static final long CONFIRM_MS=30_000;
 private record Pending(NickRuntime.Outcome outcome,String draft){}
 private static final Map<UUID,Pending> pending=new ConcurrentHashMap<>();
 private static final Map<String,Long> armed=new ConcurrentHashMap<>();
 static void clearPending(){pending.clear();armed.clear();}
 static void clearPending(UUID id){pending.remove(id);}
 private QuestAdmin(){}
 static boolean allowed(net.minecraft.commands.CommandSourceStack source){return ManagerPermissions.allows(source,QuestRuntime.PERMISSION,true);}
 private static void require(ServerPlayer player){if(!ManagerPermissions.allows(player.createCommandSourceStack(),"admin",true)||!allowed(player.createCommandSourceStack()))throw new TranslatableException("zianmanager.error.need_permission","Necesitas %s","zianmanager.admin.quests");}
 private static NickRuntime.Outcome fail(NickProblem p){return new NickRuntime.Outcome('e',p);}
 private static NickRuntime.Outcome done(String key,String fallback,Object... args){return new NickRuntime.Outcome('o',NickProblem.of(key,fallback,args));}
 private static void audit(NickService.Actor actor,String op,String result,String detail){ZianManager.LOGGER.info("[ZIAN-AUDIT] module=misiones admin={}({}) op={} result={} detail={}",actor.name(),actor.uuid(),op,result,detail);}
 /** Confirmación doble: la primera orden solo avisa; la misma orden repetida en 30 segundos se ejecuta. */
 static boolean confirmed(UUID actor,String op,String arg){
  long now=System.currentTimeMillis();armed.values().removeIf(t->now-t>CONFIRM_MS);String key=actor+"|"+op+"|"+arg;var before=armed.get(key);
  if(before!=null&&now-before<=CONFIRM_MS){armed.remove(key);return true;}
  armed.put(key,now);return false;
 }
 /** Operaciones comunes de comandos y GUI. op4 = el actor es OP 4 comprobado ahora en el servidor. arm = pedir confirmación doble. */
 static NickRuntime.Outcome execute(NickService.Actor actor,boolean op4,String op,String arg,boolean arm){
  var s=QuestRuntime.service();var p=QuestRuntime.play();
  if(s==null||p==null)return fail(NickProblem.of("zianmanager.quest.err.not_ready","Las misiones no están disponibles; revisa el registro del servidor."));
  try{
   if(arm&&!confirmed(actor.uuid(),op,arg))return new NickRuntime.Outcome('w',NickProblem.of("zianmanager.quest.cmd.confirm","Esto cambia datos de misiones (%s). Repite la orden en 30 segundos para confirmar.",op.equals("undo")?"deshacer":arg));
   switch(op){
    case "delete"->{s.delete(actor,arg);audit(actor,op,"DONE",arg);QuestRuntime.cancelledOnline();return done("zianmanager.quest.cmd.deleted","Misión %s borrada.",arg);}
    case "undo"->{s.undo(actor,op4);audit(actor,op,"DONE","-");QuestRuntime.cancelledOnline();return done("zianmanager.quest.cmd.undone","Último cambio de misiones o de la lista blanca deshecho.");}
    case "max_active"->{int n;try{n=Integer.parseInt(arg.trim());}catch(NumberFormatException error){throw QuestService.error("zianmanager.quest.err.max_active","El máximo de misiones activas debe estar entre 1 y 50 (por defecto 10).");}s.setMaxActive(actor,n);audit(actor,op,"DONE",arg);return done("zianmanager.quest.cmd.max_active","Máximo de misiones activas por jugador: %s.",n);}
    case "cmd_add"->{s.addCommand(actor,arg,op4);audit(actor,op,"DONE",arg);return done("zianmanager.quest.cmd.cmd_added","Comando añadido a la lista blanca.");}
    case "cmd_remove"->{s.removeCommand(actor,arg,op4);audit(actor,op,"DONE",arg);return done("zianmanager.quest.cmd.cmd_removed","Comando quitado de la lista blanca.");}
    default->throw new IllegalArgumentException(op);
   }
  }catch(NickException error){audit(actor,op,"REJECTED",error.getMessage());return fail(error.problem());}
 }
 static NickRuntime.Outcome save(NickService.Actor actor,boolean op4,JsonObject quest,boolean create){
  var s=QuestRuntime.service();
  if(s==null)return fail(NickProblem.of("zianmanager.quest.err.not_ready","Las misiones no están disponibles; revisa el registro del servidor."));
  Quest q;
  try{q=QuestJson.quest(quest);}catch(RuntimeException error){return fail(NickProblem.of("zianmanager.quest.err.bad_form","El formulario de la misión no es válido; vuelve a abrirlo."));}
  try{s.save(actor,q,create,QuestRuntime.env(),op4);audit(actor,create?"create":"edit",op4?"DONE-OP4":"DONE",q.id());return done("zianmanager.quest.cmd.saved","Misión %s guardada.",q.id());}
  catch(NickException error){audit(actor,create?"create":"edit","REJECTED",error.getMessage());return fail(error.problem());}
 }
 static NickRuntime.Outcome reset(NickService.Actor actor,UUID target,String targetName,String quest){
  var p=QuestRuntime.play();if(p==null)return fail(NickProblem.of("zianmanager.quest.err.not_ready","Las misiones no están disponibles; revisa el registro del servidor."));
  try{p.reset(target,quest);audit(actor,"reset","DONE",targetName+" "+quest);return done("zianmanager.quest.cmd.reset","Progreso de %s reiniciado (%s).",targetName,quest==null?"*":quest);}
  catch(NickException error){audit(actor,"reset","REJECTED",error.getMessage());return fail(error.problem());}
 }
 private static String npcName(String id){
  try{var n=ManagerRuntime.get().store().data().npcs().get(UUID.fromString(id));return n==null?"?":n.name();}catch(RuntimeException error){return "?";}
 }
 /** Rellena la vista. quests: id = página; quest: id = misión ("" = nueva); questwl: id = página. */
 static void fill(ServerPlayer player,String type,String id,JsonObject out,JsonArray list){
  require(player);var s=QuestRuntime.service();if(s==null)throw new IllegalArgumentException("Las misiones no están disponibles; revisa el registro del servidor.");
  var notice=pending.remove(player.getUUID());NickProblem problem=null;char kind='o';
  if(notice!=null){problem=notice.outcome().message();kind=notice.outcome().kind();}
  int page=0;try{page=Integer.parseInt(id.isEmpty()||type.equals("quest")?"0":id);}catch(NumberFormatException ignored){}
  if(type.equals("quests")){
   var rows=new ArrayList<>(s.store().all().values());rows.sort(Comparator.comparing(q->q.name().toLowerCase(Locale.ROOT)));
   int pages=Math.max(1,(rows.size()+PAGE-1)/PAGE);page=Math.max(0,Math.min(page,pages-1));
   for(int i=page*PAGE;i<Math.min(rows.size(),(page+1)*PAGE);i++){var q=rows.get(i);var o=new JsonObject();o.addProperty("id",q.id());o.addProperty("name",q.name());o.addProperty("steps",q.steps().size());o.addProperty("repeatable",q.repeatable());o.addProperty("npc",npcName(q.startNpc()));list.add(o);}
   out.addProperty("page",page);out.addProperty("pages",pages);out.addProperty("total",rows.size());out.addProperty("maxActive",s.settings().maxActive());out.addProperty("maxDefault",QuestSettings.DEFAULT_MAX_ACTIVE);
   if(problem==null&&s.store().blocked()!=null){problem=s.store().blocked();kind='e';}
   if(problem==null&&s.settings().blocked()!=null){problem=s.settings().blocked();kind='e';}
  }else if(type.equals("quest")){
   var existing=id.isEmpty()?null:s.store().get(id);
   JsonObject quest;
   if(notice!=null&&notice.draft()!=null)quest=JsonParser.parseString(notice.draft()).getAsJsonObject();
   else if(existing!=null)quest=QuestJson.json(existing);
   else{quest=QuestJson.json(new Quest("",  "",  "",List.of(new Quest.Step("","",List.of())),List.of(),false,0));}
   out.add("quest",quest);out.addProperty("isNew",existing==null);
   var npcs=new JsonArray();var all=new ArrayList<>(ManagerRuntime.get().store().data().npcs().values());all.sort(Comparator.comparing(n->n.name().toLowerCase(Locale.ROOT)));
   for(var n:all.subList(0,Math.min(300,all.size()))){var o=new JsonObject();o.addProperty("id",n.uuid().toString());o.addProperty("name",n.name()+" · "+(int)n.point().x()+", "+(int)n.point().y()+", "+(int)n.point().z());npcs.add(o);}
   out.add("npcs",npcs);
   var cmds=new JsonArray();s.commands().commands().forEach(c->{var o=new JsonObject();o.addProperty("id",c);o.addProperty("name",c);cmds.add(o);});out.add("commands",cmds);
   out.addProperty("canCommands",ManagerPermissions.allowsQuestCommands(player.createCommandSourceStack()));
  }else{
   var rows=new ArrayList<>(s.commands().commands());int pages=Math.max(1,(rows.size()+PAGE-1)/PAGE);page=Math.max(0,Math.min(page,pages-1));
   for(int i=page*PAGE;i<Math.min(rows.size(),(page+1)*PAGE);i++){var o=new JsonObject();o.addProperty("id",rows.get(i));o.addProperty("name",rows.get(i));o.addProperty("uses",String.join(", ",s.usedBy(rows.get(i))));list.add(o);}
   out.addProperty("page",page);out.addProperty("pages",pages);out.addProperty("total",rows.size());
   out.addProperty("canCommands",ManagerPermissions.allowsQuestCommands(player.createCommandSourceStack()));
   if(problem==null&&s.commands().blocked()!=null){problem=s.commands().blocked();kind='e';}
  }
  if(problem!=null){out.addProperty("noticeKey",problem.key());var args=new JsonArray();problem.args().forEach(a->args.add(String.valueOf(a)));out.add("noticeArgs",args);out.addProperty("noticeKind",String.valueOf(kind));}
 }
 /** Acciones de las pantallas; tras cada una se vuelve a enviar una vista con el resultado. */
 static void action(ServerPlayer player,String type,String id,String operation,JsonObject f){
  require(player);var actor=NickRuntime.actor(player.createCommandSourceStack());boolean op4=ManagerPermissions.allowsQuestCommands(player.createCommandSourceStack());
  String text=f.has("command")?f.get("command").getAsString():"";if(text.length()>CommandList.MAX_LENGTH+1)throw new TranslatableException("zianmanager.error.text_too_long","Texto demasiado largo");
  NickRuntime.Outcome outcome;String draft=null;String next=type,nextId=id;
  switch(operation){
   case "save"->{
    if(!type.equals("quest")||!f.has("quest")||!f.get("quest").isJsonObject())throw new IllegalArgumentException("Acción inválida");
    var quest=f.getAsJsonObject("quest");draft=quest.toString();
    outcome=save(actor,op4,quest,id.isEmpty());
    if(outcome.ok()){next="quests";nextId="";draft=null;}else nextId=id;
   }
   case "delete"->{if(!type.equals("quest")||id.isEmpty())throw new IllegalArgumentException("Acción inválida");outcome=execute(actor,op4,"delete",id,false);next=outcome.ok()?"quests":"quest";nextId=outcome.ok()?"":id;}
   case "undo"->{if(!Set.of("quests","questwl").contains(type))throw new IllegalArgumentException("Acción inválida");outcome=execute(actor,op4,"undo","",true);nextId="";}
   case "max_active"->{if(!type.equals("quests"))throw new IllegalArgumentException("Acción inválida");outcome=execute(actor,op4,"max_active",f.has("max")&&f.get("max").isJsonPrimitive()?f.get("max").getAsString():"",false);nextId="";}
   case "cmd_add","cmd_remove"->{if(!type.equals("questwl")&&!type.equals("quest"))throw new IllegalArgumentException("Acción inválida");outcome=execute(actor,op4,operation,text,true);next="questwl";nextId="";}
   default->throw new IllegalArgumentException("Acción inválida");
  }
  pending.put(player.getUUID(),new Pending(outcome,draft));
  ManagerRuntime.get().view(player,next,nextId,null,"");
 }
}
