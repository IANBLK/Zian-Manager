package com.ianblk.zianmanager;
import com.google.gson.*;
import com.ianblk.zianmanager.core.Definitions.NpcSpec;
import com.ianblk.zianmanager.nick.NickProblem;
import com.ianblk.zianmanager.quest.*;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import java.util.*;

/** Misiones por pasos entre NPC: carga al iniciar, diálogo del NPC (empezar, entregar, continuar) y recompensas. Todo se decide en el servidor. */
public final class QuestRuntime{
 public static final String PERMISSION="admin.quests";
 private static volatile QuestService service;private static volatile QuestPlay play;private static volatile MinecraftServer server;
 private QuestRuntime(){}
 public static void register(){
  NeoForge.EVENT_BUS.addListener((ServerStartedEvent e)->start(e.getServer()));
  NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e)->{service=null;play=null;server=null;QuestAdmin.clearPending();});
  NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e)->QuestAdmin.clearPending(e.getEntity().getUUID()));
  NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent e)->{if(e.getEntity() instanceof ServerPlayer player)cancelled(player);});
 }
 private static void start(MinecraftServer value){
  try{
   var config=FMLPaths.CONFIGDIR.get().resolve("zianmanager");
   var created=new QuestService(config.resolve("quests.json"),config.resolve("quest-commands.json"),config.resolve("config-backups"),config.resolve("config-changes.jsonl"),System::currentTimeMillis);
   play=new QuestPlay(created.store(),new QuestProgress(value.getWorldPath(LevelResource.ROOT).resolve("data/zianmanager/quest_progress"),value.getWorldPath(LevelResource.ROOT).resolve("data/zianmanager/quest_progress.json")),()->created.settings().maxActive());
   service=created;server=value;
   ZianManager.LOGGER.info("Zian Manager quests ready: {} quests, {} whitelisted reward commands, {} players with progress",created.store().all().size(),created.commands().commands().size(),play.progress().size());
  }catch(RuntimeException error){service=null;play=null;ZianManager.LOGGER.error("Zian Manager quests unavailable; files preserved",error);}
 }
 public static QuestService service(){return service;}
 public static QuestPlay play(){return play;}
 public static boolean itemExists(String id){var rl=id==null?null:ResourceLocation.tryParse(id);return rl!=null&&BuiltInRegistries.ITEM.containsKey(rl)&&!BuiltInRegistries.ITEM.get(rl).equals(net.minecraft.world.item.Items.AIR);}
 public static boolean npcExists(String id){
  try{return ManagerRuntime.get().store().data().npcs().containsKey(UUID.fromString(id));}catch(RuntimeException error){return false;}
 }
 public static QuestService.Env env(){return new QuestService.Env(QuestRuntime::npcExists,QuestRuntime::itemExists);}
 public static Component text(NickProblem p,ChatFormatting color){return NickRuntime.text(p,color);}
 /** Inventario real del jugador (sin armadura): cuenta y quita por tipo de objeto; give devuelve al inventario y, si no cabe, al suelo. */
 private record PlayerBag(ServerPlayer player) implements QuestPlay.Bag{
  private static net.minecraft.world.item.Item item(String id){return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));}
  private List<ItemStack> stacks(){var all=new ArrayList<ItemStack>(player.getInventory().items);all.addAll(player.getInventory().offhand);return all;}
  public int count(String id){var item=item(id);int n=0;for(var s:stacks())if(s.is(item)&&plain(s))n+=s.getCount();return n;}
  public boolean take(String id,int n){
   if(count(id)<n)return false;var item=item(id);int left=n;
   for(var s:stacks()){if(left==0)break;if(s.is(item)&&plain(s)){int k=Math.min(left,s.getCount());s.shrink(k);left-=k;}}
   player.getInventory().setChanged();return true;
  }
  public void give(String id,int n){QuestRuntime.give(player,item(id),n);}
 }
 /** Solo cuentan los objetos «normales»: sin nombre personalizado, encantamientos (ni libros encantados) ni daño. */
 static boolean plain(ItemStack s){return !s.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME)&&!s.isEnchanted()&&!s.has(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS)&&!s.isDamaged();}
 static void give(ServerPlayer player,net.minecraft.world.item.Item item,int count){
  int left=count;
  while(left>0){var stack=new ItemStack(item,Math.min(left,item.getDefaultMaxStackSize()));left-=stack.getCount();if(!player.getInventory().add(stack)&&!stack.isEmpty())player.drop(stack,false);}
 }
 /** Cancela sin premio las misiones cuya definición se borró y avisa al jugador. Al conectarse y tras borrar o deshacer, para los conectados. */
 static void cancelled(ServerPlayer player){
  var p=play;if(p==null)return;
  for(var id:p.cancelOrphans(player.getUUID())){
   say(player,Component.translatableWithFallback("zianmanager.quest.play.cancelled","La misión %s ya no existe y se ha cancelado. No hay recompensa.",id).withStyle(ChatFormatting.YELLOW));
   ZianManager.LOGGER.info("[ZIAN-AUDIT] module=misiones op=cancel quest={} player={}({}) result=DONE reason=deleted",id,player.getGameProfile().getName(),player.getUUID());
  }
 }
 static void cancelledOnline(){var s=server;if(s!=null)for(var player:List.copyOf(s.getPlayerList().getPlayers()))cancelled(player);}
 private static void say(ServerPlayer player,Component text){player.sendSystemMessage(Messages.format(text));}
 /** Añade al diálogo del NPC lo que ofrece: una entrada «quests» con el texto y un botón por misión. */
 static void dialogue(ServerPlayer player,String npc,JsonObject out,JsonArray actions){
  var p=play;if(p==null)return;
  var list=new JsonArray();var bag=new PlayerBag(player);
  for(var o:p.offers(player.getUUID(),npc,System.currentTimeMillis())){
   if(list.size()>=6)break;
   var q=o.quest();var e=new JsonObject();boolean start=o.kind()==QuestPlay.Kind.START;
   e.addProperty("id",q.id());e.addProperty("name",q.name());e.addProperty("kind",start?"start":"step");
   var items=new JsonArray();
   if(!start){var step=q.steps().get(o.step());e.addProperty("text",step.text());e.addProperty("number",o.step()+1);e.addProperty("of",q.steps().size());
    for(var d:step.deliveries()){var x=new JsonObject();x.addProperty("item",d.item());x.addProperty("count",d.count());x.addProperty("have",bag.count(d.item()));items.add(x);}}
   e.add("items",items);list.add(e);
   var a=new JsonObject();a.addProperty("id",(start?"start:":"step:")+q.id());a.addProperty("label",q.name());a.addProperty("quest",true);a.addProperty("deliver",items.size()>0);a.addProperty("kind",start?"start":"step");actions.add(a);
  }
  out.add("quests",list);
 }
 /** Botón de misión del diálogo: id = "start:misión" o "step:misión". Vuelve a abrir el diálogo con el resultado. */
 static void handle(ServerPlayer player,NpcSpec npc,String button){
  var p=play;if(p==null)throw new IllegalArgumentException("Las misiones no están disponibles; revisa el registro del servidor.");
  int colon=button.indexOf(':');if(colon<0)throw new IllegalArgumentException("Botón inexistente");
  String kind=button.substring(0,colon),id=button.substring(colon+1);long now=System.currentTimeMillis();String where=npc.uuid().toString();
  QuestPlay.Result result=switch(kind){case "start"->p.start(player.getUUID(),id,where,now);case "step"->p.advance(player.getUUID(),id,where,new PlayerBag(player),now);default->throw new IllegalArgumentException("Botón inexistente");};
  var audit="[ZIAN-AUDIT] module=misiones op={} quest={} player={}({}) npc={} result={}";
  if(!result.ok()){say(player,text(result.problem(),ChatFormatting.RED));ZianManager.LOGGER.info(audit,kind,id,player.getGameProfile().getName(),player.getUUID(),where,"REJECTED "+result.problem().key());}
  else if(kind.equals("start")){say(player,Component.translatableWithFallback("zianmanager.quest.play.started","Misión iniciada: %s.",p(id)).withStyle(ChatFormatting.GREEN));ZianManager.LOGGER.info(audit,"start",id,player.getGameProfile().getName(),player.getUUID(),where,"DONE");}
  else if(result.completed()==null){say(player,Component.translatableWithFallback("zianmanager.quest.play.step_done","Paso completado. Sigue con el siguiente.").withStyle(ChatFormatting.GREEN));ZianManager.LOGGER.info(audit,"step",id,player.getGameProfile().getName(),player.getUUID(),where,"DONE");}
  else{ZianManager.LOGGER.info(audit,"complete",id,player.getGameProfile().getName(),player.getUUID(),where,"DONE");rewards(player,result.completed());}
  ManagerRuntime.get().openDialogue(player,npc);
 }
 private static String p(String id){var q=service==null?null:service.store().get(id);return q==null?id:q.name();}
 /** Avisa a los admins conectados con zianmanager.admin.quests de que una recompensa de comando falló (ya está en el registro). */
 private static void adminAlert(Quest q,ServerPlayer who,String command){
  var s=server;if(s==null)return;
  var text=Component.translatableWithFallback("zianmanager.quest.play.reward_failed_admin","Recompensa pendiente: el comando «%s» de la misión %s falló para %s. No se reintenta; revísalo (queda en el registro).",command,q.id(),who.getGameProfile().getName()).withStyle(ChatFormatting.RED);
  for(var admin:List.copyOf(s.getPlayerList().getPlayers()))if(QuestAdmin.allowed(admin.createCommandSourceStack()))say(admin,text);
 }
 /** El progreso ya está guardado: aquí no se repite nada si algo falla, solo se avisa y se deja registro. */
 private static void rewards(ServerPlayer player,Quest q){
  say(player,Component.translatableWithFallback("zianmanager.quest.play.completed","¡Misión completada: %s!",q.name()).withStyle(ChatFormatting.GOLD));
  var s=service;boolean failed=false;
  for(var r:q.rewards()){
   try{
    if(r.isCommand()){
     if(s==null||!s.commands().allowed(r.command())){failed=true;ZianManager.LOGGER.error("[ZIAN-AUDIT] module=misiones op=reward quest={} player={} command={} result=REFUSED reason=not-whitelisted",q.id(),player.getUUID(),r.command());adminAlert(q,player,r.command());continue;}
     String command=r.command().replace("{player}",player.getGameProfile().getName());var dispatcher=server.getCommands().getDispatcher();
     int result=dispatcher.execute(command,server.createCommandSourceStack().withLevel(player.serverLevel()).withPosition(player.position()).withPermission(4));
     if(result>0)ZianManager.LOGGER.info("[ZIAN-AUDIT] module=misiones op=reward quest={} player={} command={} result=DONE",q.id(),player.getUUID(),r.command());
     else{failed=true;ZianManager.LOGGER.error("[ZIAN-AUDIT] module=misiones op=reward quest={} player={} command={} result=FAILED reason=no-effect; not retried",q.id(),player.getUUID(),r.command());adminAlert(q,player,r.command());}
    }else{
     var item=BuiltInRegistries.ITEM.get(ResourceLocation.parse(r.item()));give(player,item,r.count());
     say(player,Component.translatableWithFallback("zianmanager.quest.play.reward_item","Recompensa: %s × %s.",r.count(),new ItemStack(item).getHoverName()).withStyle(ChatFormatting.GREEN));
     ZianManager.LOGGER.info("[ZIAN-AUDIT] module=misiones op=reward quest={} player={} item={} count={} result=DONE",q.id(),player.getUUID(),r.item(),r.count());
    }
   }catch(Exception error){failed=true;ZianManager.LOGGER.error("[ZIAN-AUDIT] module=misiones op=reward quest={} player={} result=FAILED; not retried",q.id(),player.getUUID(),error);if(r.isCommand())adminAlert(q,player,r.command());}
  }
  if(failed)say(player,Component.translatableWithFallback("zianmanager.quest.play.reward_failed","Alguna recompensa no se pudo entregar. Avisa a un administrador; queda registrada.").withStyle(ChatFormatting.RED));
 }
}
