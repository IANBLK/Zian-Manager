package com.ianblk.zianmanager;
import com.google.gson.*;
import com.ianblk.zianmanager.nick.NickProblem;
import com.ianblk.zianmanager.permission.ManagerPermissions;
import net.minecraft.server.level.ServerPlayer;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Pantallas «Apodos» y «Palabras bloqueadas» del panel de admin. Cada acción vuelve a comprobar el permiso en el servidor. */
final class NickAdmin{
 static final int PAGE=6;
 private static final Map<UUID,NickRuntime.Outcome> pending=new ConcurrentHashMap<>();
 static void clearPending(){pending.clear();}
 static void clearPending(UUID id){pending.remove(id);}
 private NickAdmin(){}
 private static void require(ServerPlayer player){if(!ManagerPermissions.allows(player.createCommandSourceStack(),"admin",true)||!NickCommands.allowed(player.createCommandSourceStack()))throw new IllegalArgumentException("Necesitas zianmanager.admin.nick");}
 private static String realName(net.minecraft.server.MinecraftServer server,UUID id){
  var online=server.getPlayerList().getPlayer(id);if(online!=null)return online.getGameProfile().getName();
  var known=NickRuntime.knownName(id);if(known!=null)return known;
  return id.toString().substring(0,8);
 }
 /** Rellena la vista; id de «nicks» = "página|búsqueda" (la búsqueda y el paginado se hacen en el servidor: pueden ser más de 2000 apodos). */
 static void fill(ServerPlayer player,String type,String id,JsonObject out,JsonArray list){
  require(player);var service=NickRuntime.service();if(service==null)throw new IllegalArgumentException("Los apodos no están disponibles; revisa el registro del servidor.");
  var notice=pending.remove(player.getUUID());NickProblem problem=null;char kind='o';
  if(notice!=null){problem=notice.message();kind=notice.kind();}
  if(type.equals("nickfilter")){
   var words=new JsonArray();service.filter().words().forEach(words::add);out.add("words",words);
   if(problem==null&&service.filter().blocked()!=null){problem=service.filter().blocked();kind='e';}
  }else{
   int page=0;String search="";int bar=id.indexOf('|');
   try{page=Integer.parseInt(bar<0?"0":id.substring(0,bar));}catch(NumberFormatException ignored){}
   if(bar>=0)search=id.substring(bar+1).trim();if(search.length()>32)search=search.substring(0,32);
   String needle=search.toLowerCase(Locale.ROOT);var server=player.getServer();var rows=new ArrayList<String[]>();
   for(var e:service.store().all().entrySet()){String real=realName(server,e.getKey());if(needle.isEmpty()||e.getValue().nick().toLowerCase(Locale.ROOT).contains(needle)||real.toLowerCase(Locale.ROOT).contains(needle))rows.add(new String[]{e.getKey().toString(),e.getValue().nick(),real});}
   rows.sort(Comparator.comparing(r->r[1].toLowerCase(Locale.ROOT)));
   int pages=Math.max(1,(rows.size()+PAGE-1)/PAGE);page=Math.max(0,Math.min(page,pages-1));
   for(int i=page*PAGE;i<Math.min(rows.size(),(page+1)*PAGE);i++){var o=new JsonObject();o.addProperty("id",rows.get(i)[0]);o.addProperty("name",rows.get(i)[1]);o.addProperty("real",rows.get(i)[2]);list.add(o);}
   out.addProperty("page",page);out.addProperty("pages",pages);out.addProperty("total",rows.size());out.addProperty("search",search);
   var online=new JsonArray();NickRuntime.onlineNames().forEach(n->{var o=new JsonObject();o.addProperty("id",n);o.addProperty("name",n);online.add(o);});out.add("online",online);
   if(problem==null&&service.store().blocked()!=null){problem=service.store().blocked();kind='e';}
  }
  if(problem!=null){out.addProperty("noticeKey",problem.key());var args=new JsonArray();problem.args().forEach(a->args.add(String.valueOf(a)));out.add("noticeArgs",args);out.addProperty("noticeKind",String.valueOf(kind));}
 }
 /** Operaciones de la pantalla; tras cada una se vuelve a enviar la vista con el resultado. */
 static void action(ServerPlayer player,String type,String id,String operation,JsonObject f){
  require(player);var actor=NickRuntime.actor(player.createCommandSourceStack());
  String target=f.has("target")?f.get("target").getAsString():"",text=f.has("nick")?f.get("nick").getAsString():f.has("word")?f.get("word").getAsString():"";
  if(target.length()>64||text.length()>64)throw new IllegalArgumentException("Texto demasiado largo");
  String op=switch(operation){case "nick_set"->"set";case "nick_remove"->"remove";case "nick_undo"->"undo";case "word_add"->"word_add";case "word_remove"->"word_remove";default->throw new IllegalArgumentException("Acción inválida");};
  boolean filterOp=op.startsWith("word_");if(filterOp!=type.equals("nickfilter")&&!op.equals("undo"))throw new IllegalArgumentException("Acción inválida");
  pending.put(player.getUUID(),NickRuntime.execute(actor,op,target,text));
  ManagerRuntime.get().view(player,type,filterOp?"":id,null,"");
 }
}
