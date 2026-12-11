package com.ianblk.zianmanager.nick;
import java.util.*;

/** Lógica pura del paquete de apodos: tope de entradas y tamaño máximo en bytes (VarInt + UUID 16 + UTF 1+16 por entrada). */
public final class NickWire{
 public static final int MAX=20000;
 private NickWire(){}
 public static List<Map.Entry<UUID,String>> capped(Map<UUID,String> map){var out=new ArrayList<Map.Entry<UUID,String>>(Math.min(map.size(),MAX));for(var e:map.entrySet()){if(out.size()>=MAX)break;out.add(e);}return out;}
 public static long maxBytes(int entries){return 5L+entries*33L;}
}
