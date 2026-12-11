package com.ianblk.zianmanager;
import com.ianblk.zianmanager.nick.*;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Apodos: carga al iniciar, nombre visible (tab, chat y cabeza) y operaciones comunes de comandos y GUI. Solo lecturas de mapas en memoria en los eventos. */
public final class NickRuntime{
 public static final String PERMISSION="admin.nick";
 private static final long CONFIRM_MS=30_000;
 private static volatile NickService service;private static volatile NickNames names;private static volatile MinecraftServer server;
 private static final Map<UUID,Long> armed=new ConcurrentHashMap<>();
 private static boolean bukkitWarned;
 /** kind: 'o' hecho, 'e' rechazado, 'w' pide confirmar. */
 public record Outcome(char kind,NickProblem message){public boolean ok(){return kind=='o';}}
 public record Target(UUID uuid,String name){}
 private NickRuntime(){}
 public static void register(){
  NickLog.warn=m->ZianManager.LOGGER.warn(m);NickLog.error=m->ZianManager.LOGGER.error(m);
  NeoForge.EVENT_BUS.addListener((ServerStartedEvent e)->start(e.getServer()));
  NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e)->{service=null;names=null;server=null;armed.clear();NickAdmin.clearPending();});
  NeoForge.EVENT_BUS.addListener((PlayerEvent.NameFormat e)->{var nick=e.getEntity().level().isClientSide()?com.ianblk.zianmanager.client.NickClient.nick(e.getEntity().getUUID()):nick(e.getEntity().getUUID());if(nick!=null)e.setDisplayname(net.minecraft.world.scores.PlayerTeam.formatNameForTeam(e.getEntity().getTeam(),Component.literal(nick)));});
  NeoForge.EVENT_BUS.addListener((PlayerEvent.TabListNameFormat e)->{var nick=nick(e.getEntity().getUUID());if(nick!=null)e.setDisplayName(net.minecraft.world.scores.PlayerTeam.formatNameForTeam(e.getEntity().getTeam(),Component.literal(nick)));});
  NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e)->{if(e.getEntity() instanceof ServerPlayer p)loggedIn(p);});
  NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e)->NickAdmin.clearPending(e.getEntity().getUUID()));
 }
 private static void loggedIn(ServerPlayer p){
  var known=names;var s=service;if(known==null||s==null)return;
  var real=p.getGameProfile().getName();known.seen(p.getUUID(),real);
  var owner=s.store().owner(real.toLowerCase(Locale.ROOT));
  if(owner!=null&&!owner.equals(p.getUUID())){
   ZianManager.LOGGER.warn("[ZIAN-AUDIT] module=apodos op=real-name-collision real={} uuid={} nickOwner={}",real,p.getUUID(),owner);
   for(var admin:p.getServer().getPlayerList().getPlayers())if(NickCommands.allowed(admin.createCommandSourceStack()))admin.sendSystemMessage(Component.translatableWithFallback("zianmanager.nick.warn.real_collision","Aviso: %s acaba de entrar y su nombre real coincide con el apodo de otro jugador (%s).",real,owner.toString()).withStyle(ChatFormatting.YELLOW));
  }
  ManagerNetwork.sendNicks(p,s.store().nicks());
  var nick=s.store().nick(p.getUUID());
  if(nick!=null){ZianManager.LOGGER.info("nick real={} uuid={} -> apodo={}",real,p.getUUID(),nick);refresh(p);}
 }
 private static void start(MinecraftServer value){
  try{
   var config=FMLPaths.CONFIGDIR.get().resolve("zianmanager");
   names=new NickNames(value.getWorldPath(LevelResource.ROOT).resolve("data/zianmanager/known-names.json"),FMLPaths.GAMEDIR.get().resolve("usercache.json"));
   service=new NickService(value.getWorldPath(LevelResource.ROOT).resolve("data/zianmanager/nicks.json"),config.resolve("nick-filter.json"),config.resolve("config-backups"),config.resolve("config-changes.jsonl"),name->{var online=value.getPlayerList().getPlayerByName(name);return online!=null?online.getUUID():names.uuid(name);},System::currentTimeMillis);
   server=value;ZianManager.LOGGER.info("Zian Manager nicknames ready: {} nicknames, {} known names; Bukkit nickname bridge: {}",service.store().size(),names.size(),bukkitPresent()?"active":"not available");
  }catch(RuntimeException error){service=null;ZianManager.LOGGER.error("Zian Manager nicknames unavailable; files preserved",error);}
 }
 public static NickService service(){return service;}
 /** Lectura O(1) del mapa en memoria; null si no hay apodo. */
 public static String nick(UUID player){var s=service;return s==null?null:s.store().nick(player);}
 /** Jugador conectado o visto antes (índice propio; nunca consulta a Mojang). */
 public static Target resolve(String name){
  var s=server;if(s==null||name==null||name.isBlank())return null;
  var online=s.getPlayerList().getPlayerByName(name);if(online!=null)return new Target(online.getUUID(),online.getGameProfile().getName());
  var known=names;if(known==null)return null;
  var id=known.uuid(name);return id==null?null:new Target(id,known.name(id));
 }
 public static String knownName(UUID id){var n=names;return n==null?null:n.name(id);}
 public static List<String> onlineNames(){var s=server;return s==null?List.of():s.getPlayerList().getPlayers().stream().map(p->p.getGameProfile().getName()).sorted(String.CASE_INSENSITIVE_ORDER).limit(200).toList();}
 /** Refresca tab, chat y cabeza de los jugadores conectados afectados, y el puente opcional de Bukkit. */
 public static void apply(Collection<UUID> players){
  var s=server;if(s==null)return;
  var all=service==null?null:service.store().nicks();if(all!=null)for(var q:s.getPlayerList().getPlayers())ManagerNetwork.sendNicks(q,all);
  for(var id:players){var p=s.getPlayerList().getPlayer(id);if(p!=null)refresh(p);}
 }
 private static void refresh(ServerPlayer p){p.refreshDisplayName();p.refreshTabListName();bukkit(p,nick(p.getUUID()));}
 private static boolean bukkitPresent(){try{Class.forName("org.bukkit.Bukkit");return true;}catch(ClassNotFoundException|LinkageError absent){return false;}}
 /** Solo en Youer (si existe org.bukkit.Bukkit): ajusta el nombre en Bukkit; un fallo da un único aviso y nunca rompe. */
 private static void bukkit(ServerPlayer player,String nick){
  Class<?> bukkit;try{bukkit=Class.forName("org.bukkit.Bukkit");}catch(ClassNotFoundException|LinkageError absent){return;}
  try{
   var target=bukkit.getMethod("getPlayer",UUID.class).invoke(null,player.getUUID());if(target==null)return;
   var type=Class.forName("org.bukkit.entity.Player");type.getMethod("setDisplayName",String.class).invoke(target,nick);type.getMethod("setPlayerListName",String.class).invoke(target,nick);
  }catch(ReflectiveOperationException|RuntimeException|LinkageError error){synchronized(NickRuntime.class){if(!bukkitWarned){bukkitWarned=true;ZianManager.LOGGER.warn("Nickname bridge to Bukkit failed; vanilla/NeoForge display still works: {}",error.toString());}}}
 }
 private static Outcome fail(NickProblem p){return new Outcome('e',p);}
 private static Outcome done(String key,String fallback,Object... args){return new Outcome('o',NickProblem.of(key,fallback,args));}
 private static void audit(NickService.Actor actor,Target target,String op,String result,String reason){
  ZianManager.LOGGER.info("[ZIAN-AUDIT] module=apodos admin={}({}) target={}({}) op={} result={} reason={}",actor.name(),actor.uuid(),target==null?"-":target.name(),target==null?"-":target.uuid(),op,result,reason);
 }
 public static NickService.Actor actor(net.minecraft.commands.CommandSourceStack source){var p=source.getPlayer();return p==null?new NickService.Actor(new UUID(0,0),"Console"):new NickService.Actor(p.getUUID(),p.getGameProfile().getName());}
 /** Operación comun de comandos y GUI: set, remove, undo, word_add, word_remove. El permiso ya debe estar comprobado. */
 public static Outcome execute(NickService.Actor actor,String op,String targetName,String arg){
  var s=service;if(s==null)return fail(NickProblem.of("zianmanager.nick.err.not_ready","Los apodos no están disponibles; revisa el registro del servidor."));
  Target target=null;
  try{
   switch(op){
    case "set","remove"->{target=resolve(targetName);if(target==null)throw new NickException(NickProblem.of("zianmanager.nick.err.unknown_player","No conozco a ningún jugador llamado %s; debe estar conectado o haber entrado antes.",String.valueOf(targetName)));}
    default->{}
   }
   switch(op){
    case "set"->{apply(s.set(actor,target.uuid(),target.name(),arg));audit(actor,target,op,"DONE",arg);return done("zianmanager.nick.cmd.set","Apodo de %s: %s.",target.name(),arg);}
    case "remove"->{apply(s.remove(actor,target.uuid(),target.name()));audit(actor,target,op,"DONE","-");return done("zianmanager.nick.cmd.removed","Apodo de %s quitado.",target.name());}
    case "undo"->{
     long now=System.currentTimeMillis();var before=armed.get(actor.uuid());
     if(before==null||now-before>CONFIRM_MS){armed.put(actor.uuid(),now);return new Outcome('w',NickProblem.of("zianmanager.nick.cmd.undo_confirm","Esto deshace el último cambio de apodos o del filtro. Repite la orden en 30 segundos para confirmar."));}
     armed.remove(actor.uuid());var changed=s.undo(actor);apply(changed);audit(actor,null,op,"DONE","-");return done("zianmanager.nick.cmd.undone","Último cambio deshecho; jugadores afectados: %s.",changed.size());
    }
    case "word_add"->{s.addWord(actor,arg);audit(actor,null,op,"DONE",arg);return done("zianmanager.nick.cmd.word_added","Palabra añadida al filtro.");}
    case "word_remove"->{s.removeWord(actor,arg);audit(actor,null,op,"DONE",arg);return done("zianmanager.nick.cmd.word_removed","Palabra quitada del filtro.");}
    default->throw new IllegalArgumentException(op);
   }
  }catch(NickException error){audit(actor,target,op,"REJECTED",error.getMessage());return fail(error.problem());}
 }
 /** Mensaje traducible; el texto español de reserva es el mismo de es_es.json. */
 public static Component text(NickProblem p,ChatFormatting color){return Component.translatableWithFallback(p.key(),p.fallback(),p.args().toArray()).withStyle(color);}
 public static Component text(Outcome o){return text(o.message(),o.kind()=='o'?ChatFormatting.GREEN:o.kind()=='w'?ChatFormatting.YELLOW:ChatFormatting.RED);}
}
