package com.ianblk.zianmanager.client;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import java.util.*;

/** Apodos que manda el servidor, para que la etiqueta sobre la cabeza use el apodo (el cliente calcula su propio nombre visible). */
public final class NickClient{
 private static volatile Map<UUID,String> nicks=Map.of();
 private NickClient(){}
 public static String nick(UUID id){return nicks.get(id);}
 public static void accept(Map<UUID,String> map){
  nicks=map;var level=Minecraft.getInstance().level;
  if(level!=null)for(var p:level.players())p.refreshDisplayName();
 }
 public static void init(){NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e)->nicks=Map.of());}
}
