package com.ianblk.zianmanager.client;
import com.google.gson.*;
import com.ianblk.zianmanager.ManagerNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.UUID;

/** Admin: skins propias (5 por página, pendientes primero) con vista previa, aprobar, rechazar, modelo slim/normal, subir por archivo o enlace y deshacer. */
public final class SkinsScreen extends QuestScreenBase{
 private static String selected="";
 private final JsonObject data;private final UUID token;private JsonObject current;
 public SkinsScreen(JsonObject data){
  super(Component.literal(Ui.t("Skins")));this.data=data;token=UUID.fromString(data.get("token").getAsString());
  for(var e:data.getAsJsonArray("entries")){var o=e.getAsJsonObject();SkinClient.learn(new ManagerNetwork.SkinEntry(o.get("id").getAsString(),o.get("name").getAsString(),o.get("slim").getAsBoolean(),o.get("sha").getAsString(),o.get("approved").getAsBoolean()));}
 }
 @Override protected void init(){layout();
  var entries=data.getAsJsonArray("entries");current=null;
  for(var e:entries)if(e.getAsJsonObject().get("id").getAsString().equals(selected))current=e.getAsJsonObject();
  if(current==null&&entries.size()>0){current=entries.get(0).getAsJsonObject();selected=current.get("id").getAsString();}
  if(current==null)selected="";
  int listW=232;
  for(int i=0;i<entries.size();i++){var e=entries.get(i).getAsJsonObject();String id=e.get("id").getAsString();
   String text=(id.equals(selected)?"▶ ":"")+e.get("name").getAsString()+" · "+(e.get("approved").getAsBoolean()?Ui.t("aprobada"):Ui.t("pendiente"))+" · "+(e.get("slim").getAsBoolean()?Ui.t("Slim"):Ui.t("Normal"));
   button(left+12,top+46+i*24,listW,font.plainSubstrByWidth(text,listW-12),Ui.t("Pulsa para ver la vista previa de esta skin y poder aprobarla, rechazarla o cambiar su modelo."),()->{selected=id;rebuildWidgets();});}
  int col=(w-24-12)/3;boolean has=current!=null,approved=has&&current.get("approved").getAsBoolean();
  button(left+12,top+174,col,Ui.t("Aprobar"),Ui.t("Aprueba la skin: desde ese momento se puede asignar a un NPC y todos los jugadores la ven. Solo se puede si está pendiente."),()->send("approve")).active=has&&!approved;
  button(left+18+col,top+174,col,Ui.t("Rechazar"),Ui.t("Borra la skin y su PNG para siempre (pide confirmación). No se puede si algún NPC la usa."),()->{if(has)confirm(Ui.t("Rechazar skin"),Ui.t("Se borrará el PNG de %s y no se podrá recuperar. ¿Continuar?",current.get("name").getAsString()),()->send("reject"));}).active=has;
  boolean slim=has&&current.get("slim").getAsBoolean();
  button(left+24+col*2,top+174,w-36-col*2,slim?Ui.t("Pasar a normal"):Ui.t("Pasar a slim"),Ui.t("Slim: brazos de 3 píxeles de ancho. Normal: brazos de 4. Elige el que coincida con tu textura."),()->send(slim?"slim_off":"slim_on")).active=has;
  button(left+12,top+198,col*2+6,Ui.t("Subir archivo o enlace…"),Ui.t("Sube un PNG de la carpeta zianmanager-skins de tu juego o descarga uno desde un enlace https. Queda pendiente hasta que un OP lo apruebe."),()->minecraft.setScreen(new SkinUploadScreen(data,token)));
  button(left+24+col*2,top+198,w-36-col*2,Ui.t("Actualizar"),Ui.t("Vuelve a pedir la lista al servidor, por ejemplo tras una descarga por enlace."),()->request(data.get("page").getAsInt()));
  int page=data.get("page").getAsInt(),pages=data.get("pages").getAsInt();
  button(left+12,top+222,30,"<",Ui.t("Página anterior."),()->request(page-1)).active=page>0;
  button(left+46,top+222,30,">",Ui.t("Página siguiente."),()->request(page+1)).active=page+1<pages;
  int half=(w-96-6)/2;
  button(left+84,top+222,half,Ui.t("Deshacer último"),Ui.t("Deshace el último cambio de skins. Pulsa dos veces en 30 segundos para confirmar. Un rechazo no se puede deshacer."),()->send("undo"));
  button(left+90+half,top+222,w-96-half-6,Ui.t("Volver"),Ui.t("Vuelve al panel principal."),()->PacketDistributor.sendToServer(new ManagerNetwork.Request("root","")));
 }
 private void request(int page){PacketDistributor.sendToServer(new ManagerNetwork.Request("skins",""+Math.max(0,page)));}
 private void send(String operation){var f=new JsonObject();f.addProperty("skin",selected);PacketDistributor.sendToServer(new ManagerNetwork.Action(token,operation,f.toString()));}
 @Override public void onClose(){PacketDistributor.sendToServer(new ManagerNetwork.Request("root",""));}
 @Override protected void renderCanvas(GuiGraphics g,int mx,int my,float dt){panel(g,left,top,w,h);
  g.drawString(font,font.plainSubstrByWidth(Ui.t("Skins de NPC subidas por OP. Solo las aprobadas se pueden asignar."),w-24),left+12,top+30,0xFFAAAAAA);
  int x0=left+252,cw=w-24-240;
  if(current!=null){
   String id=current.get("id").getAsString();boolean slim=current.get("slim").getAsBoolean();
   var tex=SkinClient.texture(id);
   SkinFigure.draw(g,tex,x0+(cw-48)/2,top+44,3,slim);
   g.drawCenteredString(font,fit(SkinClient.ready(id)?current.get("name").getAsString():Ui.t("Cargando…"),cw),x0+cw/2,top+142,0xFFF2C14E);
   g.drawCenteredString(font,fit(Ui.t("Subida por %s",current.get("by").getAsString()),cw),x0+cw/2,top+152,0xFFAAAAAA);
   g.drawCenteredString(font,fit(current.get("used").getAsInt()==1?Ui.t("Usada en 1 NPC"):Ui.t("Usada en %s NPC",number(current.get("used").getAsInt())),cw),x0+cw/2,top+162,0xFFAAAAAA);
  }else g.drawCenteredString(font,font.plainSubstrByWidth(Ui.t("Aún no hay skins propias. Sube una."),cw),x0+cw/2,top+90,0xFFAAAAAA);
  g.drawString(font,font.plainSubstrByWidth(Ui.t("Página %s de %s · skins: %s · pendientes: %s",data.get("page").getAsInt()+1,data.get("pages").getAsInt(),number(data.get("total").getAsInt()),number(data.get("pendingTotal").getAsInt())),w-24),left+12,top+248,0xFFAAAAAA);
  NickNotice.draw(g,font,data,left+12,top+264,w-24);
  drawLocal(g,top+278);
  renderWidgets(g,mx,my,dt);
 }
}
