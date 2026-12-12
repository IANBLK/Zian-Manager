package com.ianblk.zianmanager;
import com.ianblk.zianmanager.nick.NickProblem;
import com.ianblk.zianmanager.permission.ManagerPermissions;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import java.util.List;

/** /zianmanager mision lista|deshacer|reiniciar|comandos (zianmanager.admin.quests; la lista blanca además exige OP 4) y /zianmanager misiones (jugador). */
final class QuestCommands{
 private QuestCommands(){}
 private static boolean admin(CommandSourceStack source){return QuestAdmin.allowed(source);}
 private static boolean op4(CommandSourceStack source){return ManagerPermissions.allowsQuestCommands(source);}
 private static int send(CommandSourceStack source,NickRuntime.Outcome outcome){
  if(outcome.ok()||outcome.kind()=='w')source.sendSuccess(()->NickRuntime.text(outcome),true);else source.sendFailure(NickRuntime.text(outcome));
  return outcome.kind()=='e'?0:1;
 }
 private static int run(CommandSourceStack source,String op,String arg,boolean arm){return send(source,QuestAdmin.execute(NickRuntime.actor(source),op4(source),op,arg,arm));}
 private static int list(CommandSourceStack source){
  var s=QuestRuntime.service();
  if(s==null){source.sendFailure(NickRuntime.text(NickProblem.of("zianmanager.quest.err.not_ready","Las misiones no están disponibles; revisa el registro del servidor."),ChatFormatting.RED));return 0;}
  source.sendSuccess(()->Component.translatableWithFallback("zianmanager.quest.cmd.list_head","Misiones: %s · comandos permitidos: %s",s.store().all().size(),s.commands().commands().size()).withStyle(ChatFormatting.GOLD),false);
  s.store().all().values().stream().sorted(java.util.Comparator.comparing(q->q.id())).limit(50).forEach(q->source.sendSuccess(()->Component.literal(" "+q.id()+" · "+q.name()+" · "+q.steps().size()+(q.repeatable()?" ↻":"")),false));
  return 1;
 }
 private static int commands(CommandSourceStack source){
  var s=QuestRuntime.service();if(s==null)return 0;
  s.commands().commands().stream().limit(100).forEach(c->source.sendSuccess(()->Component.literal(" "+c),false));return 1;
 }
 /** El jugador ve sus misiones en marcha y cuántas ha completado. */
 private static int mine(CommandSourceStack source){
  var player=source.getPlayer();var p=QuestRuntime.play();var s=QuestRuntime.service();
  if(player==null||p==null||s==null)return 0;
  var mine=p.progress().get(player.getUUID());
  if(mine.active().isEmpty()){source.sendSuccess(()->Messages.format(Component.translatableWithFallback("zianmanager.quest.cmd.mine_none","No tienes misiones en marcha. Habla con los personajes para encontrarlas.")),false);return 1;}
  mine.active().keySet().stream().sorted().forEach(id->{
   var q=s.store().get(id);if(q==null)return;var active=mine.active().get(id);
   if(active.step()>=q.steps().size())return;
   var npc=ManagerRuntime.get().store().data().npcs().get(java.util.UUID.fromString(q.steps().get(active.step()).npc()));
   source.sendSuccess(()->Messages.format(Component.translatableWithFallback("zianmanager.quest.cmd.mine_line","%s · paso %s de %s · habla con %s",q.name(),active.step()+1,q.steps().size(),npc==null?"?":npc.name())),false);
  });
  return 1;
 }
 static LiteralArgumentBuilder<CommandSourceStack> node(){
  return Commands.literal("mision").requires(QuestCommands::admin)
   .then(Commands.literal("lista").requires(QuestCommands::admin).executes(c->list(c.getSource())))
   .then(Commands.literal("borrar").requires(QuestCommands::admin).then(Commands.argument("id",StringArgumentType.word()).suggests((c,b)->SharedSuggestionProvider.suggest(QuestRuntime.service()==null?List.<String>of():List.copyOf(QuestRuntime.service().store().all().keySet()),b)).executes(c->run(c.getSource(),"delete",StringArgumentType.getString(c,"id"),true))))
   .then(Commands.literal("deshacer").requires(QuestCommands::admin).executes(c->run(c.getSource(),"undo","",true)))
   .then(Commands.literal("reiniciar").requires(QuestCommands::admin).then(Commands.argument("jugador",EntityArgument.player()).executes(c->{var t=EntityArgument.getPlayer(c,"jugador");return send(c.getSource(),QuestAdmin.reset(NickRuntime.actor(c.getSource()),t.getUUID(),t.getGameProfile().getName(),null));})
     .then(Commands.argument("id",StringArgumentType.word()).executes(c->{var t=EntityArgument.getPlayer(c,"jugador");return send(c.getSource(),QuestAdmin.reset(NickRuntime.actor(c.getSource()),t.getUUID(),t.getGameProfile().getName(),StringArgumentType.getString(c,"id")));}))))
   .then(Commands.literal("comandos").requires(QuestCommands::admin).executes(c->commands(c.getSource()))
     .then(Commands.literal("anadir").requires(QuestCommands::op4).then(Commands.argument("comando",StringArgumentType.greedyString()).executes(c->run(c.getSource(),"cmd_add",StringArgumentType.getString(c,"comando"),true))))
     .then(Commands.literal("quitar").requires(QuestCommands::op4).then(Commands.argument("comando",StringArgumentType.greedyString()).suggests((c,b)->SharedSuggestionProvider.suggest(QuestRuntime.service()==null?java.util.Set.<String>of():QuestRuntime.service().commands().commands(),b)).executes(c->run(c.getSource(),"cmd_remove",StringArgumentType.getString(c,"comando"),true)))));
 }
 static LiteralArgumentBuilder<CommandSourceStack> mine(){return Commands.literal("misiones").requires(s->s.getPlayer()!=null).executes(c->mine(c.getSource()));}
}
