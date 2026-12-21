package com.ianblk.zianmanager;
import com.ianblk.zianmanager.nick.NickService;
import com.ianblk.zianmanager.streamer.*;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

/** Smoke opt-in (ZIANMANAGER_STREAMER_SMOKE=true; sin la variable no hace nada): vincula a un jugador falso por código, acumula tiempo hasta un drop, lo encola con el jugador desconectado, reinicia el modelo desde disco y comprueba que la cola sigue ahí. Usa carpetas propias y una plataforma falsa; nunca llama a Twitch. */
public final class StreamerSmoke{
 private boolean done;
 public StreamerSmoke(){if(!StreamerRuntime.smoke())return;NeoForge.EVENT_BUS.addListener(this::tick);}
 private static void wipe(Path dir)throws java.io.IOException{if(!Files.exists(dir))return;try(var walk=Files.walk(dir)){for(var p:walk.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
 private static void check(boolean ok,String what){if(!ok)throw new IllegalStateException(what);}
 private void tick(ServerTickEvent.Post event){
  if(done||StreamerRuntime.model()==null)return;done=true;var server=event.getServer();
  try{
   var config=FMLPaths.CONFIGDIR.get().resolve("zianmanager/streamer-smoke");var data=server.getWorldPath(LevelResource.ROOT).resolve("data/zianmanager/streamer-smoke");wipe(config);wipe(data);
   var clock=new AtomicLong(1_000_000);var admin=new NickService.Actor(new UUID(0,0),"StreamerSmoke");var env=StreamerRuntime.env();
   var m=new StreamerModel(config.resolve("streamer.json"),data,config.resolve("backups"),config.resolve("changes.jsonl"),clock::incrementAndGet);
   m.save(admin,m.config().withDrops(List.of(StreamerConfig.Drop.item("d1",1,"minecraft:diamond",2))).with(true,1,true,true),env,false,"smoke");
   var player=UUID.nameUUIDFromBytes("zian-streamer-smoke".getBytes());check(server.getPlayerList().getPlayer(player)==null,"el jugador falso no debe estar conectado");
   var fake=new FakeStreamPlatform();fake.setLive("zianblk");fake.setChatters("zianblk",new StreamPlatform.Chatter("111","smokeviewer"));
   fake.listen(msg->{try{m.onChat("twitch",msg);}catch(Exception error){throw new IllegalStateException(error);}},red->{});
   fake.say("zianblk","111","smokeviewer","!zian "+m.issueCode(player));
   check(m.links().get(player)!=null&&m.links().get(player).accountId().equals("111"),"el código no vinculó al jugador");
   long t=10_000_000;StreamerModel.PollOutcome out=null;
   for(int i=0;i<2;i++){var channels=m.channels("twitch");var live=fake.live(channels);var chat=new HashMap<String,List<StreamPlatform.Chatter>>();for(var c:channels)if(live.contains(c.login()))chat.put(c.login(),fake.chatters(c));out=m.onPoll(new StreamerModel.Sample(live,chat),"twitch",t+i*StreamerModel.POLL_MS);}
   check(out.queued().contains(player),"el tiempo no llegó a un drop");check(m.pending().size(player)==1,"el drop no está en la cola");
   var again=new StreamerModel(config.resolve("streamer.json"),data,config.resolve("backups"),config.resolve("changes.jsonl"),clock::incrementAndGet);
   check(again.pending().size(player)==1&&again.pending().get(player).get(0).item().equals("minecraft:diamond"),"la cola no sobrevivió al reinicio");
   check(again.links().get(player)!=null,"el vínculo no sobrevivió al reinicio");
   check(again.pending().pop(player)!=null&&new StreamerModel(config.resolve("streamer.json"),data,config.resolve("backups"),config.resolve("changes.jsonl"),clock::incrementAndGet).pending().size(player)==0,"la cola no se guardó sin el drop");
   wipe(config);wipe(data);
   ZianManager.LOGGER.info("Zian Manager streamer smoke passed: code linking, watch time to a drop, queue for an offline player and restart from disk");
  }catch(Exception error){ZianManager.LOGGER.error("Zian Manager streamer smoke FAILED",error);}
 }
}
