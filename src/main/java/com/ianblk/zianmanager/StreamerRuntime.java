package com.ianblk.zianmanager;
import com.ianblk.zianmanager.nick.NickException;
import com.ianblk.zianmanager.permission.ManagerPermissions;
import com.ianblk.zianmanager.streamer.*;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Modo streamer en el servidor: sondeo de Twitch cada 60 s en un hilo aparte (los resultados se aplican en el hilo del servidor con server.execute), aviso de directo,
 * visión nocturna de cada streamer mientras su canal está en directo y entrega de premios (en el momento o al conectarse). Nada por tick. Los secretos nunca pasan por aquí.
 */
public final class StreamerRuntime{
 public static final String PERMISSION="admin.streamer",CREATOR="streamer.creador",PLAYER="streamer";
 static final String PLATFORM="twitch";
 private static final long WARN_MS=30*60_000L;
 private static volatile StreamerModel model;private static volatile MinecraftServer server;private static volatile StreamPlatform platform;private static volatile ScheduledExecutorService poller;
 private static final AtomicInteger generation=new AtomicInteger();
 private static final Map<String,Long> warned=new ConcurrentHashMap<>();private static volatile boolean redemptionWarned;private static volatile String lastError="";
 private StreamerRuntime(){}
 public static void register(){
  NeoForge.EVENT_BUS.addListener((ServerStartedEvent e)->start(e.getServer()));
  NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e)->stop());
  NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e)->{if(e.getEntity() instanceof ServerPlayer player)loggedIn(player);});
  NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e)->StreamerAdmin.clearPending(e.getEntity().getUUID()));
 }
 /** Permiso de administración del modo streamer (zianmanager.admin.streamer). */
 static boolean admin(net.minecraft.commands.CommandSourceStack source){return ManagerPermissions.allows(source,PERMISSION,true);}
 static boolean creator(net.minecraft.commands.CommandSourceStack source){return ManagerPermissions.allows(source,CREATOR,true);}
 static boolean smoke(){return "true".equals(System.getenv("ZIANMANAGER_STREAMER_SMOKE"));}
 public static StreamerModel model(){return model;}
 public static StreamPlatform platform(){return platform;}
 /** Qué objetos existen y qué comandos permite la lista blanca compartida con las misiones. */
 public static StreamerModel.Env env(){return new StreamerModel.Env(QuestRuntime::itemExists,c->{var s=QuestRuntime.service();return s!=null&&s.commands().allowed(c);});}
 private static void start(MinecraftServer value){
  try{
   var config=FMLPaths.CONFIGDIR.get().resolve("zianmanager");var world=value.getWorldPath(LevelResource.ROOT);
   var created=new StreamerModel(config.resolve(StreamerConfig.NAME),world.resolve("data/zianmanager/streamer"),config.resolve("config-backups"),config.resolve("config-changes.jsonl"),System::currentTimeMillis);
   model=created;server=value;
   var quests=QuestRuntime.service();if(quests!=null)quests.extraUsers(created::usesCommand);
   ZianManager.LOGGER.info("Zian Manager streamer ready: enabled={} channel={} drops={} links={} players with queued drops={}",created.config().enabled(),created.config().channel(),created.config().drops().size(),created.links().state().links().size(),created.pending().players().size());
   if(!smoke())reconfigure();
  }catch(RuntimeException error){model=null;ZianManager.LOGGER.error("Zian Manager streamer unavailable; files preserved",error);}
 }
 private static void stop(){
  stopPlatform();model=null;server=null;warned.clear();StreamerAdmin.clearPending();
 }
 private static void stopPlatform(){
  generation.incrementAndGet();var p=platform;platform=null;if(p!=null)p.close();var s=poller;poller=null;if(s!=null)s.shutdownNow();
 }
 /** Arranca o para la conexión según la configuración actual (se llama al iniciar y tras cada cambio de configuración). Hilo del servidor. */
 static void reconfigure(){
  var m=model;if(m==null)return;stopPlatform();var cfg=m.config();lastError="";redemptionWarned=false;
  if(!cfg.enabled()){clearLive();return;}
  var created=new TwitchPlatform(FMLPaths.CONFIGDIR.get().resolve("zianmanager/secrets"),cfg.channel());
  platform=created;int gen=generation.get();
  created.listen(msg->run(gen,()->onChat(msg)),red->run(gen,()->onRedeem(red)));
  var scheduler=Executors.newSingleThreadScheduledExecutor(r->{var t=new Thread(r,"zian-streamer-poll");t.setDaemon(true);return t;});poller=scheduler;
  scheduler.scheduleWithFixedDelay(()->poll(gen,created),3,StreamerModel.POLL_MS/1000,TimeUnit.SECONDS);
 }
 private static void run(int gen,Runnable task){var s=server;if(s!=null&&gen==generation.get())s.execute(()->{if(gen==generation.get())task.run();});}
 /** Hilo aparte: pregunta a Twitch (todo el HTTP está aquí) y manda el resultado al hilo del servidor. */
 private static void poll(int gen,StreamPlatform p){
  try{
   var m=model;if(m==null||gen!=generation.get())return;
   var channels=m.channels(PLATFORM);p.setChannels(channels);
   var live=p.live(channels);var chatters=new HashMap<String,List<StreamPlatform.Chatter>>();var forbidden=new HashSet<String>();
   for(var c:channels){
    if(!live.contains(c.login()))continue;
    try{chatters.put(c.login(),p.chatters(c));}
    catch(StreamPlatform.Forbidden error){forbidden.add(c.login());}
    catch(java.io.IOException error){note(error.getMessage());}
   }
   lastError="";var sample=new StreamerModel.Sample(live,chatters);boolean redemptionsMissing=!p.redemptionsAvailable();String bot=p.account();
   run(gen,()->apply(sample,forbidden,redemptionsMissing,bot));
  }catch(java.io.IOException error){note(error.getMessage());}
  catch(RuntimeException error){note(error.getClass().getSimpleName());}
 }
 private static void note(String message){if(!Objects.equals(lastError,message)){lastError=message==null?"":message;ZianManager.LOGGER.warn("Zian Manager streamer poll failed: {}",lastError);}}
 private static void say(ServerPlayer player,Component text){player.sendSystemMessage(Messages.format(text));}
 private static void sayAdmins(Component text){var s=server;if(s!=null)for(var admin:List.copyOf(s.getPlayerList().getPlayers()))if(admin(admin.createCommandSourceStack()))say(admin,text);}
 /** Hilo del servidor: aplica un sondeo. */
 static void apply(StreamerModel.Sample sample,Set<String> forbidden,boolean redemptionsMissing,String bot){
  var m=model;var s=server;if(m==null||s==null)return;
  var out=m.onPoll(sample,PLATFORM,System.currentTimeMillis());var cfg=m.config();
  if(cfg.announce())for(var channel:out.wentLive())s.getPlayerList().broadcastSystemMessage(liveAnnounce(channel,cfg),false);
  for(var channel:out.wentLive())ZianManager.LOGGER.info("[ZIAN-AUDIT] module=streamer op=live channel={} result=DONE",channel);
  nightVision(m);
  /* todos los conectados con cola (no solo los recién premiados): así el resto de una cola de más de 20 sale en el siguiente sondeo, sin trabajo por tick */
  for(var id:m.pending().players()){var player=s.getPlayerList().getPlayer(id);if(player!=null&&m.pending().blocked(id)==null)deliver(player);}
  long now=System.currentTimeMillis();
  var pendingBlock=m.pending().blockedAll();
  if(pendingBlock!=null){var last=warned.get("pending");if(last==null||now-last>=WARN_MS){warned.put("pending",now);sayAdmins(Component.translatableWithFallback(pendingBlock.key(),pendingBlock.fallback(),pendingBlock.args().toArray()).withStyle(ChatFormatting.RED));}}
  for(var id:out.full()){
   var player=s.getPlayerList().getPlayer(id);var name=player!=null?player.getGameProfile().getName():id.toString();
   ZianManager.LOGGER.warn("[ZIAN-AUDIT] module=streamer op=queue player={} result=FULL reason=queue-full; no more drops until it drains",id);
   sayAdmins(Component.translatableWithFallback("zianmanager.streamer.queue_full_admin","La cola de premios de %s está llena (200): no gana más hasta que la vacíe. Se avisa una sola vez.",name).withStyle(ChatFormatting.YELLOW));
   if(player!=null)say(player,Component.translatableWithFallback("zianmanager.streamer.queue_full","Tu cola de premios del directo está llena (200). Conéctate y recíbelos: mientras tanto no ganas más.").withStyle(ChatFormatting.YELLOW));
  }
  for(var channel:forbidden){
   var last=warned.get(channel);if(last!=null&&now-last<WARN_MS)continue;warned.put(channel,now);
   String main=bot.isEmpty()?"ZianBot":bot;ZianManager.LOGGER.warn("[ZIAN-AUDIT] module=streamer op=chatters channel={} result=REFUSED reason=not-moderator",channel);
   sayAdmins(Component.translatableWithFallback("zianmanager.streamer.warn.not_moderator_admin","El canal %s no deja leer sus espectadores: su dueño debe hacer moderador a %s en Twitch. Se salta ese canal.",channel,main).withStyle(ChatFormatting.YELLOW));
   var owner=m.owner(PLATFORM,channel);var player=owner==null?null:s.getPlayerList().getPlayer(owner);
   if(player!=null&&!admin(player.createCommandSourceStack()))say(player,Component.translatableWithFallback("zianmanager.streamer.warn.not_moderator","No puedo leer los espectadores de tu canal. Haz moderador a %s en tu canal de Twitch (escribe /mod %s en tu chat). Hasta entonces se salta tu canal.",main,main).withStyle(ChatFormatting.YELLOW));
  }
  if(redemptionsMissing&&!cfg.redemptions().isEmpty()&&!redemptionWarned){
   redemptionWarned=true;ZianManager.LOGGER.warn("[ZIAN-AUDIT] module=streamer op=redemptions result=UNAVAILABLE reason=missing-scope");
   sayAdmins(Component.translatableWithFallback("zianmanager.streamer.warn.redemptions","Los puntos del canal están apagados: falta config/zianmanager/secrets/twitch-broadcaster.json o su token no tiene el permiso channel:read:redemptions (canal %s). El resto del modo streamer sigue funcionando.",cfg.channel()).withStyle(ChatFormatting.YELLOW));
  }
 }
 /** Aviso de directo: título, botón que abre el directo y, si hay premios, cada cuánto se ganan y un botón para vincularse. */
 static Component liveAnnounce(String channel,StreamerConfig cfg){
  String url="https://twitch.tv/"+channel,pad="   ";var bar=Component.literal("▬".repeat(58)).withStyle(ChatFormatting.DARK_PURPLE);
  var out=Component.empty().append(bar).append("\n"+pad)
   .append(Component.translatableWithFallback("zianmanager.streamer.live.title","● EN DIRECTO").withStyle(ChatFormatting.RED,ChatFormatting.BOLD)).append("\n"+pad)
   .append(Component.translatableWithFallback("zianmanager.streamer.live.line","%s está en directo en Twitch",Component.literal(channel).withStyle(ChatFormatting.WHITE,ChatFormatting.BOLD)).withStyle(ChatFormatting.LIGHT_PURPLE)).append("\n \n"+pad)
   .append(Component.translatableWithFallback("zianmanager.streamer.live.watch","[ ▶ Ver el directo ]").withStyle(st->st.withColor(ChatFormatting.AQUA).withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL,url)).withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,Component.translatableWithFallback("zianmanager.streamer.live.watch_hover","Abrir %s",url)))));
  if(!cfg.drops().isEmpty()||!cfg.fixed().isEmpty())out.append("     ")
   .append(Component.translatableWithFallback("zianmanager.streamer.live.link","[ Vincular cuenta ]").withStyle(st->st.withColor(ChatFormatting.GREEN).withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND,"/zianmanager streamer vincular")).withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,Component.translatableWithFallback("zianmanager.streamer.live.link_hover","Pulsa para escribir /zianmanager streamer vincular y después pon el código en el chat de Twitch")))))
   .append("\n"+pad).append(Component.translatableWithFallback("zianmanager.streamer.live.drops","Mira el directo y gana premios cada %s min.",""+cfg.intervalMinutes()).withStyle(ChatFormatting.GOLD));
  return out.append("\n").append(bar);
 }
 /** Visión nocturna infinita (sin partículas) para los streamers con el canal en directo; se quita solo la que puso este módulo. */
 private static boolean ours(MobEffectInstance e){return e!=null&&e.isInfiniteDuration()&&e.getAmplifier()==0&&e.isAmbient()&&!e.isVisible();}
 static void nightVision(StreamerModel m){
  var s=server;if(s==null)return;var live=m.config().nightVision()?m.liveStreamers(PLATFORM):Set.<UUID>of();
  for(var player:List.copyOf(s.getPlayerList().getPlayers())){
   boolean want=live.contains(player.getUUID());var current=player.getEffect(MobEffects.NIGHT_VISION);
   if(want&&current==null)player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION,MobEffectInstance.INFINITE_DURATION,0,true,false,true));
   else if(!want&&ours(current))player.removeEffect(MobEffects.NIGHT_VISION);
  }
 }
 private static void clearLive(){var m=model;if(m!=null){m.onPoll(new StreamerModel.Sample(Set.of(),Map.of()),PLATFORM,System.currentTimeMillis());nightVision(m);}}
 private static void loggedIn(ServerPlayer player){
  var m=model;if(m==null)return;
  nightVision(m);deliver(player);
 }
 /** Mensaje del chat de un canal vigilado (ya en el hilo del servidor). */
 private static void onChat(StreamPlatform.ChatMessage message){
  var m=model;var s=server;if(m==null||s==null)return;
  try{
   m.onChat(PLATFORM,message).ifPresent(linked->{
    var player=s.getPlayerList().getPlayer(linked.player());
    ZianManager.LOGGER.info("[ZIAN-AUDIT] module=streamer op=link player={} account={} channel={} replaced={} result=DONE",linked.player(),linked.login(),message.channel(),linked.replacedPlayer());
    if(player!=null)say(player,Component.translatableWithFallback("zianmanager.streamer.linked","Cuenta de Twitch vinculada: %s.",linked.login()).withStyle(ChatFormatting.GREEN));
    var old=linked.replacedPlayer()==null?null:s.getPlayerList().getPlayer(linked.replacedPlayer());
    if(old!=null)say(old,Component.translatableWithFallback("zianmanager.streamer.link_replaced","Tu cuenta de Twitch se ha vinculado a otro jugador y tu vínculo se ha quitado.").withStyle(ChatFormatting.YELLOW));
   });
  }catch(NickException error){ZianManager.LOGGER.error("[ZIAN-AUDIT] module=streamer op=link result=FAILED reason={}",error.getMessage());}
 }
 private static void onRedeem(StreamPlatform.Redemption r){
  var m=model;var s=server;if(m==null||s==null)return;
  try{
   var done=m.redeem(PLATFORM,r);if(done==null)return;
   if(done.player()==null){ZianManager.LOGGER.info("[ZIAN-AUDIT] module=streamer op=redeem account={} title={} result=IGNORED reason=not-linked",r.login(),r.title());return;}
   ZianManager.LOGGER.info("[ZIAN-AUDIT] module=streamer op=redeem player={} account={} title={} result=QUEUED",done.player(),r.login(),r.title());
   var player=s.getPlayerList().getPlayer(done.player());if(player!=null)deliver(player);
  }catch(NickException error){ZianManager.LOGGER.error("[ZIAN-AUDIT] module=streamer op=redeem account={} result=FAILED reason={}",r.login(),error.getMessage());}
 }
 /** Sorteo de un admin (ya comprobado el permiso): lo anuncia en el chat y entrega al ganador si está conectado. */
 static Component draw(String channel)throws NickException{
  var m=model;var s=server;if(m==null||s==null)throw new NickException(com.ianblk.zianmanager.nick.NickProblem.of("zianmanager.streamer.err.not_ready","El modo streamer no está disponible; revisa el registro del servidor."));
  var won=m.draw(channel);var name=won.player().toString();var player=s.getPlayerList().getPlayer(won.player());if(player!=null)name=player.getGameProfile().getName();else{var known=NickRuntime.knownName(won.player());if(known!=null)name=known;}
  ZianManager.LOGGER.info("[ZIAN-AUDIT] module=streamer op=draw player={} drop={} result=QUEUED",won.player(),won.entry().drop());
  var text=Component.translatableWithFallback("zianmanager.streamer.draw_announce","¡Sorteo del directo! %s se lleva un premio.",name).withStyle(ChatFormatting.GOLD);
  s.getPlayerList().broadcastSystemMessage(Messages.format(text),false);
  if(player!=null)deliver(player);
  return text;
 }
 /** Entrega la cola del jugador (máximo 20 por vez). Primero se guarda la cola sin el premio y después se da: si el servidor cae entre medias el premio se pierde y queda en [ZIAN-AUDIT], nunca se duplica. */
 static void deliver(ServerPlayer player){
  var m=model;if(m==null)return;
  for(int i=0;i<20;i++){
   PendingDrops.Entry e;
   try{e=m.pending().pop(player.getUUID());}catch(NickException error){ZianManager.LOGGER.error("[ZIAN-AUDIT] module=streamer op=deliver player={} result=BLOCKED reason={}",player.getUUID(),error.getMessage());return;}
   if(e==null)return;
   give(player,e);
  }
  int left=m.pending().size(player.getUUID());
  if(left>0)say(player,Component.translatableWithFallback(left==1?"zianmanager.streamer.queue_left_one":"zianmanager.streamer.queue_left",left==1?"Te queda 1 premio del directo en cola; se entrega en el próximo minuto.":"Te quedan %s premios del directo en cola; se entregan en el próximo minuto.",left).withStyle(ChatFormatting.YELLOW));
 }
 private static void give(ServerPlayer player,PendingDrops.Entry e){
  var s=server;if(s==null)return;
  try{
   if(e.isCommand()){
    var quests=QuestRuntime.service();
    if(quests==null||!quests.commands().allowed(e.command())){failed(player,e,"not-whitelisted");return;}
    String command=e.command().replace("{player}",player.getGameProfile().getName());
    int result=s.getCommands().getDispatcher().execute(command,s.createCommandSourceStack().withLevel(player.serverLevel()).withPosition(player.position()).withPermission(4));
    if(result>0){say(player,Component.translatableWithFallback("zianmanager.streamer.drop_command","¡Has recibido un premio del directo!").withStyle(ChatFormatting.GREEN));ZianManager.LOGGER.info("[ZIAN-AUDIT] module=streamer op=drop player={} drop={} command={} result=DONE",player.getUUID(),e.drop(),e.command());}
    else failed(player,e,"no-effect");
   }else{
    var id=ResourceLocation.tryParse(e.item());
    if(!QuestRuntime.itemExists(e.item())||id==null){failed(player,e,"item-missing");return;}
    var item=BuiltInRegistries.ITEM.get(id);QuestRuntime.give(player,item,e.count());
    say(player,Component.translatableWithFallback("zianmanager.streamer.drop_item","Premio del directo: %s × %s.",e.count(),new ItemStack(item).getHoverName()).withStyle(ChatFormatting.GREEN));
    ZianManager.LOGGER.info("[ZIAN-AUDIT] module=streamer op=drop player={} drop={} item={} count={} result=DONE",player.getUUID(),e.drop(),e.item(),e.count());
   }
  }catch(Exception error){failed(player,e,"exception "+error.getClass().getSimpleName());}
 }
 private static void failed(ServerPlayer player,PendingDrops.Entry e,String reason){
  ZianManager.LOGGER.error("[ZIAN-AUDIT] module=streamer op=drop player={} drop={} item={} command={} result=FAILED reason={}; not retried",player.getUUID(),e.drop(),e.item(),e.command(),reason);
  say(player,Component.translatableWithFallback("zianmanager.streamer.drop_failed","Un premio del directo no se pudo entregar. Avisa a un administrador; queda registrado.").withStyle(ChatFormatting.RED));
  sayAdmins(Component.translatableWithFallback("zianmanager.streamer.drop_failed_admin","Premio pendiente: «%s» falló para %s (%s). No se reintenta; revísalo (queda en el registro).",e.isCommand()?e.command():e.item(),player.getGameProfile().getName(),reason).withStyle(ChatFormatting.RED));
 }
 /** Para la GUI y los comandos: estado de la conexión. */
 public static StreamPlatform.Status connection(){var m=model;if(m==null)return new StreamPlatform.Status(StreamPlatform.State.OFF,"");var p=platform;return p==null?new StreamPlatform.Status(StreamPlatform.State.OFF,""):p.status();}
}
