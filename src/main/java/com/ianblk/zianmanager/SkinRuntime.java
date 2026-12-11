package com.ianblk.zianmanager;
import com.ianblk.zianmanager.core.Definitions.NpcSpec;
import com.ianblk.zianmanager.core.NpcSkins;
import com.ianblk.zianmanager.nick.*;
import com.ianblk.zianmanager.permission.ManagerPermissions;
import com.ianblk.zianmanager.skin.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Skins de NPC subidas por OP: carga al iniciar, reparto a los clientes (catálogo al entrar y PNG bajo demanda por id+hash) y descargas por enlace fuera del hilo principal. */
public final class SkinRuntime{
 public static final String PERMISSION="admin.skins";
 public static final int MAX_CATALOG=512;
 private static volatile SkinService service;private static volatile MinecraftServer server;
 private static final SkinFetch FETCH=new SkinFetch(HostGuard.SYSTEM);
 private static final ExecutorService DOWNLOADS=new ThreadPoolExecutor(2,2,30,TimeUnit.SECONDS,new ArrayBlockingQueue<>(8),r->{var t=new Thread(r,"zianmanager-skin-download");t.setDaemon(true);return t;});
 static{((ThreadPoolExecutor)DOWNLOADS).allowCoreThreadTimeOut(true);}
 private SkinRuntime(){}
 public static void register(){
  NeoForge.EVENT_BUS.addListener((ServerStartedEvent e)->start(e.getServer()));
  NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e)->{service=null;server=null;SkinAdmin.clearPending();});
  NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e)->{if(e.getEntity() instanceof ServerPlayer p)sendCatalog(p);});
  NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e)->{SkinAdmin.clearPending(e.getEntity().getUUID());LIMIT.forget(e.getEntity().getUUID());});
 }
 private static void start(MinecraftServer value){
  try{
   var config=FMLPaths.CONFIGDIR.get().resolve("zianmanager");
   var created=new SkinService(value.getWorldPath(LevelResource.ROOT).resolve("data/zianmanager/skins"),config.resolve("config-backups"),config.resolve("config-changes.jsonl"),System::currentTimeMillis);
   service=created;server=value;
   ZianManager.LOGGER.info("Zian Manager skins ready: {} custom skins",created.store().all().size());
  }catch(RuntimeException error){service=null;ZianManager.LOGGER.error("Zian Manager skins unavailable; files preserved",error);}
 }
 public static SkinService service(){return service;}
 static boolean isAdmin(ServerPlayer p){var s=p.createCommandSourceStack();return ManagerPermissions.allows(s,"admin",true)&&ManagerPermissions.allows(s,PERMISSION,true);}
 /** Cuántos NPC usan esa skin. */
 static int usage(String id){
  try{return (int)ManagerRuntime.get().store().data().npcs().values().stream().filter(n->n.skin().equals(id)).count();}catch(RuntimeException error){return 0;}
 }
 /** Al guardar un NPC: una skin propia nueva debe estar aprobada (una que ya tenía se conserva aunque se edite el resto). */
 static void checkAssignable(NpcSpec old,NpcSpec next){
  if(NpcSkins.ids().contains(next.skin())||old!=null&&old.skin().equals(next.skin()))return;
  var s=service;if(s==null)throw new IllegalArgumentException("Las skins no están disponibles; revisa el registro del servidor.");
  try{s.requireAssignable(next.skin());}catch(NickException error){throw new IllegalArgumentException(error.getMessage());}
 }
 /** Aprobadas para todos; los OP de skins ven también las pendientes (vista previa). */
 private static List<ManagerNetwork.SkinEntry> catalog(boolean admin){
  var s=service;if(s==null)return List.of();
  return s.store().all().values().stream().filter(e->admin||e.state()==SkinStore.State.APPROVED).sorted(Comparator.comparing(SkinStore.Entry::id)).limit(MAX_CATALOG)
   .map(e->new ManagerNetwork.SkinEntry(e.id(),e.name(),e.slim(),e.sha256(),e.state()==SkinStore.State.APPROVED)).toList();
 }
 static void sendCatalog(ServerPlayer p){ManagerNetwork.sendSkinCatalog(p,catalog(isAdmin(p)));}
 /** Tras aprobar, rechazar o cambiar el modelo, todos los clientes reciben el catálogo nuevo. */
 static void changed(){var srv=server;if(srv!=null)for(var p:srv.getPlayerList().getPlayers())sendCatalog(p);}
 /** El cliente pide la textura por id+hash: solo se envía si coincide con el índice y está aprobada (o quien pide es OP de skins). */
 private static final com.ianblk.zianmanager.skin.RequestLimiter LIMIT=new com.ianblk.zianmanager.skin.RequestLimiter();
 static void request(ServerPlayer p,String id,String sha){
  var s=service;if(s==null||id.length()>48||sha.length()!=64)return;
  if(!LIMIT.allow(p.getUUID(),System.currentTimeMillis()))return;
  var e=s.store().get(id);if(e==null||!e.sha256().equals(sha)||e.state()!=SkinStore.State.APPROVED&&!isAdmin(p))return;
  s.store().bytes(id).ifPresent(data->ManagerNetwork.sendSkinData(p,id,sha,data));
 }
 /** Subida por archivo: llega con los bytes del cliente del OP. */
 static void upload(ServerPlayer p,ManagerNetwork.SkinUpload v){
  if(!isAdmin(p)){ZianManager.LOGGER.warn("[ZIAN-AUDIT] module=skins op=upload admin={}({}) result=DENIED reason=no-permission",p.getGameProfile().getName(),p.getUUID());return;}
  var actor=NickRuntime.actor(p.createCommandSourceStack());
  SkinAdmin.notice(p,SkinAdmin.upload(actor,v.name(),v.slim(),v.data(),"file"));
  ManagerRuntime.get().view(p,"skins","",null,"");
 }
 /** Subida por enlace: la descarga corre en un hilo aparte y el resultado se aplica en el hilo del servidor. */
 static void link(NickService.Actor actor,String name,String url,boolean slim,Consumer<NickRuntime.Outcome> done){
  var srv=server;
  if(srv==null||service==null){done.accept(SkinAdmin.fail(NickProblem.of("zianmanager.skin.err.not_ready","Las skins no están disponibles; revisa el registro del servidor.")));return;}
  try{
   DOWNLOADS.execute(()->{
    NickRuntime.Outcome out;
    try{byte[] data=FETCH.fetch(url);out=null;srv.execute(()->done.accept(SkinAdmin.upload(actor,name,slim,data,"link")));}
    catch(NickException error){out=SkinAdmin.fail(error.problem());}
    catch(RuntimeException error){ZianManager.LOGGER.error("Skin download failed unexpectedly",error);out=SkinAdmin.fail(NickProblem.of("zianmanager.skin.err.download_failed","No se pudo descargar la skin (tiempo agotado o fallo de conexión). Inténtalo de nuevo o sube el archivo."));}
    if(out!=null){var result=out;SkinAdmin.audit(actor,"link","REJECTED",result.message().key());srv.execute(()->done.accept(result));}
   });
  }catch(RejectedExecutionException error){done.accept(SkinAdmin.fail(NickProblem.of("zianmanager.skin.err.busy","Hay demasiadas descargas en curso. Espera unos segundos y vuelve a intentarlo.")));}
 }
}
