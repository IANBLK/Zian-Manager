package com.ianblk.zianmanager;
import com.google.gson.JsonObject;
import com.ianblk.zianmanager.nick.*;
import com.ianblk.zianmanager.permission.ManagerPermissions;
import com.ianblk.zianmanager.streamer.*;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * /zianmanager streamer vincular|desvincular|estado|drops (jugadores, nodo zianmanager.streamer, permitido por defecto),
 * canal registrar|quitar (creadores con zianmanager.streamer.creador, o admin) y activar|desactivar|intervalo|probabilidad|deshacer|sorteo (admin: zianmanager.admin.streamer).
 * Los drops, premios fijos y canjes se editan en la pantalla de la GUI.
 */
final class StreamerCommands{
 private StreamerCommands(){}
 private static boolean player(CommandSourceStack s){return s.getPlayer()!=null&&ManagerPermissions.allows(s,StreamerRuntime.PLAYER,false);}
 private static boolean admin(CommandSourceStack s){return StreamerRuntime.admin(s);}
 private static boolean creatorOrAdmin(CommandSourceStack s){return (s.getPlayer()!=null&&StreamerRuntime.creator(s))||admin(s);}
 private static boolean op4(CommandSourceStack s){return ManagerPermissions.allowsQuestCommands(s);}
 private static int fail(CommandSourceStack source,NickProblem p){source.sendFailure(NickRuntime.text(p,ChatFormatting.RED));return 0;}
 private static int ok(CommandSourceStack source,Component text){source.sendSuccess(()->Messages.format(text),false);return 1;}
 private static int send(CommandSourceStack source,NickRuntime.Outcome outcome){
  if(outcome.ok()||outcome.kind()=='w')source.sendSuccess(()->NickRuntime.text(outcome),true);else source.sendFailure(NickRuntime.text(outcome));
  return outcome.kind()=='e'?0:1;
 }
 private static int config(CommandSourceStack source,String op,String value){var f=new JsonObject();f.addProperty("value",value);return send(source,StreamerAdmin.execute(NickRuntime.actor(source),op4(source),op,f));}
 private static Component state(StreamPlatform.State s){
  return switch(s){
   case OFF->Component.translatableWithFallback("zianmanager.streamer.state.off","apagada");
   case CONNECTING->Component.translatableWithFallback("zianmanager.streamer.state.connecting","conectando");
   case CONNECTED->Component.translatableWithFallback("zianmanager.streamer.state.connected","conectada");
   case ERROR->Component.translatableWithFallback("zianmanager.streamer.state.error","con error");
  };
 }
 private static int link(CommandSourceStack source){
  var m=StreamerRuntime.model();if(m==null)return fail(source,StreamerAdmin.notReady());
  if(!m.config().enabled())return fail(source,NickProblem.of("zianmanager.streamer.err.off","El modo streamer está apagado."));
  if(m.links().blocked()!=null)return fail(source,m.links().blocked());
  String code=m.issueCode(source.getPlayer().getUUID());
  return ok(source,Component.translatableWithFallback("zianmanager.streamer.cmd.link_code","Tu código es %s. Escribe «!zian %s» en el chat de Twitch de %s en los próximos 10 minutos.",code,code,m.config().channel()).withStyle(ChatFormatting.GREEN));
 }
 private static int unlink(CommandSourceStack source,java.util.UUID target,String name){
  var m=StreamerRuntime.model();if(m==null)return fail(source,StreamerAdmin.notReady());
  try{
   boolean removed=m.unlink(target,NickRuntime.actor(source));
   if(!removed)return fail(source,NickProblem.of("zianmanager.streamer.err.unlink_none","%s no tiene ninguna cuenta vinculada.",name));
   ZianManager.LOGGER.info("[ZIAN-AUDIT] module=streamer op=unlink player={} by={} result=DONE",target,source.getTextName());
   return ok(source,Component.translatableWithFallback("zianmanager.streamer.cmd.unlinked","Cuenta de Twitch de %s desvinculada.",name).withStyle(ChatFormatting.GREEN));
  }catch(NickException error){return fail(source,error.problem());}
 }
 private static int status(CommandSourceStack source){
  var m=StreamerRuntime.model();if(m==null)return fail(source,StreamerAdmin.notReady());
  if(!m.config().enabled())source.sendSuccess(()->Messages.format(Component.translatableWithFallback("zianmanager.streamer.cmd.status_off","El modo streamer está apagado.").withStyle(ChatFormatting.YELLOW)),false);
  else{
   var live=m.live();
   ok(source,live.isEmpty()?Component.translatableWithFallback("zianmanager.streamer.cmd.status_none_live","Ningún canal vigilado está en directo."):Component.translatableWithFallback("zianmanager.streamer.cmd.status_live","En directo ahora: %s",String.join(", ",new java.util.TreeSet<>(live))).withStyle(ChatFormatting.LIGHT_PURPLE));
  }
  var player=source.getPlayer();
  if(player!=null){
   var l=m.links().get(player.getUUID());
   if(l==null)ok(source,Component.translatableWithFallback("zianmanager.streamer.cmd.status_unlinked","No tienes cuenta de Twitch vinculada. Usa /zianmanager streamer vincular."));
   else ok(source,Component.translatableWithFallback("zianmanager.streamer.cmd.status_linked","Cuenta de Twitch: %s · tiempo hacia el próximo premio: %s de %s min · premios en cola: %s",l.login(),m.links().seconds(player.getUUID())/60,m.config().intervalMinutes(),m.pending().size(player.getUUID())));
  }
  if(admin(source)){
   var c=StreamerRuntime.connection();
   ok(source,Component.translatableWithFallback("zianmanager.streamer.cmd.status_connection","Conexión con Twitch: %s %s",state(c.state()),c.detail().isEmpty()?Component.empty():Component.translatable(c.detail(),c.args().toArray())).withStyle(c.state()==StreamPlatform.State.ERROR?ChatFormatting.RED:ChatFormatting.GRAY));
   ok(source,Component.translatableWithFallback("zianmanager.streamer.cmd.status_channels","Canales vigilados: %s · vínculos: %s",m.channels(StreamerRuntime.PLATFORM).size(),m.links().state().links().size()));
  }
  return 1;
 }
 private static int pending(CommandSourceStack source){
  var m=StreamerRuntime.model();if(m==null)return fail(source,StreamerAdmin.notReady());
  var list=m.pending().get(source.getPlayer().getUUID());
  if(list.isEmpty())return ok(source,Component.translatableWithFallback("zianmanager.streamer.cmd.pending_none","No tienes premios pendientes."));
  ok(source,Component.translatableWithFallback("zianmanager.streamer.cmd.pending_head","Premios pendientes: %s",list.size()).withStyle(ChatFormatting.GOLD));
  for(var e:list.stream().limit(20).toList()){
   Component line;
   if(e.isCommand())line=Component.translatableWithFallback("zianmanager.streamer.cmd.pending_command"," · premio especial");
   else{var id=ResourceLocation.tryParse(e.item());Component name=id!=null&&BuiltInRegistries.ITEM.containsKey(id)?new ItemStack(BuiltInRegistries.ITEM.get(id)).getHoverName():Component.literal(e.item());line=Component.translatableWithFallback("zianmanager.streamer.cmd.pending_line"," · %s × %s",e.count(),name);}
   source.sendSuccess(()->line,false);
  }
  if(list.size()>20)source.sendSuccess(()->Component.translatableWithFallback("zianmanager.streamer.cmd.pending_more"," … y %s más",list.size()-20),false);
  return 1;
 }
 /** target == null: el propio jugador (creador). Con un jugador: solo admin. */
 private static int channel(CommandSourceStack source,net.minecraft.server.level.ServerPlayer target,boolean add){
  var m=StreamerRuntime.model();if(m==null)return fail(source,StreamerAdmin.notReady());
  var who=target!=null?target:source.getPlayer();
  if(who==null)return fail(source,NickProblem.of("zianmanager.streamer.err.need_player","Indica un jugador."));
  if(target!=null&&!admin(source))return fail(source,NickProblem.of("zianmanager.streamer.err.need_admin","Solo un administrador puede cambiar el canal de otro jugador."));
  if(target==null&&add&&!StreamerRuntime.creator(source))return fail(source,NickProblem.of("zianmanager.streamer.err.need_creator","Necesitas el rango de creador (zianmanager.streamer.creador) para registrar tu canal."));
  try{
   var link=m.links().get(who.getUUID());
   if(add)m.registerChannel(who.getUUID(),NickRuntime.actor(source),StreamerRuntime.PLATFORM);else m.removeChannel(who.getUUID(),NickRuntime.actor(source));
   ZianManager.LOGGER.info("[ZIAN-AUDIT] module=streamer op={} player={} channel={} by={} result=DONE",add?"channel-add":"channel-remove",who.getUUID(),link==null?"-":link.login(),source.getTextName());
   var name=link==null?who.getGameProfile().getName():link.login();
   return ok(source,add?Component.translatableWithFallback("zianmanager.streamer.cmd.channel_added","Canal %s registrado: se vigilará su directo y su chat.",name).withStyle(ChatFormatting.GREEN):Component.translatableWithFallback("zianmanager.streamer.cmd.channel_removed","Canal %s quitado de la vigilancia.",name).withStyle(ChatFormatting.GREEN));
  }catch(NickException error){return fail(source,error.problem());}
 }
 private static int draw(CommandSourceStack source,String channel){
  try{StreamerRuntime.draw(channel);ZianManager.LOGGER.info("[ZIAN-AUDIT] module=streamer op=draw by={} channel={} result=DONE",source.getTextName(),channel);return 1;}
  catch(NickException error){return fail(source,error.problem());}
 }
 static LiteralArgumentBuilder<CommandSourceStack> node(){
  return Commands.literal("streamer").requires(s->player(s)||creatorOrAdmin(s))
   .then(Commands.literal("vincular").requires(StreamerCommands::player).executes(c->link(c.getSource())))
   .then(Commands.literal("desvincular").requires(s->player(s)||admin(s))
     .executes(c->{var p=c.getSource().getPlayer();return p==null?fail(c.getSource(),NickProblem.of("zianmanager.streamer.err.need_player","Indica un jugador.")):unlink(c.getSource(),p.getUUID(),p.getGameProfile().getName());})
     .then(Commands.argument("jugador",EntityArgument.player()).requires(StreamerCommands::admin).executes(c->{var t=EntityArgument.getPlayer(c,"jugador");return unlink(c.getSource(),t.getUUID(),t.getGameProfile().getName());})))
   .then(Commands.literal("estado").requires(s->player(s)||admin(s)).executes(c->status(c.getSource())))
   .then(Commands.literal("drops").requires(StreamerCommands::player).executes(c->pending(c.getSource())))
   .then(Commands.literal("canal").requires(StreamerCommands::creatorOrAdmin)
     .then(Commands.literal("registrar").requires(StreamerCommands::creatorOrAdmin).executes(c->channel(c.getSource(),null,true))
       .then(Commands.argument("jugador",EntityArgument.player()).requires(StreamerCommands::admin).executes(c->channel(c.getSource(),EntityArgument.getPlayer(c,"jugador"),true))))
     .then(Commands.literal("quitar").requires(StreamerCommands::creatorOrAdmin).executes(c->channel(c.getSource(),null,false))
       .then(Commands.argument("jugador",EntityArgument.player()).requires(StreamerCommands::admin).executes(c->channel(c.getSource(),EntityArgument.getPlayer(c,"jugador"),false)))))
   .then(Commands.literal("sorteo").requires(StreamerCommands::admin).executes(c->draw(c.getSource(),null))
     .then(Commands.argument("canal",StringArgumentType.word()).requires(StreamerCommands::admin).executes(c->draw(c.getSource(),StringArgumentType.getString(c,"canal").toLowerCase(java.util.Locale.ROOT)))))
   .then(Commands.literal("activar").requires(StreamerCommands::admin).executes(c->config(c.getSource(),"enabled","true")))
   .then(Commands.literal("desactivar").requires(StreamerCommands::admin).executes(c->config(c.getSource(),"enabled","false")))
   .then(Commands.literal("intervalo").requires(StreamerCommands::admin).then(Commands.argument("minutos",IntegerArgumentType.integer(1,1440)).requires(StreamerCommands::admin).executes(c->config(c.getSource(),"interval",""+IntegerArgumentType.getInteger(c,"minutos")))))
   .then(Commands.literal("probabilidad").requires(StreamerCommands::admin).then(Commands.argument("porcentaje",IntegerArgumentType.integer(1,100)).requires(StreamerCommands::admin).executes(c->config(c.getSource(),"chance",""+IntegerArgumentType.getInteger(c,"porcentaje")))))
   .then(Commands.literal("aviso").requires(StreamerCommands::admin).then(Commands.argument("valor",BoolArgumentType.bool()).requires(StreamerCommands::admin).executes(c->config(c.getSource(),"announce",""+BoolArgumentType.getBool(c,"valor")))))
   .then(Commands.literal("vision").requires(StreamerCommands::admin).then(Commands.argument("valor",BoolArgumentType.bool()).requires(StreamerCommands::admin).executes(c->config(c.getSource(),"night",""+BoolArgumentType.getBool(c,"valor")))))
   .then(Commands.literal("deshacer").requires(StreamerCommands::admin).executes(c->send(c.getSource(),StreamerAdmin.execute(NickRuntime.actor(c.getSource()),op4(c.getSource()),"undo",new JsonObject()))));
 }
}
