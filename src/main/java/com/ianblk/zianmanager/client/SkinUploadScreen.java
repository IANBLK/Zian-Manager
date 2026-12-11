package com.ianblk.zianmanager.client;
import com.google.gson.*;
import com.ianblk.zianmanager.ManagerNetwork;
import com.ianblk.zianmanager.skin.SkinValidator;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;

/** Admin: subir una skin eligiendo un PNG de la carpeta zianmanager-skins del juego o pegando un enlace https. Queda pendiente de aprobación. */
final class SkinUploadScreen extends QuestScreenBase{
 private static final int PER=4;
 private final JsonObject data;private final java.util.UUID token;private final Path folder;
 private String name="",url="";private boolean slim;private int page;private List<Path> files=List.of();
 SkinUploadScreen(JsonObject data,java.util.UUID token){super(Component.literal(Ui.t("Subir skin")));this.data=data;this.token=token;folder=net.minecraft.client.Minecraft.getInstance().gameDirectory.toPath().resolve("zianmanager-skins");}
 private void scan(){
  try{Files.createDirectories(folder);}catch(Exception error){local=Ui.t("No se pudo crear la carpeta %s.",folder.toString());}
  try(Stream<Path> s=Files.list(folder)){files=s.filter(f->f.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png")&&Files.isRegularFile(f)).sorted().limit(200).toList();}
  catch(Exception error){files=List.of();}
 }
 @Override protected void init(){layout();scan();
  int half=(w-24-6)/2;
  box(left+12,top+46,half,Ui.t("Nombre de la skin"),Ui.t("Hasta 32 caracteres. Con él se crea el id (custom_ y el nombre). Si lo dejas vacío se usa el nombre del archivo. Ejemplo: Guardia Real"),name,32,v->name=v);
  button(left+18+half,top+46,w-24-half-6,slim?Ui.t("Modelo: slim"):Ui.t("Modelo: normal"),Ui.t("Slim: brazos de 3 píxeles de ancho. Normal: brazos de 4. Elige el que coincida con tu textura."),()->{slim=!slim;rebuildWidgets();});
  box(left+12,top+72,w-24-104,Ui.t("Enlace https de un PNG"),Ui.t("Dirección directa a un PNG de 64x64 o 64x32 (máximo 64 KB). Solo https; no se permiten direcciones internas. Ejemplo: https://ejemplo.com/skin.png"),url,512,v->url=v);
  button(left+w-110,top+72,98,Ui.t("Descargar"),Ui.t("El servidor descarga y valida la skin; queda pendiente. El resultado llega al chat."),()->{
   if(url.isBlank()){local=Ui.t("Escribe primero el enlace.");return;}
   if(name.isBlank()){local=Ui.t("Escribe un nombre para la skin.");return;}
   var f=new JsonObject();f.addProperty("name",name.trim());f.addProperty("url",url.trim());f.addProperty("slim",slim);PacketDistributor.sendToServer(new ManagerNetwork.Action(token,"link",f.toString()));});
  int pages=Math.max(1,(files.size()+PER-1)/PER);page=Math.min(page,pages-1);
  for(int i=page*PER;i<Math.min(files.size(),(page+1)*PER);i++){var f=files.get(i);long size=size(f);String text=f.getFileName()+" · "+number((int)Math.min(size,Integer.MAX_VALUE))+" B";
   button(left+12,top+120+(i-page*PER)*22,w-24,font.plainSubstrByWidth(text,w-36),size>SkinValidator.MAX_BYTES?Ui.t("Este archivo pesa más de 64 KB y el servidor lo rechazará."):Ui.t("Sube este PNG. El servidor comprueba que sea un PNG de 64x64 o 64x32 y queda pendiente de aprobación."),()->upload(f));}
  button(left+12,top+212,30,"<",Ui.t("Página anterior."),()->{page--;rebuildWidgets();}).active=page>0;
  button(left+46,top+212,30,">",Ui.t("Página siguiente."),()->{page++;rebuildWidgets();}).active=page+1<pages;
  int b=(w-96-6)/2;
  button(left+84,top+212,b,Ui.t("Actualizar lista"),Ui.t("Vuelve a leer la carpeta, por ejemplo tras copiar un PNG nuevo."),()->rebuildWidgets());
  button(left+90+b,top+212,w-96-b-6,Ui.t("Volver"),Ui.t("Vuelve a la lista de skins."),()->minecraft.setScreen(new SkinsScreen(data)));
 }
 private static long size(Path f){try{return Files.size(f);}catch(Exception error){return 0;}}
 private void upload(Path f){
  try{
   if(size(f)>SkinValidator.MAX_BYTES){local=Ui.t("El archivo pesa más de 64 KB: reduce la imagen.");return;}
   String n=name.isBlank()?f.getFileName().toString().replaceAll("(?i)\\.png$",""):name.trim();if(n.length()>32)n=n.substring(0,32);
   PacketDistributor.sendToServer(new ManagerNetwork.SkinUpload(n,slim,Files.readAllBytes(f)));
  }catch(Exception error){local=Ui.t("No se pudo leer el archivo.");}
 }
 @Override public void onClose(){minecraft.setScreen(new SkinsScreen(data));}
 @Override protected void renderCanvas(GuiGraphics g,int mx,int my,float dt){panel(g,left,top,w,h);
  g.drawString(font,font.plainSubstrByWidth(Ui.t("Sube un PNG de 64x64 o 64x32 píxeles, de hasta 64 KB."),w-24),left+12,top+30,0xFFAAAAAA);
  g.drawString(font,font.plainSubstrByWidth(Ui.t("Carpeta de archivos: %s",folder.toString()),w-24),left+12,top+100,0xFFF2C14E);
  g.drawString(font,font.plainSubstrByWidth(files.isEmpty()?Ui.t("La carpeta no tiene PNG. Copia aquí tus skins y pulsa Actualizar lista."):Ui.t("Archivos PNG: %s",number(files.size())),w-24),left+12,top+110,0xFFAAAAAA);
  drawLocal(g,top+238);
  renderWidgets(g,mx,my,dt);
 }
}
