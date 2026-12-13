package com.ianblk.zianmanager;
import com.google.gson.*;
import com.ianblk.zianmanager.core.*;
import com.ianblk.zianmanager.core.Definitions.*;
import com.ianblk.zianmanager.core.EncounterLedger.*;
import com.ianblk.zianmanager.permission.ManagerPermissions;
import com.ianblk.zianmanager.reward.*;
import net.minecraft.server.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.Player;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.world.BossEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.*;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.bus.api.EventPriority;
import java.util.*;

public final class ManagerRuntime {
    private com.ianblk.zianmanager.core.DungeonEntrances entrances;
    private static ManagerRuntime instance;private MinecraftServer server;private ManagerStore store;private EncounterLedger ledger;private LootService loot;private com.ianblk.zianmanager.core.LootChanges lootChanges;private NpcCommands npcCommands;private DungeonTimeRuntime dungeonTime;private WorldTimeRuntime worldTime;
    private record Death(Mob mob,net.minecraft.world.damagesource.DamageSource source){}
    private final Map<UUID,Death> deaths=new LinkedHashMap<>();
    private final Map<UUID,Mob> previews=new HashMap<>();private final Map<UUID,Session> sessions=new HashMap<>();private final Map<UUID,ServerBossEvent> bars=new HashMap<>();private final Map<UUID,Integer> missing=new HashMap<>();private long ticks;
    private final KeyUseGate keyUseGate=new KeyUseGate();private final ZoneHolograms holograms=new ZoneHolograms();
    private record Session(UUID token,String type,String id,long until,BlockPos pos){}
    public static ManagerRuntime get(){return instance;}
    public ManagerStore store(){ready();return store;}
    public Run encounter(String id){ready();return ledger.get(id);}
    public WorldTimeRuntime worldTime(){ready();return worldTime;}
    public DungeonTimeRuntime dungeonTime(){ready();return dungeonTime;}
    public LootService loot(){ready();return loot;}
    public ManagerRuntime(){
        instance=this;
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e)->start(e.getServer()));
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,(net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent e)->{if(worldTime!=null && e.getEntity() instanceof ServerPlayer player && worldTime.denyTravel(player,e.getDimension()))e.setCanceled(true);});
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerChangedDimensionEvent e)->{if(worldTime!=null && e.getEntity() instanceof ServerPlayer player)worldTime.changedDimension(player);});
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent e)->{if(e.getEntity() instanceof ServerPlayer player)OpAlerts.joined(player);});
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e)->{if(worldTime!=null)worldTime.logout(e.getEntity().getUUID());});
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e)->{if(worldTime!=null)worldTime.flush();OpAlerts.unbind();bars.values().forEach(ServerBossEvent::removeAllPlayers);bars.clear();previews.values().forEach(Entity::discard);previews.clear();deaths.clear();sessions.clear();missing.clear();spawnRetry.clear();keyUseGate.clear();holograms.clear();server=null;store=null;ledger=null;loot=null;npcCommands=null;dungeonTime=null;worldTime=null;});
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,this::drops);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,(net.neoforged.neoforge.event.entity.living.LivingDeathEvent e)->{
            if(ledger!=null && e.getEntity() instanceof Mob mob && mob.getPersistentData().contains("ZianManagerRun"))deaths.put(mob.getUUID(),new Death(mob,e.getSource()));
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,(BlockEvent.BreakEvent e)->{
            if(!ManagerBlocks.isChest(e.getState()))return;
            if(!(e.getPlayer() instanceof ServerPlayer player) || !player.isCreative() || !admin(player) || store==null){e.setCanceled(true);return;}
            try{var chest=store.data().chests().values().stream().filter(c->c.dimension().equals(dimension(player)) && new BlockPos(c.x(),c.y(),c.z()).equals(e.getPos())).findFirst().orElse(null);if(chest!=null)store.remove("chest",chest.uuid().toString());}
            catch(Exception error){e.setCanceled(true);ZianManager.LOGGER.error("Cannot unregister chest; break denied",error);}
        });
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickBlock e)->{
            if(e.getEntity() instanceof ServerPlayer player && player.isShiftKeyDown() && ManagerBlocks.isChest(e.getLevel().getBlockState(e.getPos())) && admin(player)){
                e.setCanceled(true);e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);openChest(player,e.getPos());
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.EntityInteract e)->{
            if(e.getEntity() instanceof ServerPlayer player && store!=null){var npc=store.data().npcs().get(e.getTarget().getUUID());if(npc!=null){e.setCanceled(true);e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);openDialogue(player,npc);}}
        });
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e)->{
            if(e.getLevel().isClientSide)return;var tag=e.getEntity().getPersistentData();if(tag.getBoolean("ZianManagerCountdown") && !holograms.owns(e.getEntity().getUUID())){e.setCanceled(true);return;}if(tag.getBoolean("ZianManagerPreview") && !previews.containsKey(e.getEntity().getUUID())){e.setCanceled(true);return;}if(store!=null && tag.getBoolean("ZianManagerNpc") && !store.data().npcs().containsKey(e.getEntity().getUUID())){e.setCanceled(true);return;}if(ledger==null)return;
            if(tag.contains("ZianManagerRun")){
                var run=ledger.get(tag.getString("ZianManagerZone"));
                if(run==null || !run.uuid().toString().equals(tag.getString("ZianManagerRun")) || run.phase()==Phase.CANCELLED || run.spawns().stream().noneMatch(s->s.uuid().equals(e.getEntity().getUUID()) && !s.defeated())){e.setCanceled(true);}
            }
        });
    }
    private void start(MinecraftServer value){server=value;OpAlerts.bind(value);ticks=0;try{
        var base=server.getWorldPath(LevelResource.ROOT).resolve("data/zianmanager");store=new ManagerStore(base.resolve("definitions.json"));ledger=new EncounterLedger(base.resolve("encounters.json"));for(var c:List.copyOf(store.data().chests().values()))if(c.block().equals("zianmanager:dungeon_chest"))store.put(new ChestSpec(c.uuid(),c.dimension(),c.x(),c.y(),c.z(),c.loot(),c.minutes(),"zianmanager:loot_common_crate",c.facing()));loot=new LootService(server,store);{var cfg=net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get().resolve("zianmanager");lootChanges=new com.ianblk.zianmanager.core.LootChanges(store,new com.ianblk.zianmanager.nick.NickHistory(cfg.resolve("config-backups"),cfg.resolve("config-changes.jsonl"),System::currentTimeMillis,"loot"));}npcCommands=new NpcCommands(base.resolve("npc_commands.json"));npcCommands.onFull=OpAlerts::npcJournal;new NpcTrading(base.resolve("npc_trades.json"));entrances=new com.ianblk.zianmanager.core.DungeonEntrances(base.resolve("dungeon_entrances.json"));dungeonTime=new DungeonTimeRuntime(server,base,"dungeon",DailyDungeonTime.Settings.defaults(),true);worldTime=new WorldTimeRuntime(server,base,()->dungeonTime);
        ZianManager.LOGGER.info("Zian Manager ready: {} archived mob definitions, {} legacy zones, {} preserved reward tables; chests, NPCs, vaults and world time",store.data().mobs().size(),store.data().zones().size(),store.data().loot().size());
    }catch(Exception error){store=null;ledger=null;loot=null;npcCommands=null;ZianManager.LOGGER.error("Zian Manager unavailable; source files preserved",error);OpAlerts.start();}}
    private void ready(){if(server==null || store==null || ledger==null || loot==null)throw new IllegalStateException("Zian Manager no está listo; revisa sus archivos");}
    private boolean admin(ServerPlayer player){return ManagerPermissions.allows(player.createCommandSourceStack(),"admin",true);}
    public ServerLevel level(String dimension){return server.getLevel(ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse(dimension)));}
    private static Point here(ServerPlayer player){return new Point(player.getX(),player.getY(),player.getZ(),player.getYRot());}
    private static String dimension(ServerPlayer player){return player.serverLevel().dimension().location().toString();}
    private static JsonObject fields(String json){var parsed=JsonParser.parseString(json);if(!parsed.isJsonObject() || parsed.getAsJsonObject().size()>24)throw new IllegalArgumentException("Formulario inválido");return parsed.getAsJsonObject();}
    private static String str(JsonObject f,String key,String fallback){return f.has(key)?f.get(key).getAsString():fallback;}
    private static int num(JsonObject f,String key,int fallback){return Integer.parseInt(str(f,key,""+fallback));}
    private static double dec(JsonObject f,String key,double fallback){return Double.parseDouble(str(f,key,""+fallback));}
    public void request(ServerPlayer player,String type,String id){
        try{ready();if(!admin(player))throw new IllegalArgumentException("Necesitas zianmanager.admin");view(player,type,id,null,"");}
        catch(Exception error){player.sendSystemMessage(com.ianblk.zianmanager.Messages.format(Messages.error(error,"zianmanager.error.unknown","Error inesperado")));}
    }
    public void openChest(ServerPlayer player,BlockPos pos){
        try{ready();var chest=store.data().chests().values().stream().filter(c->c.dimension().equals(dimension(player)) && new BlockPos(c.x(),c.y(),c.z()).equals(pos)).findFirst().orElse(null);
            if(admin(player) && (player.isShiftKeyDown() || chest==null)){view(player,"chest",chest==null?"":chest.uuid().toString(),pos,"");return;}
            if(!ManagerPermissions.allows(player.createCommandSourceStack(),"loot",false))throw new IllegalArgumentException("No tienes permiso para abrir este cofre");
            if(chest==null)throw new IllegalArgumentException("Cofre sin configurar. El administrador debe usar Shift + clic derecho.");
            if(!ManagerBlocks.keyFor(chest.block()).isEmpty()){long delay=keyUseGate.enter(player.getUUID(),server.getTickCount());if(delay>0){player.displayClientMessage(Component.translatableWithFallback("zianmanager.key.wait","Espera %s segundo(s) para usar otra llave.",(delay+19)/20),true);return;}}
            if(!worldTime.allowed(player))throw new IllegalArgumentException("Tiempo diario de dungeon agotado");
            long wait=loot.remaining(player,"chest."+chest.uuid(),chest.minutes());if(wait>0)throw new IllegalArgumentException("Este tesoro volverá a abrirse en "+((wait+59999)/60000)+" min.");
            var claim=loot.reserve(player,"chest."+chest.uuid(),chest.loot(),chest.minutes(),pos);
            if(claim.review()){player.sendSystemMessage(com.ianblk.zianmanager.Messages.format(Component.translatableWithFallback("zianmanager.loot.review_pending","Entrega pendiente de revisión; no se repetirá.")));return;}player.serverLevel().blockEvent(pos,player.serverLevel().getBlockState(pos).getBlock(),1,1);loot.scheduleChest(player,claim.id());
        }catch(Exception error){if(error instanceof java.io.IOException)ZianManager.LOGGER.error("Chest delivery failed player={} position={}; preserved for review",player.getUUID(),pos,error);player.sendSystemMessage(com.ianblk.zianmanager.Messages.format(Messages.error(error,"zianmanager.error.unknown","Error inesperado")));}
    }
    public boolean legacyCombatBusy(){ready();return store.data().zones().keySet().stream().map(ledger::get).filter(java.util.Objects::nonNull).anyMatch(r->r.phase()==Phase.ACTIVE||r.phase()==Phase.WAITING||r.phase()==Phase.REVIEW);}
    public JsonObject exportCombat(){ready();return com.ianblk.zianmanager.core.AtomicJson.GSON.toJsonTree(store.data()).getAsJsonObject();}
    private boolean chestTable(String id){var table=store.data().loot().get(id);return table!=null&&(table.category().equals("CHEST")||store.data().chests().values().stream().anyMatch(c->c.loot().equals(id)));}
    public void view(ServerPlayer player,String type,String id,BlockPos context,String notice){ManagerNetwork.send(player,snapshot(player,type,id,context,notice).toString());}
    private JsonObject snapshot(ServerPlayer player,String type,String id,BlockPos context,String notice){
        if(Set.of("mob","mobs","zone","zones").contains(type))throw new IllegalArgumentException("Mobs, jefes y encuentros se configuran ahora en Zian Mobs. Los datos antiguos se conservan para importarlos.");
        if(type.equals("loot")&&!id.isEmpty()&&!chestTable(id))throw new IllegalArgumentException("Esta recompensa de combate se conserva para Zian Mobs; aquí solo se editan recompensas de cofres.");
        UUID token=UUID.randomUUID();sessions.put(player.getUUID(),new Session(token,type,id,System.currentTimeMillis()+300000,context));
        var out=new JsonObject();out.addProperty("type",type);out.addProperty("id",id);out.addProperty("token",token.toString());out.addProperty("title","Zian Manager · "+type);out.addProperty("notice",notice);
        var f=new JsonObject();var list=new JsonArray();
        if(type.equals("root")){
            for(String section:List.of("chests","vault","npcs","entrances","times","nicks","quests","streamer","skins")){var e=new JsonObject();e.addProperty("id",section);e.addProperty("name",section);list.add(e);}
        }else if(type.equals("times")){for(String profile:worldTime.profiles().keySet()){var e=new JsonObject();e.addProperty("id",profile);e.addProperty("name",switch(profile){case "dungeon"->"Dungeon";case "nether"->"Nether";case "end"->"End";default->"Farmeo";});list.add(e);}
        }else if((type.endsWith("s") && !type.equals("nicks") && !type.equals("quests") && !type.equals("skins")) || type.equals("lootlist")){ // "nicks", "quests" y "skins" los rellenan NickAdmin.fill, QuestAdmin.fill y SkinAdmin.fill más abajo
            var ids=switch(type){case "entrances"->entrances.all().keySet();case "mobs"->store.data().mobs().keySet();case "zones"->store.data().zones().keySet();case "lootlist"->store.data().loot().keySet().stream().filter(this::chestTable).collect(java.util.stream.Collectors.toSet());default->Set.<String>of();};
            ids.stream().sorted().forEach(k->{var e=new JsonObject();e.addProperty("id",k);e.addProperty("name",type.equals("entrances")?entrances.get(k).name()+" · "+entrances.get(k).points().size()+" puntos":type.equals("zones")?store.data().zones().get(k).name()+" · "+k:k);list.add(e);});
            if(type.equals("chests"))store.data().chests().values().stream().filter(c->c.dimension().equals(dimension(player))).forEach(c->{var e=new JsonObject();e.addProperty("id",c.uuid().toString());e.addProperty("name",c.loot()+" · "+c.x()+","+c.y()+","+c.z());list.add(e);});
            if(type.equals("npcs"))store.data().npcs().values().stream().filter(c->c.dimension().equals(dimension(player))).forEach(c->{var e=new JsonObject();e.addProperty("id",c.uuid().toString());e.addProperty("name",c.name());list.add(e);});
        }else if(type.equals("vault")){var settings=VaultCooldownRuntime.INSTANCE.settingsSnapshot();field(f,"enabled",settings.enabled());field(f,"normalMinutes",settings.normalMinutes());field(f,"ominousMinutes",settings.ominousMinutes());field(f,"adjustMinutes",1);out.addProperty("notice",VaultCooldownRuntime.INSTANCE.statusText()+" · Cambiar ajustes no reinicia esperas ya iniciadas.");
        }else if(type.equals("entrance")){
 var dungeon=entrances.all().get(id);field(f,"id",id.isEmpty()?"dungeon_"+UUID.randomUUID().toString().substring(0,8):id);field(f,"name",dungeon==null?"Nueva dungeon":dungeon.name());field(f,"pointName","Entrada "+(dungeon==null?1:dungeon.points().size()+1));field(f,"pointId",dungeon==null || dungeon.points().isEmpty()?"":dungeon.points().get(0).id());
 out.addProperty("notice",notice+" · "+(dungeon==null?0:dungeon.points().size())+" puntos guardados");
 }else if(type.equals("time")){var settings=worldTime.profile(id).settings();field(f,"enabled",settings.enabled());field(f,"worlds",String.join(",",settings.worlds()));field(f,"timezone",settings.timezone());field(f,"defaultWeekday",settings.defaultWeekday());field(f,"defaultWeekend",settings.defaultWeekend());field(f,"vipWeekday",settings.vipWeekday());field(f,"vipWeekend",settings.vipWeekend());field(f,"vipPermission",settings.vipPermission());field(f,"bypassPermission",settings.bypassPermission());field(f,"exitCommand",settings.exitCommand());field(f,"tiers",AtomicJson.GSON.toJson(settings.tiers()));field(f,"resetMessage",settings.resetMessage());field(f,"exhaustedMessage",settings.exhaustedMessage());field(f,"warningMessage",settings.warningMessage());field(f,"hudX",settings.hudX());field(f,"hudY",settings.hudY());field(f,"hudEnabled",settings.hudEnabled());field(f,"hudTitle",settings.hudTitle());field(f,"worldTitles",AtomicJson.GSON.toJson(settings.worldTitles()));
        }else if(type.equals("mob")){
            var m=store.data().mobs().get(id);field(f,"id",id.isEmpty()?"mob_"+UUID.randomUUID().toString().substring(0,8):id);field(f,"name",m==null?"Guardián":m.name());field(f,"entity",m==null?"minecraft:zombie":m.entity());field(f,"health",m==null?40:m.health());field(f,"damage",m==null?6:m.damage());field(f,"armor",m==null?4:m.armor());field(f,"toughness",m==null?0:m.toughness());field(f,"knockback",m==null?0:m.knockback());field(f,"boss",m!=null && m.boss());field(f,"loot",m==null?"":m.loot());field(f,"slot","mainhand");field(f,"effects",m==null?"":m.effects().stream().map(e->e.id()+","+e.amplifier()+","+e.seconds()).collect(java.util.stream.Collectors.joining(";")));
            if(m!=null)m.equipment().forEach((slot,item)->{var e=new JsonObject();e.addProperty("id",slot);e.addProperty("name",slot+": "+LootService.item(player,item).getHoverName().getString());list.add(e);});
        }else if(type.equals("loot")){
            var l=store.data().loot().get(id);field(f,"id",id.isEmpty()?"loot_"+UUID.randomUUID().toString().substring(0,8):id);field(f,"category","CHEST");field(f,"rolls",l==null?2:l.rolls());field(f,"independent",l!=null && l.independent());field(f,"table",l==null?"minecraft:chests/simple_dungeon":l.table());field(f,"weight",10);field(f,"min",1);field(f,"max",1);field(f,"entry",0);
            if(l!=null){int total=l.entries().stream().mapToInt(LootEntry::weight).sum();for(int i=0;i<l.entries().size();i++){var entry=l.entries().get(i);var e=new JsonObject();e.addProperty("id",""+i);e.addProperty("icon",BuiltInRegistries.ITEM.getKey(LootService.item(player,entry.item()).getItem()).toString());e.addProperty("display",LootService.item(player,entry.item()).getHoverName().getString());e.addProperty("weight",entry.weight());e.addProperty("min",entry.min());e.addProperty("max",entry.max());e.addProperty("name",i+": "+LootService.item(player,entry.item()).getHoverName().getString()+" · "+String.format(java.util.Locale.ROOT,"%.1f%%",l.independent()?entry.weight():100.0*entry.weight()/total)+" · "+entry.min()+"–"+entry.max());list.add(e);}}
        }else if(type.equals("zone")){
            var z=store.data().zones().get(id);field(f,"name",z==null?"Nueva dungeon":z.name());field(f,"id",id.isEmpty()?"zona_"+UUID.randomUUID().toString().substring(0,8):id);field(f,"team",z==null?"":String.join(",",z.team()));field(f,"waves",z==null?1:z.waves());field(f,"pauseSeconds",z==null?5:z.pauseSeconds());field(f,"respawnSeconds",z==null?600:z.respawnSeconds());field(f,"completionLoot",z==null?"":z.completionLoot());field(f,"enabled",z!=null && z.enabled());field(f,"radiusX",z!=null && z.center()!=null?z.radiusX():z!=null && z.first()!=null && z.second()!=null?Math.max(1,(int)Math.ceil(Math.abs(z.first().x()-z.second().x())/2)):3);field(f,"radiusZ",z!=null && z.center()!=null?z.radiusZ():z!=null && z.first()!=null && z.second()!=null?Math.max(1,(int)Math.ceil(Math.abs(z.first().z()-z.second().z())/2)):3);field(f,"above",z!=null && z.center()!=null?z.above():z!=null && z.first()!=null && z.second()!=null?Math.max(1,(int)Math.ceil(Math.abs(z.first().y()-z.second().y()))+1):6);field(f,"below",z!=null && z.center()!=null?z.below():0);
            if(z!=null){var preview=AtomicJson.GSON.toJsonTree(z).getAsJsonObject();var active=ledger.get(id);var markers=new JsonArray();if(active!=null && active.phase()==Phase.ACTIVE)for(var mob:active.spawns())if(!mob.defeated())markers.add(AtomicJson.GSON.toJsonTree(mob.point()));preview.add("points",markers);out.add("zonePreview",preview);out.addProperty("notice",notice+" · Aparición automática · Centro: "+(z.center()==null?"pendiente":((int)z.center().x()+", "+(int)z.center().y()+", "+(int)z.center().z()))+" · "+(ledger.get(id)==null?"Sin encuentro":ledger.get(id).phase()));}
        }else if(type.equals("chest")){
            var c=id.isEmpty()?null:store.data().chests().get(UUID.fromString(id));field(f,"loot",c==null?"":c.loot());String blockId=c!=null?c.block():context==null?"":BuiltInRegistries.BLOCK.getKey(player.serverLevel().getBlockState(context).getBlock()).toString();boolean keyed=!blockId.isEmpty() && !ManagerBlocks.keyFor(blockId).isEmpty();out.addProperty("keyed",keyed);field(f,"minutes",c==null?(keyed?0:10):c.minutes());if(keyed)field(f,"noCooldown",c==null || c.minutes()==0);if(context==null && c!=null){context=new BlockPos(c.x(),c.y(),c.z());sessions.put(player.getUUID(),new Session(token,type,id,System.currentTimeMillis()+300000,context));}
            out.addProperty("notice","Shift + clic derecho: editar · retirada: creativo con permiso admin");
        }else if(type.equals("npc")){
            var n=id.isEmpty()?null:store.data().npcs().get(UUID.fromString(id));field(f,"name",n==null?"Guía":n.name());field(f,"text",n==null?"Bienvenido a la dungeon.":n.text());field(f,"skin",n==null?"heraldo_real":n.skin());field(f,"button",n==null?"Entrar":n.button());field(f,"command",n==null?"":n.command());field(f,"cooldownSeconds",n==null?60:n.cooldownSeconds());field(f,"extraActions",AtomicJson.GSON.toJson(n==null?List.of():n.extraActions()));field(f,"entrance",n==null?"":com.ianblk.zianmanager.core.DungeonEntrances.target(n.command()));
        }else if(type.equals("nicks")||type.equals("nickfilter")){NickAdmin.fill(player,type,id,out,list);
        }else if(type.equals("quests")||type.equals("quest")||type.equals("questwl")){QuestAdmin.fill(player,type,id,out,list);
        }else if(type.equals("streamer")||type.equals("streamerlist")){StreamerAdmin.fill(player,type,id,out,list);
        }else if(type.equals("skins")){SkinAdmin.fill(player,type,id,out,list);
        }else throw new IllegalArgumentException("Pantalla desconocida");
        var choices=new JsonObject();var tables=new JsonArray();store.data().loot().values().stream().filter(l->chestTable(l.id())).sorted(java.util.Comparator.comparing(LootSpec::id)).forEach(l->{var e=new JsonObject();e.addProperty("id",l.id());e.addProperty("name",l.id()+" · "+l.category()+" · "+l.rolls()+" objetos");tables.add(e);});choices.add("loot",tables);
        var mobs=new JsonArray();store.data().mobs().values().stream().sorted(java.util.Comparator.comparing(MobSpec::name)).forEach(m->{var e=new JsonObject();e.addProperty("id",m.id());e.addProperty("name",m.name()+(m.boss()?" · Jefe":""));mobs.add(e);});choices.add("mobs",mobs);var dungeonChoices=new JsonArray();entrances.all().values().stream().sorted(java.util.Comparator.comparing(com.ianblk.zianmanager.core.DungeonEntrances.Dungeon::name)).forEach(d->{var e=new JsonObject();e.addProperty("id",d.id());e.addProperty("name",d.name()+" · "+d.points().size()+" puntos");dungeonChoices.add(e);});choices.add("entrances",dungeonChoices);
 var pointChoices=new JsonArray();if(type.equals("entrance") && entrances.all().containsKey(id))for(var p:entrances.get(id).points()){var e=new JsonObject();e.addProperty("id",p.id());e.addProperty("name",p.name()+" · "+p.dimension()+" · "+(int)p.position().x()+", "+(int)p.position().y()+", "+(int)p.position().z());pointChoices.add(e);}choices.add("points",pointChoices);out.add("choices",choices);
        out.add("fields",f);out.add("entries",list);return out;
    }
    private boolean safeArrival(ServerPlayer player,com.ianblk.zianmanager.core.DungeonEntrances.Arrival arrival){
 var target=level(arrival.dimension());if(target==null)return false;var p=arrival.position();
 if(p.y()<target.getMinBuildHeight()+1 || p.y()+player.getBbHeight()>=target.getMaxBuildHeight())return false;
 var foot=net.minecraft.core.BlockPos.containing(p.x(),p.y()-0.1,p.z());
 var box=new net.minecraft.world.phys.AABB(p.x()-player.getBbWidth()/2,p.y(),p.z()-player.getBbWidth()/2,p.x()+player.getBbWidth()/2,p.y()+player.getBbHeight(),p.z()+player.getBbWidth()/2);
 if(!target.getWorldBorder().isWithinBounds(net.minecraft.core.BlockPos.containing(box.minX,box.minY,box.minZ)) || !target.getWorldBorder().isWithinBounds(net.minecraft.core.BlockPos.containing(box.maxX,box.maxY,box.maxZ)))return false;
 var floor=target.getBlockState(foot);if(!floor.isFaceSturdy(target,foot,net.minecraft.core.Direction.UP) || !target.noCollision(box))return false;
 var hazards=Set.of("minecraft:lava","minecraft:fire","minecraft:soul_fire","minecraft:cactus","minecraft:magma_block","minecraft:campfire","minecraft:soul_campfire","minecraft:sweet_berry_bush","minecraft:powder_snow");
 return !hazards.contains(BuiltInRegistries.BLOCK.getKey(floor.getBlock()).toString()) && target.getBlockStates(box).allMatch(s->s.getFluidState().isEmpty() && !hazards.contains(BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString()));
 }
    private static void field(JsonObject object,String key,Object value){object.addProperty(key,String.valueOf(value));}
    public void action(ServerPlayer player,ManagerNetwork.Action action){
        Session session=sessions.get(player.getUUID());if(session==null || !session.token.equals(action.token()) || session.until<System.currentTimeMillis())return;
        sessions.remove(player.getUUID());String id=session.id;final String selected=id;String notice="Guardado";
        try{ready();var f=fields(action.json());
            if(session.type.equals("claim")){
                if(!action.operation().equals("claim") || session.pos==null || player.distanceToSqr(Vec3(session.pos))>36 || !ManagerBlocks.isChest(player.serverLevel().getBlockState(session.pos)) || !ManagerPermissions.allows(player.createCommandSourceStack(),"loot",false))throw new IllegalArgumentException("Cofre no disponible");
                loot.deliver(player,UUID.fromString(id));return;
            }
            if(session.type.equals("dialogue")){
                if(!Set.of("npc_command","npc_trade","quest").contains(action.operation()))throw new IllegalArgumentException("Acción inválida");
                var npc=store.data().npcs().get(UUID.fromString(id));var entity=player.serverLevel().getEntity(UUID.fromString(id));
                if(npc==null || entity==null || entity.distanceToSqr(player)>36 || !npc.dimension().equals(dimension(player)) || !ManagerPermissions.allows(player.createCommandSourceStack(),"npc",false))throw new IllegalArgumentException("NPC no disponible");
                if(action.operation().equals("npc_trade")){NpcTrading.get().open(player,npc.uuid());return;}
                if(action.operation().equals("quest")){QuestRuntime.handle(player,npc,str(f,"button",""));return;}
                String buttonId=str(f,"button","main");String chosenCommand;int cooldown;
                if(buttonId.equals("main")){chosenCommand=npc.command();cooldown=npc.cooldownSeconds();}else{var selectedButton=npc.extraActions().stream().filter(b->b.id().equals(buttonId)).findFirst().orElseThrow(()->new IllegalArgumentException("Botón inexistente"));chosenCommand=selectedButton.command();cooldown=selectedButton.cooldownSeconds();}
                if(chosenCommand.isBlank())throw new IllegalArgumentException("Botón sin comando");
 String arrivalId=com.ianblk.zianmanager.core.DungeonEntrances.target(chosenCommand);
 if(!arrivalId.isEmpty()){
 if(player.isPassenger())throw new IllegalArgumentException("Baja de tu montura antes de entrar");
 var candidates=entrances.get(arrivalId).points().stream().filter(p->safeArrival(player,p)).toList();
 if(candidates.isEmpty())throw new IllegalArgumentException("No hay puntos de llegada seguros disponibles");
 var destination=candidates.get(player.getRandom().nextInt(candidates.size()));var targetLevel=level(destination.dimension());
 if(worldTime.denyTravel(player,targetLevel.dimension()))return;
 npcCommands.begin(npc.uuid(),player.getUUID(),buttonId,cooldown,System.currentTimeMillis());
 var point=destination.position();player.teleportTo(targetLevel,point.x(),point.y(),point.z(),Set.of(),point.yaw(),0);player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);player.fallDistance=0;
 boolean arrived=player.serverLevel()==targetLevel && player.distanceToSqr(point.x(),point.y(),point.z())<1;
 npcCommands.complete(npc.uuid(),player.getUUID(),buttonId,arrived,System.currentTimeMillis());
 if(!arrived)throw new IllegalArgumentException("El traslado no se confirmó; requiere revisión");
 worldTime.changedDimension(player);ZianManager.LOGGER.info("[ZIAN-MANAGER] action=dungeon_entry dungeon={} point={} player={} result=DONE",arrivalId,destination.id(),player.getUUID());return;
 }
                npcCommands.begin(npc.uuid(),player.getUUID(),buttonId,cooldown,System.currentTimeMillis());
                String command=chosenCommand.replace("{player}",player.getGameProfile().getName());
                String root=command.split(" ",2)[0];if(root.startsWith("minecraft:") && server.getCommands().getDispatcher().getRoot().getChild(root)==null && server.getCommands().getDispatcher().getRoot().getChild(root.substring(10))!=null)command=command.substring(10);
                try{int result=server.getCommands().getDispatcher().execute(command,server.createCommandSourceStack().withLevel(player.serverLevel()).withPosition(player.position()).withPermission(4));npcCommands.complete(npc.uuid(),player.getUUID(),buttonId,result>0,System.currentTimeMillis());ZianManager.LOGGER.info("[ZIAN-MANAGER] action=npc_command npc={} player={} result={}",npc.uuid(),player.getUUID(),result>0?"DONE":"FAILED");if(result<=0)throw new IllegalArgumentException("El comando no confirmó éxito; requiere revisión.");}
                catch(Exception error){ZianManager.LOGGER.error("NPC command execution needs review for NPC {} player {}",npc.uuid(),player.getUUID(),error);throw error;}
                return;
            }
            if(session.type.equals("nicks")||session.type.equals("nickfilter")){NickAdmin.action(player,session.type,id,action.operation(),f);return;}
            if(session.type.equals("quests")||session.type.equals("quest")||session.type.equals("questwl")){QuestAdmin.action(player,session.type,id,action.operation(),f);return;}
            if(session.type.equals("streamer")||session.type.equals("streamerlist")){StreamerAdmin.action(player,session.type,id,action.operation(),f);return;}
            if(session.type.equals("skins")){SkinAdmin.action(player,session.type,id,action.operation(),f);return;}
            if(!admin(player))throw new IllegalArgumentException("No tienes permiso");
            String operation=action.operation();
            if(Set.of("mob","zone").contains(session.type))throw new IllegalArgumentException("Usa Zian Mobs para editar criaturas y encuentros");
            if(session.type.equals("loot")&&!id.isEmpty()&&!chestTable(id))throw new IllegalArgumentException("Las recompensas de combate se editan en Zian Mobs");
            if(session.type.equals("vault")){var vault=VaultCooldownRuntime.INSTANCE;switch(operation){case "save"->vault.saveFromUi(player,new VaultCooldownRuntime.Settings(Boolean.parseBoolean(str(f,"enabled","true")),num(f,"normalMinutes",30),num(f,"ominousMinutes",60)));case "vault_reset"->vault.adjustFromUi(player,0);case "vault_adjust"->vault.adjustFromUi(player,num(f,"adjustMinutes",1));case "vault_reload"->vault.reloadFromUi();default->throw new IllegalArgumentException("Acción de bóveda desconocida");}view(player,"vault","",null,"Bóvedas actualizadas");return;}
            if(operation.equals("edit_trades")&&session.type.equals("npc")){NpcTrading.get().edit(player,UUID.fromString(id));return;}
            if(operation.equals("delete"))throw new IllegalArgumentException("Confirma con Eliminar confirmado");
            if(operation.equals("delete_confirmed")){
                if(session.type.equals("zone"))cancel(id);
                if(session.type.equals("mob") && store.data().zones().values().stream().anyMatch(z->z.team().contains(selected)))throw new IllegalArgumentException("La plantilla está usada por una zona");
                if(session.type.equals("loot") && (store.data().mobs().values().stream().anyMatch(m->m.loot().equals(selected)) || store.data().chests().values().stream().anyMatch(c->c.loot().equals(selected)) || store.data().zones().values().stream().anyMatch(z->z.completionLoot().equals(selected))))throw new IllegalArgumentException("Loot usado por mobs o cofres");
                if(session.type.equals("entrance")){if(store.data().npcs().values().stream().anyMatch(n->n.command().equals(com.ianblk.zianmanager.core.DungeonEntrances.PREFIX+selected) || n.extraActions().stream().anyMatch(b->b.command().equals(com.ianblk.zianmanager.core.DungeonEntrances.PREFIX+selected))))throw new IllegalArgumentException("Dungeon vinculada a un NPC; desvincúlala primero");entrances.remove(id);view(player,"entrances","",null,"Entrada eliminada");return;}
 if(session.type.equals("npc")){var n=store.data().npcs().get(UUID.fromString(id));if(n!=null){var entity=level(n.dimension()).getEntity(n.uuid());if(entity!=null)entity.discard();}}
                if(session.type.equals("chest")){var c=id.isEmpty()?null:store.data().chests().get(UUID.fromString(id));BlockPos pos=session.pos;if(pos==null)throw new IllegalArgumentException("Selecciona el cofre");if(c!=null)store.remove("chest",id);player.serverLevel().setBlockAndUpdate(pos,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());request(player,"chests","");return;}
                if(session.type.equals("loot")){var who=NickRuntime.actor(player.createCommandSourceStack());try{lootChanges.delete(who.uuid(),who.name(),id);}catch(Exception error){lootFailed(who,"delete",id,error);throw error;}ZianManager.LOGGER.info("[ZIAN-AUDIT] module=loot admin={}({}) op=delete table={} result=DONE",who.name(),who.uuid(),id);}else store.remove(session.type,id);request(player,session.type.equals("loot")?"lootlist":session.type+"s","");return;
            }
            if(session.type.equals("entrance")){
 String chosen=str(f,"id",id),name=str(f,"name","");if(!id.isEmpty() && !id.equals(chosen) || id.isEmpty() && entrances.all().containsKey(chosen))throw new IllegalArgumentException("Referencia existente o cambiada");
 if(!Set.of("save","add_point","replace_point","remove_point").contains(operation))throw new IllegalArgumentException("Acción inválida");
 if(operation.equals("add_point") || operation.equals("replace_point")){
 String pointId=operation.equals("replace_point")?str(f,"pointId",""):"p_"+UUID.randomUUID().toString().substring(0,8);
 var captured=new com.ianblk.zianmanager.core.DungeonEntrances.Arrival(pointId,str(f,"pointName","Entrada"),dimension(player),here(player));
 if(!safeArrival(player,captured))throw new IllegalArgumentException("Colócate en suelo firme, sin obstáculos ni peligros");
 if(id.isEmpty()){entrances.put(new com.ianblk.zianmanager.core.DungeonEntrances.Dungeon(chosen,name,List.of(captured)));}else entrances.capture(chosen,name,captured,operation.equals("replace_point"));
 notice="Punto guardado desde tu posición";
 }else if(operation.equals("remove_point")){entrances.removePoint(chosen,str(f,"pointId",""));notice="Punto eliminado";}else entrances.save(chosen,name);
 id=chosen;
 }else if(session.type.equals("time")){if(operation.equals("add_world")){String world=DungeonTimeRuntime.worldName(player);if(world.isEmpty())world=dimension(player);var worlds=new LinkedHashSet<>(Arrays.stream(str(f,"worlds","").split(",")).map(String::trim).filter(v->!v.isEmpty()).toList());worlds.add(world);f.addProperty("worlds",String.join(",",worlds));}if(DailyDungeonTime.exitCommandNeedsOp4(worldTime.profile(id).settings().exitCommand(),str(f,"exitCommand","bed")) && !ManagerPermissions.allowsNpcCommands(player.createCommandSourceStack()))throw new IllegalArgumentException("Cambiar el comando de salida requiere OP nivel 4 y el permiso zianmanager.admin.npc-commands");worldTime.configure(id,new DailyDungeonTime.Settings(Boolean.parseBoolean(str(f,"enabled","false")),Arrays.stream(str(f,"worlds","").split(",")).map(String::trim).filter(v->!v.isEmpty()).toList(),str(f,"timezone","America/Guayaquil"),num(f,"defaultWeekday",30),num(f,"defaultWeekend",90),num(f,"vipWeekday",120),num(f,"vipWeekend",180),str(f,"vipPermission","zianmanager.dungeon.vip"),str(f,"bypassPermission","zianmanager.dungeon.bypass"),str(f,"exitCommand","bed"),Arrays.asList(AtomicJson.GSON.fromJson(str(f,"tiers","[]"),DailyDungeonTime.Tier[].class)),str(f,"resetMessage","¡El tiempo diario de las dungeons se ha regenerado!"),str(f,"exhaustedMessage","Se te acabó el tiempo por el día de hoy. Tu tiempo se renovará a las 00:00 UTC -5."),num(f,"hudX",2),num(f,"hudY",12),Boolean.parseBoolean(str(f,"hudEnabled","true")),str(f,"warningMessage","[Dungeon] Te quedan {time} de tiempo para hoy."),str(f,"hudTitle","TIEMPO DE DUNGEON"),AtomicJson.GSON.fromJson(str(f,"worldTitles","{}"),new com.google.gson.reflect.TypeToken<Map<String,String>>(){}.getType())));notice="Límites diarios guardados";
            }else if(session.type.equals("mob")){
                if(activeUses(id))throw new IllegalArgumentException("Finaliza o cancela el encuentro que usa este mob");
                String chosen=str(f,"id",id);if(!id.isEmpty() && !id.equals(chosen) || id.isEmpty() && store.data().mobs().containsKey(chosen))throw new IllegalArgumentException("ID existente o cambiado");
                var old=store.data().mobs().get(chosen);var effects=new ArrayList<Effect>();String text=str(f,"effects","");if(!text.isBlank())for(String part:text.split(";")){var bits=part.split(",");if(bits.length!=3)throw new IllegalArgumentException("Efecto: minecraft:speed,0,600");effects.add(new Effect(bits[0].trim(),Integer.parseInt(bits[1].trim()),Integer.parseInt(bits[2].trim())));}
                var mob=new MobSpec(chosen,str(f,"name","Guardián"),str(f,"entity","minecraft:zombie"),dec(f,"health",40),dec(f,"damage",6),dec(f,"armor",4),dec(f,"toughness",0),dec(f,"knockback",0),effects,old==null?Map.of():old.equipment(),str(f,"loot",""),Boolean.parseBoolean(str(f,"boss","false")));
                if(operation.equals("equip")){var held=player.getMainHandItem().copy();if(held.isEmpty())throw new IllegalArgumentException("Sostén un objeto");held.setCount(1);mob=mob.equip(str(f,"slot","mainhand"),held.save(player.registryAccess()).toString());}
                validateMob(mob,player.serverLevel());store.put(mob);id=chosen;
                if(operation.equals("preview")){var preview=spawnMob(player.serverLevel(),mob,here(player),UUID.randomUUID());preview.setCustomName(Component.literal("Vista previa · "+mob.name()));preview.setNoAi(true);preview.setInvulnerable(true);preview.getPersistentData().putBoolean("ZianManagerPreview",true);previews.put(preview.getUUID(),preview);player.serverLevel().addFreshEntity(preview);notice="Vista previa inmóvil por 20 segundos; sin loot";}
            }else if(session.type.equals("loot") && operation.equals("undo")){
                var who=NickRuntime.actor(player.createCommandSourceStack());
                try{
                    var pending=lootChanges.pending();
                    if(pending.isEmpty())notice="No hay ningún cambio de recompensas que deshacer.";
                    else if(!QuestAdmin.confirmed(who.uuid(),"loot-undo",pending.get().file()))notice="Esto deshace el último cambio de recompensas. Pulsa Deshacer otra vez en 30 segundos para confirmar · Cambio a deshacer: "+pending.get().table()+" ("+pending.get().by()+")";
                    else{String undone=lootChanges.undo(who.uuid(),who.name(),pending.get().file());ZianManager.LOGGER.info("[ZIAN-AUDIT] module=loot admin={}({}) op=undo table={} result={}",who.name(),who.uuid(),undone,undone==null?"NOTHING":"DONE");
                        if(undone==null)notice="No hay ningún cambio de recompensas que deshacer.";else if(!store.data().loot().containsKey(undone)){request(player,"lootlist","");return;}else{id=undone;notice="Último cambio de recompensas deshecho.";}}
                }catch(Exception error){lootFailed(who,"undo",id,error);throw error;}
            }else if(session.type.equals("loot")){
                String chosen=str(f,"id",id);if(!id.isEmpty() && !id.equals(chosen) || id.isEmpty() && store.data().loot().containsKey(chosen))throw new IllegalArgumentException("ID existente o cambiado");
                var old=store.data().loot().get(chosen);var entries=new ArrayList<>(old==null?List.<LootEntry>of():old.entries());String table=str(f,"table",old==null?"minecraft:chests/simple_dungeon":old.table());
                if(operation.equals("add")){var held=player.getMainHandItem().copy();if(ManagerEquipment.retired(held.getItem()))throw new IllegalArgumentException("Este objeto fue retirado del catálogo.");if(held.isEmpty())throw new IllegalArgumentException("Sostén un objeto");int max=num(f,"max",held.getCount());if(max>held.getMaxStackSize())throw new IllegalArgumentException("Cantidad supera el stack máximo");held.setCount(1);entries.add(new LootEntry(held.save(player.registryAccess()).toString(),num(f,"weight",10),num(f,"min",1),max));table="";}
                if(operation.equals("remove_entry")){int index=num(f,"entry",0);if(index<0 || index>=entries.size())throw new IllegalArgumentException("Índice incorrecto");entries.remove(index);}
                if(operation.equals("edit_entry")){int index=num(f,"entry",0);if(index<0 || index>=entries.size())throw new IllegalArgumentException("Índice incorrecto");var before=entries.get(index);int max=num(f,"max",1);if(max>LootService.item(player,before.item()).getMaxStackSize())throw new IllegalArgumentException("Cantidad fuera de límite");entries.set(index,new LootEntry(before.item(),num(f,"weight",10),num(f,"min",1),max));}
                var spec=new LootSpec(chosen,"CHEST",num(f,"rolls",2),entries,table,Boolean.parseBoolean(str(f,"independent","false")));var who=NickRuntime.actor(player.createCommandSourceStack());try{lootChanges.save(who.uuid(),who.name(),spec,operation);}catch(Exception error){lootFailed(who,operation,chosen,error);throw error;}ZianManager.LOGGER.info("[ZIAN-AUDIT] module=loot admin={}({}) op={} table={} result=DONE",who.name(),who.uuid(),operation,chosen);id=chosen;
            }else if(session.type.equals("zone")){
                String chosen=str(f,"id",id);if(!id.isEmpty() && !id.equals(chosen) || id.isEmpty() && store.data().zones().containsKey(chosen))throw new IllegalArgumentException("ID existente o cambiado");
                var current=ledger.get(chosen);
                var old=store.data().zones().get(chosen);Point first=old==null?null:old.first(),second=old==null?null:old.second();var points=new ArrayList<>(old==null?List.<Point>of():old.points());
                Point center=old==null?null:old.center();int radiusX=num(f,"radiusX",3),radiusZ=num(f,"radiusZ",3),above=num(f,"above",6),below=num(f,"below",0);
                if(operation.equals("center") && center==null){var pos=player.blockPosition().below();center=new Point(pos.getX(),pos.getY(),pos.getZ(),0);}
                if(operation.equals("resize") && center==null){if(first==null || second==null)throw new IllegalArgumentException("Pulsa Crear zona de dungeon desde su centro");center=new Point(Math.floor((first.x()+second.x())/2),Math.floor(Math.min(first.y(),second.y())),Math.floor((first.z()+second.z())/2),0);}
                if(operation.equals("center") || operation.equals("resize") || operation.equals("apply_zone") && center!=null){var bounds=CenteredZone.bounds(center,radiusX,radiusZ,above,below);first=bounds.first();second=bounds.second();}
                else if(center!=null){radiusX=old.radiusX();radiusZ=old.radiusZ();above=old.above();below=old.below();}
                if(operation.equals("point"))points.add(here(player));if(operation.equals("clear_points"))points.clear();
                var team=Arrays.stream(str(f,"team","").split(",")).map(String::trim).filter(s->!s.isEmpty()).toList();for(String mob:team)if(!store.data().mobs().containsKey(mob))throw new IllegalArgumentException("Mob inexistente: "+mob);
                if(!str(f,"completionLoot","").isEmpty() && !store.data().loot().containsKey(str(f,"completionLoot","")))throw new IllegalArgumentException("Loot de finalización inexistente");
                var zone=new ZoneSpec(chosen,old==null?dimension(player):old.dimension(),first,second,points,team,num(f,"waves",1),num(f,"pauseSeconds",5),num(f,"respawnSeconds",600),str(f,"completionLoot",""),Boolean.parseBoolean(str(f,"enabled","false")),center,center==null?0:radiusX,center==null?0:radiusZ,center==null?0:above,center==null?0:below,str(f,"name",old==null?chosen:old.name()));
                if(current!=null && (current.phase()==Phase.ACTIVE || current.phase()==Phase.WAITING) && !operation.equals("cancel") && !operation.equals("apply_zone") && (operation.equals("test") || !zone.team().equals(old.team()) || zone.waves()!=old.waves() || !Objects.equals(zone.first(),old.first()) || !Objects.equals(zone.second(),old.second())))throw new IllegalArgumentException("Usa Aplicar y reiniciar para cambiar mobs, oleadas o tamaño durante un encuentro");
                store.put(zone);id=chosen;if(operation.equals("apply_zone")){applyZone(chosen);notice="Cambios aplicados; encuentro reiniciado sin recompensas";}else if(old!=null && current!=null)ledger.updateWait(chosen,old.pauseSeconds(),zone.pauseSeconds(),old.respawnSeconds(),zone.respawnSeconds());if(!zone.enabled() || operation.equals("cancel"))cancel(chosen);if(operation.equals("test")){if(!zone.enabled())throw new IllegalArgumentException("Habilita la zona y selecciona sus mobs");begin(zone,Set.of(player.getUUID()),1,UUID.randomUUID());}
            }else if(session.type.equals("chest")){
                if(session.pos==null || player.distanceToSqr(Vec3(session.pos))>64 || !ManagerBlocks.isChest(player.serverLevel().getBlockState(session.pos)))throw new IllegalArgumentException("Acércate al cofre y usa Shift + clic derecho");
                String preset=str(f,"loot","");if(!store.data().loot().containsKey(preset))throw new IllegalArgumentException("Loot inexistente");UUID uuid=id.isEmpty()?UUID.randomUUID():UUID.fromString(id);store.put(new ChestSpec(uuid,dimension(player),session.pos.getX(),session.pos.getY(),session.pos.getZ(),preset,Boolean.parseBoolean(str(f,"noCooldown","false")) && !ManagerBlocks.keyFor(BuiltInRegistries.BLOCK.getKey(player.serverLevel().getBlockState(session.pos).getBlock()).toString()).isEmpty()?0:num(f,"minutes",10),BuiltInRegistries.BLOCK.getKey(player.serverLevel().getBlockState(session.pos).getBlock()).toString(),player.serverLevel().getBlockState(session.pos).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING).getName()));id=uuid.toString();
            }else if(session.type.equals("npc")){
                UUID uuid=id.isEmpty()?UUID.randomUUID():UUID.fromString(id);var old=store.data().npcs().get(uuid);Point point=old==null || operation.equals("move")?here(player):old.point();var npc=new NpcSpec(uuid,old==null?dimension(player):old.dimension(),point,str(f,"name","Guía"),str(f,"text","Bienvenido"),str(f,"skin","heraldo_real"),str(f,"button","Continuar"),str(f,"command",""),num(f,"cooldownSeconds",60),Arrays.asList(AtomicJson.GSON.fromJson(str(f,"extraActions","[]"),NpcButton[].class)));SkinRuntime.checkAssignable(old,npc);if(NpcSpec.commandsChanged(old,npc) && !ManagerPermissions.allowsNpcCommands(player.createCommandSourceStack()))throw new IllegalArgumentException("Guardar comandos de NPC requiere OP nivel 4 y el permiso zianmanager.admin.npc-commands");store.put(npc);id=uuid.toString();placeNpc(npc);if(operation.equals("reset_npc_actions")){npcCommands.reset(uuid);notice="Usos del NPC restablecidos por el administrador";}
            }
            ZianManager.LOGGER.info("[ZIAN-MANAGER] admin={} type={} id={} action={}",player.getUUID(),session.type,id,action.operation());view(player,session.type,id,session.pos,notice);
        }catch(Exception error){player.sendSystemMessage(com.ianblk.zianmanager.Messages.format(Messages.error(error,"zianmanager.error.apply_failed","No se pudo aplicar")));if(admin(player))try{view(player,session.type,id,session.pos,error.getMessage());}catch(Exception ignored){}}
    }
    private static net.minecraft.world.phys.Vec3 Vec3(BlockPos pos){return net.minecraft.world.phys.Vec3.atCenterOf(pos);}
    private boolean activeUses(String template){return !template.isEmpty() && ledger.all().stream().anyMatch(r->(r.phase()==Phase.ACTIVE || r.phase()==Phase.WAITING) && store.data().zones().get(r.zone())!=null && store.data().zones().get(r.zone()).team().contains(template));}
    public void validateMob(MobSpec spec,ServerLevel level){if(!BuiltInRegistries.ENTITY_TYPE.containsKey(ResourceLocation.parse(spec.entity())))throw new IllegalArgumentException("Entidad no instalada: "+spec.entity());if(!spec.loot().isEmpty() && !store.data().loot().containsKey(spec.loot()))throw new IllegalArgumentException("Loot inexistente: "+spec.loot());var entity=BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse(spec.entity())).create(level);if(!(entity instanceof Mob))throw new IllegalArgumentException("La entidad no es un mob compatible");for(var effect:spec.effects())if(BuiltInRegistries.MOB_EFFECT.getHolder(ResourceLocation.parse(effect.id())).isEmpty())throw new IllegalArgumentException("Efecto inexistente: "+effect.id());}
    public Mob spawnMob(ServerLevel level,MobSpec spec,Point pos,UUID uuid){
        if(!BuiltInRegistries.ENTITY_TYPE.containsKey(ResourceLocation.parse(spec.entity())))throw new IllegalArgumentException("Entidad no instalada: "+spec.entity());
        var entity=BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse(spec.entity())).create(level);if(!(entity instanceof Mob mob))throw new IllegalArgumentException("Entidad no compatible");
        mob.setUUID(uuid);mob.moveTo(pos.x(),pos.y(),pos.z(),pos.yaw(),0);net.neoforged.neoforge.event.EventHooks.finalizeMobSpawn(mob,level,level.getCurrentDifficultyAt(mob.blockPosition()),MobSpawnType.TRIGGERED,null);if(mob.isSpawnCancelled())throw new IllegalArgumentException("Otro mod canceló la aparición");mob.setCustomName(Component.literal(spec.name()));mob.setCustomNameVisible(true);mob.setPersistenceRequired();
        attribute(mob,Attributes.MAX_HEALTH,spec.health());attribute(mob,Attributes.ATTACK_DAMAGE,spec.damage());attribute(mob,Attributes.ARMOR,spec.armor());attribute(mob,Attributes.ARMOR_TOUGHNESS,spec.toughness());attribute(mob,Attributes.KNOCKBACK_RESISTANCE,spec.knockback());mob.setHealth(mob.getMaxHealth());
        spec.equipment().forEach((slot,item)->{var stack=ItemStack.parseOptional(server.registryAccess(),parseTag(item));mob.setItemSlot(EquipmentSlot.byName(slot),stack);mob.setDropChance(EquipmentSlot.byName(slot),0);});
        for(var effect:spec.effects())mob.addEffect(new MobEffectInstance(BuiltInRegistries.MOB_EFFECT.getHolder(ResourceLocation.parse(effect.id())).orElseThrow(),effect.seconds()*20,effect.amplifier()));
        return mob;
    }
    private static CompoundTag parseTag(String item){try{return net.minecraft.nbt.TagParser.parseTag(item);}catch(Exception error){throw new IllegalArgumentException("Equipo ilegible",error);}}
    private static void attribute(Mob mob,Holder<Attribute> attribute,double value){var instance=mob.getAttribute(attribute);if(instance!=null)instance.setBaseValue(value);}
    private static void lootFailed(com.ianblk.zianmanager.nick.NickService.Actor who,String op,String table,Exception error){ZianManager.LOGGER.error("[ZIAN-AUDIT] module=loot admin={}({}) op={} table={} result=FAILED reason={}",who.name(),who.uuid(),op,table,error.getMessage(),error);}
    public void cancel(String id) throws Exception{var zone=store.data().zones().get(id);if(zone!=null && zone.enabled())store.put(new ZoneSpec(zone.id(),zone.dimension(),zone.first(),zone.second(),zone.points(),zone.team(),zone.waves(),zone.pauseSeconds(),zone.respawnSeconds(),zone.completionLoot(),false,zone.center(),zone.radiusX(),zone.radiusZ(),zone.above(),zone.below(),zone.name()));var run=ledger.get(id);if(run==null)return;ledger.put(new Run(run.uuid(),id,run.wave(),Phase.CANCELLED,0,run.spawns(),run.players(),run.baseMobs(),run.scaledPlayers()));for(var level:server.getAllLevels())for(var slot:run.spawns()){var entity=level.getEntity(slot.uuid());if(entity!=null)entity.discard();}}
    public void applyZone(String id)throws Exception{ready();var zone=store.data().zones().get(id);if(zone==null)throw new IllegalArgumentException("Dungeon inexistente");var run=ledger.get(id);if(run!=null){ledger.put(new Run(run.uuid(),id,run.wave(),Phase.CANCELLED,0,run.spawns(),run.players(),run.baseMobs(),run.scaledPlayers()));for(var level:server.getAllLevels())for(var slot:run.spawns()){var entity=level.getEntity(slot.uuid());if(entity!=null)entity.discard();missing.remove(slot.uuid());}}spawnRetry.remove(id);holograms.update(server,store,ledger,System.currentTimeMillis());}
    private record Prepared(Spawn slot,Mob mob){}
    private final Map<String,Long> spawnRetry=new HashMap<>();
    private void begin(ZoneSpec zone,Set<UUID> players,int wave,UUID runId)throws Exception{
        int base=1+server.overworld().random.nextInt(3),count=ZonePopulation.target(base,Math.max(1,players.size()));var prepared=prepare(zone,runId,count,List.of());if(prepared.isEmpty())throw new IllegalArgumentException("No hay suelo ni espacio libre para los mobs dentro de la zona");
        ledger.put(new Run(runId,zone.id(),wave,Phase.ACTIVE,0,prepared.stream().map(Prepared::slot).toList(),players,base,Math.max(1,players.size())));addPrepared(zone,runId,wave,prepared);spawnRetry.remove(zone.id());
    }
    private List<Prepared> prepare(ZoneSpec zone,UUID runId,int count,List<Spawn> current){
        var level=level(zone.dimension());if(level==null)throw new IllegalArgumentException("Dimensión no disponible");var result=new ArrayList<Prepared>();var occupied=new ArrayList<net.minecraft.world.phys.AABB>();for(var slot:current)if(!slot.defeated()){var entity=level.getEntity(slot.uuid());if(entity!=null)occupied.add(entity.getBoundingBox().inflate(0.2));}
        int minX=(int)Math.floor(Math.min(zone.first().x(),zone.second().x())),maxX=(int)Math.floor(Math.max(zone.first().x(),zone.second().x())),minZ=(int)Math.floor(Math.min(zone.first().z(),zone.second().z())),maxZ=(int)Math.floor(Math.max(zone.first().z(),zone.second().z())),minY=(int)Math.floor(Math.min(zone.first().y(),zone.second().y())),maxY=(int)Math.floor(Math.max(zone.first().y(),zone.second().y()))+1;int preferred=zone.center()!=null?(int)zone.center().y()+1:minY+1;
        for(int n=0;n<count;n++){String template=zone.team().get(level.random.nextInt(zone.team().size()));var spec=store.data().mobs().get(template);var type=BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse(spec.entity()));if(!(type.create(level) instanceof Mob probe))continue;Point chosen=null;
            for(int attempt=0;attempt<160 && chosen==null;attempt++){int x=minX+level.random.nextInt(maxX-minX+1),z=minZ+level.random.nextInt(maxZ-minZ+1);if(!level.getChunkSource().hasChunk(x>>4,z>>4))continue;for(int step=0;step<2*(maxY-minY+2);step++){int y=preferred+(step==0?0:(step%2==1?1:-1)*((step+1)/2));if(y<minY || y>maxY)continue;var at=new BlockPos(x,y,z);var floor=level.getBlockState(at.below());if(!floor.isFaceSturdy(level,at.below(),Direction.UP) || floor.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK) || floor.is(net.minecraft.world.level.block.Blocks.CACTUS) || floor.is(net.minecraft.world.level.block.Blocks.CAMPFIRE) || !level.getFluidState(at).isEmpty())continue;double px=x+0.5,pz=z+0.5;if(!zone.contains(zone.dimension(),px,y,pz))continue;probe.moveTo(px,y,pz,0,0);var box=probe.getBoundingBox();if(!zone.contains(zone.dimension(),box.minX,box.minY,box.minZ) || !zone.contains(zone.dimension(),box.maxX-0.0001,box.maxY-0.0001,box.maxZ-0.0001) || !level.noCollision(probe) || !level.getWorldBorder().isWithinBounds(box) || occupied.stream().anyMatch(b->b.intersects(box.inflate(0.2))) || level.players().stream().anyMatch(p->p.getBoundingBox().intersects(box.inflate(0.5))))continue;chosen=new Point(px,y,pz,level.random.nextInt(360));break;}}
            if(chosen==null)continue;UUID uuid=UUID.randomUUID();var mob=spawnMob(level,spec,chosen,uuid);if(!level.noCollision(mob) || occupied.stream().anyMatch(box->box.intersects(mob.getBoundingBox().inflate(0.2))))continue;mob.getPersistentData().putString("ZianManagerRun",runId.toString());mob.getPersistentData().putString("ZianManagerZone",zone.id());occupied.add(mob.getBoundingBox().inflate(0.2));result.add(new Prepared(new Spawn(uuid,template,chosen,false),mob));
        }return result;
    }
    private void addPrepared(ZoneSpec zone,UUID runId,int wave,List<Prepared> prepared){for(var entry:prepared)if(!level(zone.dimension()).addFreshEntity(entry.mob()))throw new IllegalStateException("Aparición rechazada; el encuentro requiere revisión");ZianManager.LOGGER.info("[ZIAN-MANAGER] zone={} run={} wave={} added={}",zone.id(),runId,wave,prepared.size());}
    private Run grow(ZoneSpec zone,Run run,Set<UUID> players)throws Exception{
        if(run.baseMobs()<1 || players.size()<=run.scaledPlayers())return run;int count=Math.max(0,ZonePopulation.target(run.baseMobs(),players.size())-run.spawns().size());var prepared=count==0?List.<Prepared>of():prepare(zone,run.uuid(),count,run.spawns());var slots=new ArrayList<>(run.spawns());prepared.forEach(p->slots.add(p.slot()));var participants=new LinkedHashSet<>(run.players());participants.addAll(players);var next=new Run(run.uuid(),run.zone(),run.wave(),run.phase(),run.readyAt(),slots,participants,run.baseMobs(),players.size());ledger.put(next);if(!prepared.isEmpty())addPrepared(zone,run.uuid(),run.wave(),prepared);return next;
    }
    private void drops(LivingDropsEvent event){
        if(event.getEntity().getPersistentData().getBoolean("ZianManagerPreview")){event.getDrops().clear();event.setCanceled(true);return;}
        if(ledger==null)return;var tag=event.getEntity().getPersistentData();if(!tag.contains("ZianManagerRun"))return;
        var run=ledger.get(tag.getString("ZianManagerZone"));if(run==null || !run.uuid().toString().equals(tag.getString("ZianManagerRun")))return;
        var slot=run.spawns().stream().filter(s->s.uuid().equals(event.getEntity().getUUID())).findFirst().orElse(null);
        if(slot!=null && !store.data().mobs().get(slot.template()).loot().isEmpty()){event.getDrops().clear();event.setCanceled(true);}
    }
    private void died(Death death){
        var mob=death.mob();if(mob.isAlive())return;var tag=mob.getPersistentData();
        try{String zoneId=tag.getString("ZianManagerZone");var zone=store.data().zones().get(zoneId);var run=ledger.get(zoneId);if(zone==null || run==null || !run.uuid().toString().equals(tag.getString("ZianManagerRun")))return;
            var slot=run.spawns().stream().filter(s->s.uuid().equals(mob.getUUID())).findFirst().orElse(null);if(slot==null || slot.defeated())return;
            var spec=store.data().mobs().get(slot.template());
            if(!ledger.defeated(zoneId,run.uuid(),mob.getUUID(),zone.waves(),zone.pauseSeconds(),zone.respawnSeconds(),System.currentTimeMillis()))return;
            if(death.source().getEntity() instanceof ServerPlayer player && !spec.loot().isEmpty())loot.grant(player,"mob."+mob.getUUID(),spec.loot(),0,mob.blockPosition());
            if(ledger.get(zoneId).phase()==Phase.COMPLETE && !zone.completionLoot().isEmpty())for(UUID uuid:run.players()){
                var player=server.getPlayerList().getPlayer(uuid);if(player!=null && zone.contains(dimension(player),player.getX(),player.getY(),player.getZ()))try{loot.grant(player,"zone."+run.uuid(),zone.completionLoot(),0,mob.blockPosition());}catch(Exception error){ZianManager.LOGGER.error("Zone completion reward failed zone={} run={} player={}; the claim stays journaled for review",zoneId,run.uuid(),uuid,error);OpAlerts.zoneReward();}
            }
        }catch(Exception error){ZianManager.LOGGER.error("Encounter death/reward needs review",error);}
    }
    public void openDialogue(ServerPlayer player,NpcSpec npc){
        if(!ManagerPermissions.allows(player.createCommandSourceStack(),"npc",false)){player.sendSystemMessage(com.ianblk.zianmanager.Messages.format(Component.translatableWithFallback("zianmanager.npc.no_permission","No tienes permiso para hablar con este NPC.")));return;}
        UUID token=UUID.randomUUID();sessions.put(player.getUUID(),new Session(token,"dialogue",npc.uuid().toString(),System.currentTimeMillis()+300000,null));
        var out=new JsonObject();out.addProperty("type","dialogue");out.addProperty("token",token.toString());out.addProperty("title",npc.name());out.addProperty("text",npc.text().replace("\\n","\n"));out.addProperty("button",npc.button());var actions=new JsonArray();if(!npc.command().isBlank()){var a=new JsonObject();a.addProperty("id","main");a.addProperty("label",npc.button());actions.add(a);}for(var button:npc.extraActions()){var a=new JsonObject();a.addProperty("id",button.id());a.addProperty("label",button.label());actions.add(a);}if(NpcTrading.get().has(npc.uuid())&&NpcTrading.allowed(player)){var trade=new JsonObject();trade.addProperty("id","trade");trade.addProperty("label","Comerciar");trade.addProperty("trade",true);actions.add(trade);}QuestRuntime.dialogue(player,npc.uuid().toString(),out,actions);out.add("actions",actions);out.addProperty("available",!actions.isEmpty());ManagerNetwork.send(player,out.toString());
    }
    private void placeNpc(NpcSpec npc){var level=level(npc.dimension());if(level==null || !level.getChunkSource().hasChunk(((int)npc.point().x())>>4,((int)npc.point().z())>>4))return;var entity=level.getEntity(npc.uuid());
        if(entity!=null && !(entity instanceof ManagerNpcs.DialogueNpc)){entity.discard();entity=null;}
        if(entity==null){var mob=ManagerNpcs.NPC.get().create(level);if(mob==null)return;mob.setUUID(npc.uuid());mob.getPersistentData().putBoolean("ZianManagerNpc",true);entity=mob;entity.moveTo(npc.point().x(),npc.point().y(),npc.point().z(),npc.point().yaw(),0);level.addFreshEntity(entity);}
        ((ManagerNpcs.DialogueNpc)entity).skin(npc.skin());entity.setCustomName(Component.literal(npc.name()));entity.setCustomNameVisible(true);entity.teleportTo(npc.point().x(),npc.point().y(),npc.point().z());entity.setYRot(npc.point().yaw());if(entity instanceof LivingEntity living){living.setYHeadRot(npc.point().yaw());living.setYBodyRot(npc.point().yaw());}
    }
    private void tick(ServerTickEvent.Post event){
        if(event.getServer()!=server || store==null)return;for(var death:List.copyOf(deaths.values()))died(death);deaths.clear();loot.tick();if(++ticks%20!=0)return;long now=System.currentTimeMillis();sessions.values().removeIf(s->s.until<now);
        step("world-time",()->{worldTime.tick();keyUseGate.expire(server.getTickCount());holograms.update(server,store,ledger,now);});
        step("previews",()->{
            previews.entrySet().removeIf(e->{if(e.getValue().tickCount>400 || e.getValue().isRemoved()){e.getValue().discard();return true;}return false;});
        });step("chests",()->{
            for(var chest:store.data().chests().values()){var level=level(chest.dimension());var pos=new BlockPos(chest.x(),chest.y(),chest.z());if(level!=null && level.getChunkSource().hasChunk(pos.getX()>>4,pos.getZ()>>4) && !level.getBlockState(pos).is(ManagerBlocks.chestState(chest.block()).getBlock()))level.setBlockAndUpdate(pos,ManagerBlocks.chestState(chest.block()).setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING,net.minecraft.core.Direction.byName(chest.facing())));}
        });step("npcs",()->{
            if(ticks%100==0)store.data().npcs().values().forEach(this::placeNpc);
        });step("zones",()->{
            for(var zone:store.data().zones().values()){
                if(!zone.enabled())continue;Set<UUID> players=new LinkedHashSet<>();for(var player:server.getPlayerList().getPlayers())if(!player.isSpectator() && !player.isCreative() && worldTime.allowed(player) && zone.contains(dimension(player),player.getX(),player.getY(),player.getZ()))players.add(player.getUUID());if(players.isEmpty())continue;
                var run=ledger.get(zone.id());if(run==null || run.phase()==Phase.COMPLETE || run.phase()==Phase.CANCELLED)continue; // Legacy in-flight encounters may finish; new combat starts only in Zian Mobs.
                if(run.phase()==Phase.WAITING && now>=run.readyAt()){if(now>=spawnRetry.getOrDefault(zone.id(),0L))try{begin(zone,players,run.wave()+1,run.uuid());}catch(Exception error){spawnRetry.put(zone.id(),now+10000);ZianManager.LOGGER.warn("Zone {} next wave waiting: {}",zone.id(),error.getMessage());}continue;}
                if(run.phase()!=Phase.ACTIVE)continue;run=grow(zone,run,players);var participants=new LinkedHashSet<>(run.players());participants.addAll(players);if(!participants.equals(run.players())){ledger.put(new Run(run.uuid(),run.zone(),run.wave(),run.phase(),run.readyAt(),run.spawns(),participants,run.baseMobs(),run.scaledPlayers()));run=ledger.get(zone.id());}
                var level=level(zone.dimension());for(var slot:run.spawns())if(!slot.defeated()){
                    var entity=level.getEntity(slot.uuid());var point=slot.point();BlockPos pos=BlockPos.containing(point.x(),point.y(),point.z());
                    if(entity==null && level.getChunkSource().hasChunk(pos.getX()>>4,pos.getZ()>>4)){
                        int count=missing.merge(slot.uuid(),1,Integer::sum);if(count>=5){ledger.put(new Run(run.uuid(),run.zone(),run.wave(),Phase.REVIEW,0,run.spawns(),run.players(),run.baseMobs(),run.scaledPlayers()));ZianManager.LOGGER.warn("Encounter {} paused: mob {} missing; cancel explicitly to reset",zone.id(),slot.uuid());}
                    }else if(entity!=null){missing.remove(slot.uuid());if(!zone.contains(zone.dimension(),entity.getX(),entity.getY(),entity.getZ()))entity.teleportTo(point.x(),point.y(),point.z());var spec=store.data().mobs().get(slot.template());if(spec.boss() && entity instanceof LivingEntity living){var bar=bars.computeIfAbsent(slot.uuid(),uuid->new ServerBossEvent(Component.literal(spec.name()),BossEvent.BossBarColor.YELLOW,BossEvent.BossBarOverlay.PROGRESS));bar.setProgress(living.getHealth()/living.getMaxHealth());bar.removeAllPlayers();for(UUID uuid:players){var player=server.getPlayerList().getPlayer(uuid);if(player!=null)bar.addPlayer(player);}}}
                }
            }
        });step("bars",()->{
            bars.entrySet().removeIf(e->{boolean live=false;for(var level:server.getAllLevels())if(level.getEntity(e.getKey()) instanceof LivingEntity entity && entity.isAlive())live=true;if(!live)e.getValue().removeAllPlayers();return !live;});
        });
    }
    private interface Part{void run()throws Exception;}
    private final Map<String,Long> logGate=new HashMap<>();
    /** One failing subsystem must not stop the others, and a persistent failure is logged at most once a minute. */
    private void step(String name,Part part){try{part.run();}catch(Exception error){long at=System.currentTimeMillis();if(at>=logGate.getOrDefault(name,0L)){logGate.put(name,at+60000);ZianManager.LOGGER.error("Tick step '{}' failed (logged at most once a minute); no automatic reward retry",name,error);}}}
}
