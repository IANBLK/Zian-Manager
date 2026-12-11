package com.ianblk.zianmanager.nick;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class NickPayloadTest{
 @Test void capsEntriesAndStaysUnderPacketLimit(){
  var map=new HashMap<UUID,String>();for(int i=0;i<25000;i++)map.put(UUID.randomUUID(),"Rey_Leon");
  assertEquals(NickWire.MAX,NickWire.capped(map).size());
  assertTrue(NickWire.maxBytes(NickWire.MAX)<1_048_576);
  assertEquals(3,NickWire.capped(Map.of(new UUID(0,1),"a",new UUID(0,2),"b",new UUID(0,3),"c")).size());
 }
}
