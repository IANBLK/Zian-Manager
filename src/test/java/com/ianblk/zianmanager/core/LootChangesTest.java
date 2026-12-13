package com.ianblk.zianmanager.core;
import com.ianblk.zianmanager.core.Definitions.*;
import com.ianblk.zianmanager.nick.NickHistory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.jupiter.api.Assertions.*;
class LootChangesTest {
 @TempDir Path dir;
 final UUID admin=UUID.randomUUID();final AtomicLong clock=new AtomicLong(1_000);
 private LootSpec table(int weight){return new LootSpec("tabla","CHEST",2,List.of(new LootEntry("{id:\"minecraft:stick\"}",weight,1,1)),"");}
 private LootChanges changes(ManagerStore store){return new LootChanges(store,new NickHistory(dir.resolve("backups"),dir.resolve("changes.jsonl"),clock::incrementAndGet,"loot"));}
 @Test void saveBacksUpLogsAndUndoRestores()throws Exception{
  var store=new ManagerStore(dir.resolve("definitions.json"));var c=changes(store);
  c.save(admin,"RealName",table(5),"crear");c.save(admin,"RealName",table(9),"editar");
  assertEquals(9,store.data().loot().get("tabla").entries().get(0).weight());
  assertEquals("tabla",c.undo(admin,"RealName"));assertEquals(5,store.data().loot().get("tabla").entries().get(0).weight());
  assertEquals("tabla",c.undo(admin,"RealName"));assertFalse(store.data().loot().containsKey("tabla"));
  assertNull(c.undo(admin,"RealName"));
  var lines=Files.readAllLines(dir.resolve("changes.jsonl"));assertEquals(4,lines.size());
  assertTrue(lines.get(0).contains(admin.toString())&&lines.get(0).contains("RealName")&&lines.get(0).contains("tabla"));
 }
 @Test void rejectedChangeKeepsNoBackupAndKeepsTable()throws Exception{
  var store=new ManagerStore(dir.resolve("definitions.json"));var c=changes(store);c.save(admin,"A",table(5),"crear");
  var bad=new LootSpec("tabla","MOB",2,List.of(new LootEntry("x",50,1,1)),"",true);
  var chest=new ChestSpec(UUID.randomUUID(),"minecraft:overworld",0,0,0,"tabla",5);
  store.put(chest);
  assertThrows(IllegalArgumentException.class,()->c.save(admin,"A",bad,"mal"));
  assertEquals(5,store.data().loot().get("tabla").entries().get(0).weight());
  assertThrows(IllegalStateException.class,()->c.undo(admin,"A"));/* solo queda la copia de la creación y la tabla está en uso */
  store.remove("chest",chest.uuid().toString());
  assertEquals("tabla",c.undo(admin,"A"));assertNull(c.undo(admin,"A"));
 }
 @Test void keepsOnlyTenBackups()throws Exception{
  var store=new ManagerStore(dir.resolve("definitions.json"));var c=changes(store);
  for(int i=1;i<=13;i++)c.save(admin,"A",table(i),"cambio");
  int undone=0;while(c.undo(admin,"A")!=null)undone++;assertEquals(10,undone);
 }
 @Test void lootEntryErrorsNameTheCause(){
  assertTrue(assertThrows(IllegalArgumentException.class,()->new LootEntry("",1,1,1)).getMessage().contains("Falta el objeto"));
  assertTrue(assertThrows(IllegalArgumentException.class,()->new LootEntry("x",0,1,1)).getMessage().contains("1 a 10000"));
  assertTrue(assertThrows(IllegalArgumentException.class,()->new LootEntry("x",1,0,1)).getMessage().contains("mínima"));
  assertTrue(assertThrows(IllegalArgumentException.class,()->new LootEntry("x",1,5,2)).getMessage().contains("máxima no puede ser menor"));
  assertTrue(assertThrows(IllegalArgumentException.class,()->new LootEntry("x",1,1,65)).getMessage().contains("máxima fuera de rango"));
 }
}
