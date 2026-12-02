package com.ianblk.zianmanager;
import com.ianblk.zianmanager.core.*;
import com.ianblk.zianmanager.core.DailyDungeonTime.Settings;
import com.ianblk.zianmanager.permission.LuckPermsLookup;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import java.nio.file.*;
import java.time.*;
import java.util.*;
/** Bukkit bridge uses the player's actual world name and console spawn command on hybrid servers. */
public final class DungeonTimeRuntime {
 private final MinecraftServer server;private final Path settingsFile;private final DailyDungeonTime usage;private final TimeWarnings warnings;private boolean warningFailureLogged;private Settings settings;private final boolean managed;private java.util.function.Predicate<net.minecraft.server.level.ServerLevel> limitedDestination=this::limitedWorld;
 private record Session(String dimension,Instant at){}
 private final Set<UUID> ejecting=new HashSet<>();private final Map<UUID,LocalDate> notified=new HashMap<>();private boolean healthy=true;private final Map<UUID,Session> sessions=new HashMap<>();private final Map<UUID,Long> retry=new HashMap<>();
 public DungeonTimeRuntime(MinecraftServer server,Path base)throws java.io.IOException{this(server,base,"dungeon",Settings.defaults(),false);}
 public DungeonTimeRuntime(MinecraftServer server,Path base,String key,Settings defaults,boolean managed)throws java.io.IOException{this.server=server;this.managed=managed;settingsFile=base.resolve(key+"-time.json");try{settings=VersionedSettings.read(settingsFile,Settings.class,defaults);}catch(java.io.IOException error){ZianManager.LOGGER.error("Time settings {} unreadable; this profile is blocked (file preserved) until an admin saves valid limits",settingsFile,error);settings=WorldTimeDefaults.blocked(defaults);healthy=false;settingsInvalid=true;OpAlerts.time();}usage=new DailyDungeonTime(base.resolve(key+"-time-usage.json"));TimeWarnings loadedWarnings=null;try{loadedWarnings=new TimeWarnings(base.resolve(key+"-time-warnings.json"));}catch(Exception error){ZianManager.LOGGER.warn("Dungeon warning history unavailable; countdown enforcement remains active",error);}warnings=loadedWarnings;}
 private boolean settingsInvalid;
 /** Unreadable settings must not unlock the profile: its default worlds are limited and nobody enters (OPs excepted). */
 void limitedDestination(java.util.function.Predicate<net.minecraft.server.level.ServerLevel> predicate){limitedDestination=predicate;}
 public Settings settings(){return settings;}
 public void configure(Settings value)throws java.io.IOException{VersionedSettings.write(settingsFile,value);settings=value;if(settingsInvalid){settingsInvalid=false;healthy=true;}}
 private static boolean permission(ServerPlayer player,String node){return com.ianblk.zianmanager.permission.ManagerPermissions.explicitlyGranted(player,node);}
 public static String worldName(ServerPlayer player){try{var bukkit=Class.forName("org.bukkit.Bukkit");var bp=bukkit.getMethod("getPlayer",UUID.class).invoke(null,player.getUUID());if(bp==null)return "";var world=Class.forName("org.bukkit.entity.Entity").getMethod("getWorld").invoke(bp);return (String)Class.forName("org.bukkit.World").getMethod("getName").invoke(world);}catch(Exception | LinkageError ignored){return "";}}
 public boolean inside(ServerPlayer player){return settings.enabled() && (settings.worlds().contains(player.serverLevel().dimension().location().toString()) || settings.worlds().contains(worldName(player)));}
 public boolean unlimited(ServerPlayer player){return server.getPlayerList().isOp(player.getGameProfile()) || player.createCommandSourceStack().hasPermission(2) || permission(player,settings.bypassPermission());}
 public long limit(ServerPlayer player,Instant now){long value=settings.limit(now,false);if(permission(player,settings.vipPermission()))value=Math.max(value,settings.limit(now,true));for(var tier:settings.tiers())if(permission(player,tier.permission()))value=Math.max(value,tier.limit(settings.day(now)));return value;}
 public long remaining(ServerPlayer player){var now=Instant.now();return Math.max(0,limit(player,now)+usage.bonus(player.getUUID(),settings.day(now))-usage.used(player.getUUID(),settings.day(now)));}
 public void bonus(UUID player,int minutes)throws java.io.IOException{usage.grant(player,settings.day(Instant.now()),minutes*60L);retry.clear();notified.clear();for(var online:server.getPlayerList().getPlayers())if((!managed || inside(online)) && allowed(online))TimePenalty.clear(online);}
 /** Writes pending consumed time; used on disconnect and server stop. */
 public void flush(){try{usage.flush();}catch(java.io.IOException error){if(healthy)ZianManager.LOGGER.error("Daily dungeon usage cannot be saved",error);healthy=false;OpAlerts.time();}}
 public void logout(UUID player){sessions.remove(player);retry.remove(player);notified.remove(player);}
 public long removeTime(ServerPlayer player,int minutes)throws java.io.IOException{if(minutes<1 || minutes>1440)throw new IllegalArgumentException("Minutos: 1–1440");if(!settings.enabled())throw new IllegalArgumentException("Límites diarios desactivados");if(unlimited(player))throw new IllegalArgumentException("El jugador tiene tiempo ilimitado; no se descontó tiempo");long removed=usage.deduct(player.getUUID(),settings.day(Instant.now()),minutes*60L,remaining(player));if(removed>0){enforceEntry(player);sendTimer(player);}return removed;}
 public boolean allowed(ServerPlayer player){return !inside(player) || unlimited(player) || healthy && remaining(player)>0;}
 public void tick()throws Exception{
  if(!settings.enabled()){if(!managed)server.getPlayerList().getPlayers().forEach(TimePenalty::clear);sessions.clear();notified.clear();sendTimers();return;}var now=Instant.now();var day=settings.day(now);if(usage.announceDue(now,settings))try{usage.markAnnouncement(day);for(var player:server.getPlayerList().getPlayers())player.sendSystemMessage(com.ianblk.zianmanager.Messages.format(Component.literal(settings.resetMessage())));}catch(java.io.IOException error){if(healthy)ZianManager.LOGGER.error("Daily reset announcement cannot be persisted",error);healthy=false;OpAlerts.time();}var charges=new HashMap<UUID,Long>();var present=new HashSet<UUID>();var participants=new ArrayList<ServerPlayer>();
  for(var player:List.copyOf(server.getPlayerList().getPlayers())){if(!inside(player) || unlimited(player)){if(!managed || inside(player))TimePenalty.clear(player);continue;}if(healthy && remaining(player)>0)TimePenalty.clear(player);present.add(player.getUUID());participants.add(player);String dimension=player.serverLevel().dimension().location().toString();var previous=sessions.get(player.getUUID());var pulse=DailyDungeonTime.pulse(previous==null || !previous.dimension().equals(dimension)?null:previous.at(),now,day,ZoneId.of(settings.timezone()));sessions.put(player.getUUID(),new Session(dimension,pulse.at()));long elapsed=pulse.seconds();charges.put(player.getUUID(),Math.min(remaining(player),Math.min(elapsed,86400)));}
  sessions.keySet().retainAll(present);retry.keySet().retainAll(present);notified.keySet().retainAll(present);try{usage.accumulate(charges,day);usage.flushIfDue(System.currentTimeMillis());}catch(java.io.IOException error){if(healthy)ZianManager.LOGGER.error("Daily dungeon usage cannot be saved; returning affected players to spawn",error);healthy=false;OpAlerts.time();}
  for(var player:participants){long left=healthy?remaining(player):0;if(left>0){notified.remove(player.getUUID());retry.remove(player.getUUID());warn(player,day,left);continue;}enforceEntry(player);}
  sendTimers();
 }
 private void warn(ServerPlayer player,LocalDate day,long left){
  if(warnings==null)return;
  try{var notice=warnings.poll(player.getUUID(),day,left);if(notice.isPresent())player.sendSystemMessage(com.ianblk.zianmanager.Messages.format(Component.literal(settings.warningMessage().replace("{time}",warningTime(notice.getAsLong())))));}
  catch(java.io.IOException error){if(!warningFailureLogged){warningFailureLogged=true;ZianManager.LOGGER.warn("Dungeon time warning could not be saved; skipping repeated notices",error);}}
 }
 private static String warningTime(long seconds){return seconds>=60?seconds/60+" min"+(seconds%60==0?"":" "+seconds%60+" s"):seconds+" s";}
 /** A cancellable NeoForge travel event prevents entry before entities change dimension. */
 public boolean denyTravel(ServerPlayer player,net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> target){
  if(!server.isSameThread() || !settings.enabled() || ejecting.contains(player.getUUID()) || unlimited(player))return false;
  var level=server.getLevel(target);if(level==null || !limitedWorld(level) || healthy && remaining(player)>0)return false;
  var day=settings.day(Instant.now());if(!day.equals(notified.put(player.getUUID(),day)))player.sendSystemMessage(com.ianblk.zianmanager.Messages.format(Component.literal(healthy?settings.exhaustedMessage():"No se pudo guardar tu tiempo de dungeon. Entrada bloqueada.")));
  return true;
 }
 private void sendTimers(){if(managed)return;for(var player:server.getPlayerList().getPlayers())sendTimer(player);}
 public void sendTimer(ServerPlayer player){if(managed && !inside(player))return;boolean visible=settings.hudEnabled() && inside(player);ManagerNetwork.sendTimer(player,new ManagerNetwork.Timer(visible,visible && unlimited(player),visible?remaining(player):0,settings.hudX(),settings.hudY(),settings.title(worldName(player),player.serverLevel().dimension().location().toString())));}
 public void changedDimension(ServerPlayer player){if(!ejecting.contains(player.getUUID()))retry.remove(player.getUUID());enforceEntry(player);sendTimer(player);}
 public void enforceEntry(ServerPlayer player){if(!inside(player)){if(!managed)TimePenalty.clear(player);logout(player.getUUID());return;}if(unlimited(player) || healthy && remaining(player)>0){TimePenalty.clear(player);return;}if(ejecting.contains(player.getUUID()))return;TimePenalty.apply(player);
if(!settings.day(Instant.now()).equals(notified.put(player.getUUID(),settings.day(Instant.now()))))player.sendSystemMessage(com.ianblk.zianmanager.Messages.format((healthy?Component.literal(settings.exhaustedMessage()):Component.translatableWithFallback("zianmanager.time.save_failed","No se pudo guardar tu tiempo de dungeon. Regresando al spawn para conservar tu registro."))));player.displayClientMessage(Component.translatableWithFallback("zianmanager.time.exhausted","Tiempo diario agotado. Regresando al spawn…"),true);long millis=System.currentTimeMillis();if(millis<retry.getOrDefault(player.getUUID(),0L))return;retry.put(player.getUUID(),millis+15000);String command=settings.exitCommand().replace("{player}",player.getGameProfile().getName()).replaceFirst("^/","");ejecting.add(player.getUUID());try{if(!exit(player,command))throw new IllegalStateException("El comando no confirmó la salida");if(!inside(player))TimePenalty.clear(player);}catch(Exception error){ZianManager.LOGGER.error("Dungeon time exit failed for {} using {}; retry in 15s",player.getUUID(),command,error);}finally{ejecting.remove(player.getUUID());}
 }
 private boolean exit(ServerPlayer player,String command)throws Exception{
  if(command.equals("bed") || command.equals("worldspawn"))return nativeExit(player,command.equals("bed"));
  try{
   boolean accepted;
   try{var bukkit=Class.forName("org.bukkit.Bukkit");var console=bukkit.getMethod("getConsoleSender").invoke(null);accepted=(Boolean)bukkit.getMethod("dispatchCommand",Class.forName("org.bukkit.command.CommandSender"),String.class).invoke(null,console,command);}
   catch(ClassNotFoundException pureNeoForge){accepted=server.getCommands().getDispatcher().execute(command,server.createCommandSourceStack().withPermission(4))>0;}
   if(accepted)return true;
  }catch(Exception | LinkageError error){ZianManager.LOGGER.warn("Dungeon exit command unavailable; using native bed/world spawn for {}",player.getUUID());}
  if(!inside(player))return true;
  return nativeExit(player,true);
 }
 /** Native respawn lookup does not kill the player or consume respawn-anchor charges. */
 boolean nativeExit(ServerPlayer player,boolean preferBed){
  var destination=new net.minecraft.world.level.portal.DimensionTransition(server.overworld(),player,net.minecraft.world.level.portal.DimensionTransition.DO_NOTHING);
  if(preferBed){
   var level=server.getLevel(player.getRespawnDimension());var pos=player.getRespawnPosition();
   if(level!=null && pos!=null && !limitedDestination.test(level) && level.getBlockState(pos).getBlock() instanceof net.minecraft.world.level.block.BedBlock && net.minecraft.world.level.block.BedBlock.canSetSpawn(level)){
    var state=level.getBlockState(pos);
    var stand=net.minecraft.world.level.block.BedBlock.findStandUpPosition(net.minecraft.world.entity.EntityType.PLAYER,level,pos,state.getValue(net.minecraft.world.level.block.BedBlock.FACING),player.getRespawnAngle());
    if(stand.isPresent())destination=new net.minecraft.world.level.portal.DimensionTransition(level,stand.get(),net.minecraft.world.phys.Vec3.ZERO,player.getRespawnAngle(),0,net.minecraft.world.level.portal.DimensionTransition.DO_NOTHING);
   }
  }
  if(limitedDestination.test(destination.newLevel()))throw new IllegalStateException("El spawn de salida pertenece a un mundo con tiempo limitado");
  player.stopRiding();var point=destination.pos();player.teleportTo(destination.newLevel(),point.x,point.y,point.z,Set.of(),destination.yRot(),destination.xRot());
  player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);player.fallDistance=0;
  return !inside(player);
 }
 boolean limitedWorld(net.minecraft.server.level.ServerLevel level){
  if(settings.worlds().contains(level.dimension().location().toString()))return true;
  try{var craft=level.getClass().getMethod("getWorld").invoke(level);return settings.worlds().contains((String)Class.forName("org.bukkit.World").getMethod("getName").invoke(craft));}catch(Exception | LinkageError ignored){return false;}
 }
}
