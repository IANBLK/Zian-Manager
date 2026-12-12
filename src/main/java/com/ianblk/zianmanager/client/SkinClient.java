package com.ianblk.zianmanager.client;
import com.ianblk.zianmanager.ManagerNetwork;
import com.ianblk.zianmanager.core.NpcSkins;
import com.ianblk.zianmanager.skin.SkinValidator;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import java.io.ByteArrayInputStream;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Skins propias en el cliente: catálogo que manda el servidor, PNG pedido por id+hash la primera vez que hace falta, textura dinámica en memoria y copia en disco por hash. Mientras llega se usa una skin del jar. */
public final class SkinClient{
 private static volatile Map<String,ManagerNetwork.SkinEntry> catalog=Map.of();
 private static final Map<String,ResourceLocation> loaded=new ConcurrentHashMap<>();
 private static final Map<String,Long> asked=new ConcurrentHashMap<>();
 private static final Set<String> bad=ConcurrentHashMap.newKeySet();
 private static final long RETRY_MS=10_000;
 private SkinClient(){}
 public static void init(){NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e)->clear());}
 static void clear(){catalog=Map.of();asked.clear();bad.clear();var manager=Minecraft.getInstance().getTextureManager();loaded.values().forEach(manager::release);loaded.clear();}
 public static void catalog(List<ManagerNetwork.SkinEntry> list){
  var map=new LinkedHashMap<String,ManagerNetwork.SkinEntry>();list.forEach(e->map.put(e.id(),e));catalog=map;
 }
 public static ManagerNetwork.SkinEntry entry(String id){return catalog.get(id);}
 /** Skins propias aprobadas, para el selector del editor de NPC. */
 public static List<ManagerNetwork.SkinEntry> approved(){return catalog.values().stream().filter(ManagerNetwork.SkinEntry::approved).toList();}
 /** Datos de la lista de administración, para poder dibujar la vista previa de las pendientes. */
 static void learn(ManagerNetwork.SkinEntry e){var map=new LinkedHashMap<>(catalog);map.putIfAbsent(e.id(),e);catalog=map;}
 public static boolean slim(String id){var e=catalog.get(id);return e!=null?e.slim():NpcSkins.get(id).slim();}
 public static String label(String id){var e=catalog.get(id);return e!=null?e.name():NpcSkins.label(id);}
 private static ResourceLocation jar(String id){return ResourceLocation.fromNamespaceAndPath("zianmanager","textures/entity/npcs/"+NpcSkins.get(id).id()+".png");}
 /** Textura de la skin; nunca null: si la propia aún no llegó se devuelve la skin por defecto del jar. */
 public static ResourceLocation texture(String id){
  if(NpcSkins.ids().contains(id)||!NpcSkins.isCustomId(id))return jar(id);
  var e=catalog.get(id);if(e==null||bad.contains(e.sha()))return jar("");
  var ready=loaded.get(e.sha());if(ready!=null)return ready;
  var disk=cached(e.sha());
  if(disk!=null){register(e.sha(),disk);var now=loaded.get(e.sha());if(now!=null)return now;}
  long at=System.currentTimeMillis();var before=asked.get(e.sha());
  if(before==null||at-before>RETRY_MS){asked.put(e.sha(),at);PacketDistributor.sendToServer(new ManagerNetwork.SkinRequest(e.id(),e.sha()));}
  return jar("");
 }
 /** True si ya se puede mostrar la textura propia (para saber si hay que dibujar la de reserva). */
 public static boolean ready(String id){var e=catalog.get(id);return e!=null&&loaded.containsKey(e.sha());}
 private static Path cacheFile(String sha){return Minecraft.getInstance().gameDirectory.toPath().resolve("zianmanager-skin-cache").resolve(sha+".png");}
 private static byte[] cached(String sha){
  try{var f=cacheFile(sha);if(!Files.isRegularFile(f)||Files.size(f)>SkinValidator.MAX_BYTES)return null;var data=Files.readAllBytes(f);return SkinValidator.sha256(data).equals(sha)?data:null;}catch(Exception error){return null;}
 }
 /** Llega el PNG pedido: se comprueba el hash esperado y la validez antes de registrarlo. */
 public static void data(String id,String sha,byte[] data){
  var e=catalog.get(id);
  if(e==null||!e.sha().equals(sha)||!SkinValidator.sha256(data).equals(sha))return;
  try{SkinValidator.validate(data);}catch(Exception error){bad.add(sha);return;}
  register(sha,data);
  try{var f=cacheFile(sha);Files.createDirectories(f.getParent());Files.write(f,data);com.ianblk.zianmanager.skin.SkinCache.prune(f.getParent(),com.ianblk.zianmanager.skin.SkinCache.MAX_FILES);}catch(Exception ignored){}
 }
 private static void register(String sha,byte[] data){
  try(var raw=NativeImage.read(new ByteArrayInputStream(data))){
   var image=prepare(raw);var rl=ResourceLocation.fromNamespaceAndPath("zianmanager","skins/"+sha);
   Minecraft.getInstance().getTextureManager().register(rl,new DynamicTexture(image));loaded.put(sha,rl);
  }catch(Exception error){bad.add(sha);}
 }
 /** Pasa 64x32 al formato 64x64 como hace el juego con las skins antiguas y deja opacas las capas base. */
 private static NativeImage prepare(NativeImage src){
  var image=new NativeImage(64,64,true);
  image.copyFrom(src);
  if(src.getHeight()==32){
   for(int y=32;y<64;y++)for(int x=0;x<64;x++)image.setPixelRGBA(x,y,0);
   image.copyRect(4,16,16,32,4,4,true,false);image.copyRect(8,16,16,32,4,4,true,false);
   image.copyRect(0,20,24,32,4,12,true,false);image.copyRect(4,20,16,32,4,12,true,false);image.copyRect(8,20,8,32,4,12,true,false);image.copyRect(12,20,16,32,4,12,true,false);
   image.copyRect(44,16,-8,32,4,4,true,false);image.copyRect(48,16,-8,32,4,4,true,false);
   image.copyRect(40,20,0,32,4,12,true,false);image.copyRect(44,20,-8,32,4,12,true,false);image.copyRect(48,20,-16,32,4,12,true,false);image.copyRect(52,20,-8,32,4,12,true,false);
  }
  opaque(image,0,0,32,16);opaque(image,0,16,64,32);opaque(image,16,48,48,64);
  return image;
 }
 private static void opaque(NativeImage image,int x0,int y0,int x1,int y1){for(int y=y0;y<y1;y++)for(int x=x0;x<x1;x++)image.setPixelRGBA(x,y,image.getPixelRGBA(x,y)|0xFF000000);}
}
