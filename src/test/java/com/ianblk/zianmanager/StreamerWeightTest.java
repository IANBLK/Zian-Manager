package com.ianblk.zianmanager;
import static org.junit.jupiter.api.Assertions.*;
import com.google.gson.JsonObject;
import com.ianblk.zianmanager.nick.*;
import com.ianblk.zianmanager.streamer.*;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
class StreamerWeightTest {
 @TempDir Path dir;
 final NickService.Actor admin=new NickService.Actor(UUID.randomUUID(),"Admin");final AtomicLong clock=new AtomicLong(1_000_000);
 final StreamerModel.Env env=new StreamerModel.Env(i->i.startsWith("minecraft:"),c->false);
 private StreamerModel model(){return new StreamerModel(dir.resolve("config/streamer.json"),dir.resolve("data"),dir.resolve("config/backups"),dir.resolve("config/changes.jsonl"),clock::incrementAndGet);}
 private JsonObject form(String id,String weight){var f=new JsonObject();f.addProperty("list","drops");f.addProperty("id",id);f.addProperty("weight",weight);return f;}
 @Test void serverAcceptsValidWeightAndRejectsZeroAndTooBig()throws Exception{
  var m=model();m.save(admin,m.config().withDrops(List.of(StreamerConfig.Drop.item("d1",5,"minecraft:diamond",2))),env,false,"crear");
  var ok=StreamerAdmin.change(m.config(),"weight",form("d1","1000"),false);m.save(admin,ok.getKey(),env,false,ok.getValue());
  assertEquals(1000,m.config().drops().get(0).weight());
  for(String bad:List.of("0","1001")){var c=StreamerAdmin.change(m.config(),"weight",form("d1",bad),false);assertThrows(NickException.class,()->m.save(admin,c.getKey(),env,false,c.getValue()),bad);}
  assertEquals(1000,m.config().drops().get(0).weight());
  assertThrows(NickException.class,()->StreamerAdmin.change(m.config(),"weight",form("nope","5"),false));
 }
 @Test void weightOfCommandDropNeedsOp4OnTheServer()throws Exception{
  var m=model();var cmdEnv=new StreamerModel.Env(i->true,c->true);
  m.save(admin,m.config().withDrops(List.of(StreamerConfig.Drop.command("c1",5,"give {player} minecraft:bread 1"))),cmdEnv,true,"crear");
  var e=assertThrows(NickException.class,()->StreamerAdmin.change(m.config(),"weight",form("c1","7"),false));assertEquals("zianmanager.streamer.err.need_op4",e.problem().key());
  var ok=StreamerAdmin.change(m.config(),"weight",form("c1","7"),true);m.save(admin,ok.getKey(),cmdEnv,true,ok.getValue());assertEquals(7,m.config().drops().get(0).weight());
 }
}
