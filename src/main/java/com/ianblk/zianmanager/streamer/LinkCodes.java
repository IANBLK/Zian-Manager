package com.ianblk.zianmanager.streamer;
import java.security.SecureRandom;
import java.util.*;
import java.util.function.IntUnaryOperator;
/** Códigos de vinculación de 6 caracteres válidos 10 minutos (solo en memoria). Un jugador tiene un código; pedir otro anula el anterior. */
public final class LinkCodes{
 public static final long TTL_MS=10*60_000L;public static final int LENGTH=6,MAX=2000;
 private static final String ALPHABET="ABCDEFGHJKMNPQRSTUVWXYZ23456789";
 private record Entry(UUID player,long expires){}
 private final Map<String,Entry> codes=new HashMap<>();private final IntUnaryOperator random;
 public LinkCodes(){var r=new SecureRandom();random=r::nextInt;}
 public LinkCodes(IntUnaryOperator random){this.random=random;}
 public static String normalize(String code){return code==null?"":code.trim().toUpperCase(Locale.ROOT);}
 private void expire(long now){codes.values().removeIf(e->e.expires<=now);}
 public synchronized String issue(UUID player,long now){
  expire(now);codes.values().removeIf(e->e.player.equals(player));
  if(codes.size()>=MAX)throw new IllegalStateException("demasiados códigos pendientes");
  String code;do{var b=new StringBuilder();for(int i=0;i<LENGTH;i++)b.append(ALPHABET.charAt(random.applyAsInt(ALPHABET.length())));code=b.toString();}while(codes.containsKey(code));
  codes.put(code,new Entry(player,now+TTL_MS));return code;
 }
 /** Jugador al que pertenece el código si sigue vigente; no lo gasta. */
 public synchronized UUID peek(String code,long now){expire(now);var e=codes.get(normalize(code));return e==null?null:e.player;}
 public synchronized void consume(String code){codes.remove(normalize(code));}
 public synchronized int size(long now){expire(now);return codes.size();}
}
