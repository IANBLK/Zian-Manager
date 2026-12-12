package com.ianblk.zianmanager;
import com.ianblk.zianmanager.nick.NickProblem;
import com.ianblk.zianmanager.skin.SkinStore;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import java.util.List;

/** /zianmanager skin lista|link|aprobar|rechazar|deshacer (nodo zianmanager.admin.skins, solo OP). */
final class SkinCommands{
 private SkinCommands(){}
 private static boolean admin(CommandSourceStack source){return SkinAdmin.allowed(source);}
 private static int send(CommandSourceStack source,NickRuntime.Outcome outcome){
  if(outcome.ok()||outcome.kind()=='w')source.sendSuccess(()->NickRuntime.text(outcome),true);else source.sendFailure(NickRuntime.text(outcome));
  return outcome.kind()=='e'?0:1;
 }
 private static int run(CommandSourceStack source,String op,String arg,boolean arm){return send(source,SkinAdmin.execute(NickRuntime.actor(source),op,SkinAdmin.fullId(arg),arm));}
 private static int list(CommandSourceStack source){
  var s=SkinRuntime.service();
  if(s==null){source.sendFailure(NickRuntime.text(NickProblem.of("zianmanager.skin.err.not_ready","Las skins no están disponibles; revisa el registro del servidor."),ChatFormatting.RED));return 0;}
  source.sendSuccess(()->Component.translatableWithFallback("zianmanager.skin.cmd.list_head","Skins propias: %s",s.store().all().size()).withStyle(ChatFormatting.GOLD),false);
  s.store().all().values().stream().sorted(java.util.Comparator.comparing(SkinStore.Entry::id)).limit(60).forEach(e->source.sendSuccess(()->Component.literal(" "+e.id()+" · "+e.name()+" · "+(e.state()==SkinStore.State.APPROVED?"✔":"…")+" · ").append(Component.translatable(e.slim()?"zianmanager.skin.cmd.model_slim":"zianmanager.skin.cmd.model_normal")),false));
  return 1;
 }
 /** El texto tras el id: la URL y, al final y opcional, slim o normal. */
 private static int link(CommandSourceStack source,String name,String rest){
  String url=rest.trim();boolean slim=false;
  if(url.endsWith(" slim")){slim=true;url=url.substring(0,url.length()-5).trim();}else if(url.endsWith(" normal"))url=url.substring(0,url.length()-7).trim();
  final boolean model=slim;
  SkinRuntime.link(NickRuntime.actor(source),name,url,model,result->send(source,result));
  source.sendSuccess(()->NickRuntime.text(NickProblem.of("zianmanager.skin.cmd.downloading","Descargando la skin %s… el resultado llegará al chat.",name),ChatFormatting.YELLOW),false);
  return 1;
 }
 private static java.util.Collection<String> ids(boolean pendingOnly){
  var s=SkinRuntime.service();if(s==null)return List.of();
  return s.store().all().values().stream().filter(e->!pendingOnly||e.state()==SkinStore.State.PENDING).map(SkinStore.Entry::id).toList();
 }
 static LiteralArgumentBuilder<CommandSourceStack> node(){
  return Commands.literal("skin").requires(SkinCommands::admin)
   .then(Commands.literal("lista").requires(SkinCommands::admin).executes(c->list(c.getSource())))
   .then(Commands.literal("link").requires(SkinCommands::admin).then(Commands.argument("id",StringArgumentType.word()).then(Commands.argument("url",StringArgumentType.greedyString()).executes(c->link(c.getSource(),StringArgumentType.getString(c,"id"),StringArgumentType.getString(c,"url"))))))
   .then(Commands.literal("aprobar").requires(SkinCommands::admin).then(Commands.argument("id",StringArgumentType.word()).suggests((c,b)->SharedSuggestionProvider.suggest(ids(true),b)).executes(c->run(c.getSource(),"approve",StringArgumentType.getString(c,"id"),false))))
   .then(Commands.literal("rechazar").requires(SkinCommands::admin).then(Commands.argument("id",StringArgumentType.word()).suggests((c,b)->SharedSuggestionProvider.suggest(ids(false),b)).executes(c->run(c.getSource(),"reject",StringArgumentType.getString(c,"id"),true))))
   .then(Commands.literal("deshacer").requires(SkinCommands::admin).executes(c->send(c.getSource(),SkinAdmin.execute(NickRuntime.actor(c.getSource()),"undo","",true))));
 }
}
