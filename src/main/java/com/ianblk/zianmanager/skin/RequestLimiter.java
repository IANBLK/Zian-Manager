package com.ianblk.zianmanager.skin;
import java.util.*;
/** Límite simple por jugador (ventana fija): como mucho MAX peticiones de textura cada WINDOW_MS. Sin Minecraft. */
public final class RequestLimiter{
 public static final int MAX=30;
 public static final long WINDOW_MS=10_000;
 private record Slot(long start,int count){}
 private final Map<UUID,Slot> slots=new HashMap<>();
 public synchronized boolean allow(UUID player,long now){
  var s=slots.get(player);
  if(s==null||now-s.start()>=WINDOW_MS){slots.put(player,new Slot(now,1));return true;}
  if(s.count()>=MAX)return false;
  slots.put(player,new Slot(s.start(),s.count()+1));return true;
 }
 public synchronized void forget(UUID player){slots.remove(player);}
}
