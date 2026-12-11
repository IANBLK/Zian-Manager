package com.ianblk.zianmanager;
import com.google.gson.*;
import com.ianblk.zianmanager.nick.*;
import com.ianblk.zianmanager.permission.ManagerPermissions;
import com.ianblk.zianmanager.skin.*;
import net.minecraft.server.level.ServerPlayer;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Pantalla «Skins» del panel de admin y operaciones comunes con los comandos. Cada acción vuelve a comprobar el permiso en el servidor. */
final class SkinAdmin{
 static final int PAGE=5;
 private static final Map<UUID,NickRuntime.Outcome> pending=new ConcurrentHashMap<>();
 static void clearPending(){pending.clear();}
 static void clearPending(UUID id){pending.remove(id);}
 private SkinAdmin(){}
 static boolean allowed(net.minecraft.commands.CommandSourceStack source){return ManagerPermissions.allows(source,SkinRuntime.PERMISSION,true);}
 private static void require(ServerPlayer player){if(!SkinRuntime.isAdmin(player))throw new TranslatableException("zianmanager.error.need_permission","Necesitas %s","zianmanager.admin.skins");}
 static NickRuntime.Outcome fail(NickProblem p){return new NickRuntime.Outcome('e',p);}
 private static NickRuntime.Outcome done(String key,String fallback,Object... args){return new NickRuntime.Outcome('o',NickProblem.of(key,fallback,args));}
 static void audit(NickService.Actor actor,String op,String result,String detail){ZianManager.LOGGER.info("[ZIAN-AUDIT] module=skins admin={}({}) op={} result={} detail={}",actor.name(),actor.uuid(),op,result,detail);}
 static void notice(ServerPlayer player,NickRuntime.Outcome outcome){pending.put(player.getUUID(),outcome);}
 /** El id que el admin escribe puede ir sin el prefijo custom_. */
 static String fullId(String id){return id.startsWith(SkinStore.PREFIX)?id:SkinStore.PREFIX+id;}
 /** Aprobar, rechazar, cambiar modelo y deshacer. arm = pedir confirmación doble (rechazar y deshacer). */
 static NickRuntime.Outcome execute(NickService.Actor actor,String op,String arg,boolean arm){
  var s=SkinRuntime.service();
  if(s==null)return fail(NickProblem.of("zianmanager.skin.err.not_ready","Las skins no están disponibles; revisa el registro del servidor."));
  try{
   if(arm&&!QuestAdmin.confirmed(actor.uuid(),"skin_"+op,arg))return new NickRuntime.Outcome('w',NickProblem.of("zianmanager.skin.cmd.confirm","Esto cambia datos de skins (%s). Repite la orden en 30 segundos para confirmar.",op.equals("undo")?"deshacer":arg));
   switch(op){
    case "approve"->{s.approve(actor,arg);audit(actor,op,"DONE",arg);SkinRuntime.changed();return done("zianmanager.skin.cmd.approved","Skin %s aprobada: ya se puede asignar a un NPC.",arg);}
    case "reject"->{s.reject(actor,arg,SkinRuntime::usage);audit(actor,op,"DONE",arg);SkinRuntime.changed();return done("zianmanager.skin.cmd.rejected","Skin %s rechazada y su PNG borrado.",arg);}
    case "slim_on","slim_off"->{s.setSlim(actor,arg,op.equals("slim_on"));audit(actor,op,"DONE",arg);SkinRuntime.changed();return done("zianmanager.skin.cmd.model","Modelo de %s cambiado.",arg);}
    case "undo"->{s.undo(actor);audit(actor,op,"DONE","-");SkinRuntime.changed();return done("zianmanager.skin.cmd.undone","Último cambio de skins deshecho.");}
    default->throw new IllegalArgumentException(op);
   }
  }catch(NickException error){audit(actor,op,"REJECTED",error.getMessage());return fail(error.problem());}
 }
 /** source = "file" o "link": solo para el registro. */
 static NickRuntime.Outcome upload(NickService.Actor actor,String name,boolean slim,byte[] data,String source){
  var s=SkinRuntime.service();
  if(s==null)return fail(NickProblem.of("zianmanager.skin.err.not_ready","Las skins no están disponibles; revisa el registro del servidor."));
  try{var e=s.upload(actor,name,slim,data);audit(actor,"upload-"+source,"DONE",e.id()+" sha256="+e.sha256());SkinRuntime.changed();return done("zianmanager.skin.cmd.uploaded","Skin %s subida: queda pendiente hasta que un OP la apruebe.",e.id());}
  catch(NickException error){audit(actor,"upload-"+source,"REJECTED",error.getMessage());return fail(error.problem());}
 }
 /** Rellena la vista; id = página. */
 static void fill(ServerPlayer player,String type,String id,JsonObject out,JsonArray list){
  require(player);var s=SkinRuntime.service();if(s==null)throw new IllegalArgumentException("Las skins no están disponibles; revisa el registro del servidor.");
  var notice=pending.remove(player.getUUID());NickProblem problem=null;char kind='o';
  if(notice!=null){problem=notice.message();kind=notice.kind();}
  int page=0;try{page=Integer.parseInt(id.isEmpty()?"0":id);}catch(NumberFormatException ignored){}
  var rows=new ArrayList<>(s.store().all().values());
  rows.sort(Comparator.comparing((SkinStore.Entry e)->e.state()==SkinStore.State.APPROVED).thenComparing(e->e.name().toLowerCase(Locale.ROOT)));
  int pages=Math.max(1,(rows.size()+PAGE-1)/PAGE);page=Math.max(0,Math.min(page,pages-1));
  for(int i=page*PAGE;i<Math.min(rows.size(),(page+1)*PAGE);i++){
   var e=rows.get(i);var o=new JsonObject();o.addProperty("id",e.id());o.addProperty("name",e.name());o.addProperty("slim",e.slim());o.addProperty("approved",e.state()==SkinStore.State.APPROVED);o.addProperty("sha",e.sha256());o.addProperty("by",e.uploadedBy()==null?"?":e.uploadedBy().name());o.addProperty("used",SkinRuntime.usage(e.id()));list.add(o);
  }
  out.addProperty("page",page);out.addProperty("pages",pages);out.addProperty("total",rows.size());
  out.addProperty("pendingTotal",rows.stream().filter(e->e.state()==SkinStore.State.PENDING).count());
  if(problem==null&&s.store().blocked()!=null){problem=s.store().blocked();kind='e';}
  if(problem!=null){out.addProperty("noticeKey",problem.key());var args=new JsonArray();problem.args().forEach(a->args.add(String.valueOf(a)));out.add("noticeArgs",args);out.addProperty("noticeKind",String.valueOf(kind));}
 }
 /** Acciones de la pantalla; tras cada una se vuelve a enviar la vista con el resultado. */
 static void action(ServerPlayer player,String type,String id,String operation,JsonObject f){
  require(player);var actor=NickRuntime.actor(player.createCommandSourceStack());
  String skin=f.has("skin")?f.get("skin").getAsString():"";if(skin.length()>48)throw new TranslatableException("zianmanager.error.text_too_long","Texto demasiado largo");
  NickRuntime.Outcome outcome;
  switch(operation){
   case "approve","slim_on","slim_off","reject"->outcome=execute(actor,operation,skin,false);
   case "undo"->outcome=execute(actor,"undo","",true);
   case "link"->{
    String name=f.has("name")?f.get("name").getAsString():"",url=f.has("url")?f.get("url").getAsString():"";
    if(name.length()>32||url.length()>512)throw new TranslatableException("zianmanager.error.text_too_long","Texto demasiado largo");
    boolean slim=f.has("slim")&&f.get("slim").getAsBoolean();
    outcome=new NickRuntime.Outcome('w',NickProblem.of("zianmanager.skin.cmd.downloading","Descargando la skin %s… el resultado llegará al chat.",name));
    SkinRuntime.link(actor,name,url,slim,result->{
     var online=player.getServer()==null?null:player.getServer().getPlayerList().getPlayer(player.getUUID());
     if(online!=null)online.sendSystemMessage(Messages.format(NickRuntime.text(result)));
    });
   }
   default->throw new IllegalArgumentException("Acción inválida");
  }
  pending.put(player.getUUID(),outcome);
  ManagerRuntime.get().view(player,"skins",id,null,"");
 }
}
