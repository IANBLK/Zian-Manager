package com.ianblk.zianmanager;
import com.ianblk.zianmanager.permission.ManagerPermissions;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import com.ianblk.zianmanager.nick.NickProblem;

/** /zianmanager apodo poner|quitar|ver|deshacer: solo administradores (zianmanager.admin.nick). */
final class NickCommands{
 private NickCommands(){}
 static boolean allowed(CommandSourceStack source){return ManagerPermissions.allows(source,NickRuntime.PERMISSION,true);}
 private static int run(CommandSourceStack source,String op,String player,String arg){
  var outcome=NickRuntime.execute(NickRuntime.actor(source),op,player,arg);
  if(outcome.ok()||outcome.kind()=='w')source.sendSuccess(()->NickRuntime.text(outcome),true);else source.sendFailure(NickRuntime.text(outcome));
  return outcome.kind()=='e'?0:1;
 }
 private static int view(CommandSourceStack source,String name){
  var s=NickRuntime.service();var target=NickRuntime.resolve(name);
  if(s==null||target==null){source.sendFailure(NickRuntime.text(s==null?NickProblem.of("zianmanager.nick.err.not_ready","Los apodos no están disponibles; revisa el registro del servidor."):NickProblem.of("zianmanager.nick.err.unknown_player","No conozco a ningún jugador llamado %s; debe estar conectado o haber entrado antes.",name),ChatFormatting.RED));return 0;}
  var entry=s.store().entry(target.uuid());
  source.sendSuccess(()->entry==null?NickRuntime.text(NickProblem.of("zianmanager.nick.cmd.view_none","%s no tiene apodo.",target.name()),ChatFormatting.YELLOW):NickRuntime.text(NickProblem.of("zianmanager.nick.cmd.view","%s tiene el apodo %s (puesto el %s).",target.name(),entry.nick(),java.time.Instant.ofEpochMilli(entry.setAt()).toString()),ChatFormatting.GREEN),false);
  return 1;
 }
 private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack,String> player(){return Commands.argument("jugador",StringArgumentType.word()).suggests((c,b)->SharedSuggestionProvider.suggest(NickRuntime.onlineNames(),b));}
 static LiteralArgumentBuilder<CommandSourceStack> node(){
  return Commands.literal("apodo").requires(NickCommands::allowed)
   .then(Commands.literal("poner").requires(NickCommands::allowed).then(player().then(Commands.argument("apodo",StringArgumentType.greedyString()).executes(c->run(c.getSource(),"set",StringArgumentType.getString(c,"jugador"),StringArgumentType.getString(c,"apodo"))))))
   .then(Commands.literal("quitar").requires(NickCommands::allowed).then(player().executes(c->run(c.getSource(),"remove",StringArgumentType.getString(c,"jugador"),""))))
   .then(Commands.literal("ver").requires(NickCommands::allowed).then(player().executes(c->view(c.getSource(),StringArgumentType.getString(c,"jugador")))))
   .then(Commands.literal("deshacer").requires(NickCommands::allowed).executes(c->run(c.getSource(),"undo","","")));
 }
}
