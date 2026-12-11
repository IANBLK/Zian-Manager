package com.ianblk.zianmanager.client;
import com.google.gson.*;
import com.ianblk.zianmanager.ManagerNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.UUID;

/** Admin: lista de misiones (6 por página), crear, editar, lista blanca y deshacer. */
public final class QuestsScreen extends QuestScreenBase{
 private final JsonObject data;private final UUID token;
 public QuestsScreen(JsonObject data){super(Component.literal(Ui.t("Misiones")));this.data=data;token=UUID.fromString(data.get("token").getAsString());}
 @Override protected void init(){layout();
  var entries=data.getAsJsonArray("entries");
  for(int i=0;i<entries.size();i++){var e=entries.get(i).getAsJsonObject();String id=e.get("id").getAsString();
   button(left+12,top+46+i*24,w-24,e.get("name").getAsString()+" · "+Ui.t("%s pasos",e.get("steps").getAsInt())+(e.get("repeatable").getAsBoolean()?" · "+Ui.t("repetible"):"")+" · "+e.get("npc").getAsString(),Ui.t("Pulsa para editar esta misión: pasos, entregas y recompensas."),()->PacketDistributor.sendToServer(new ManagerNetwork.Request("quest",id)));}
  int page=data.get("page").getAsInt(),pages=data.get("pages").getAsInt();
  button(left+12,top+216,30,"<",Ui.t("Página anterior."),()->request(page-1)).active=page>0;
  button(left+46,top+216,30,">",Ui.t("Página siguiente."),()->request(page+1)).active=page+1<pages;
  int col=(w-24-84-6)/2;
  button(left+84+84,top+216,col,Ui.t("Nueva misión"),Ui.t("Crea una misión con un primer paso. Hace falta tener creados antes los NPC que participan."),()->PacketDistributor.sendToServer(new ManagerNetwork.Request("quest","")));
  button(left+84+84+col+6,top+216,w-24-84-col-6,Ui.t("Lista blanca…"),Ui.t("Comandos que una recompensa puede ejecutar (solo OP de nivel 4 puede cambiarla)."),()->PacketDistributor.sendToServer(new ManagerNetwork.Request("questwl","")));
  button(left+12,top+240,(w-30)/2,Ui.t("Deshacer último"),Ui.t("Deshace el último cambio de misiones o de la lista blanca. Pulsa dos veces en 30 segundos para confirmar."),()->send("undo"));
  button(left+18+(w-30)/2,top+240,(w-30)/2,Ui.t("Volver"),Ui.t("Vuelve al panel principal."),()->PacketDistributor.sendToServer(new ManagerNetwork.Request("root","")));
 }
 private void request(int page){PacketDistributor.sendToServer(new ManagerNetwork.Request("quests",""+Math.max(0,page)));}
 private void send(String operation){PacketDistributor.sendToServer(new ManagerNetwork.Action(token,operation,"{}"));}
 @Override public void onClose(){PacketDistributor.sendToServer(new ManagerNetwork.Request("root",""));}
 @Override protected void renderCanvas(GuiGraphics g,int mx,int my,float dt){panel(g,left,top,w,h);
  g.drawString(font,font.plainSubstrByWidth(Ui.t("Misiones por pasos entre NPC. Elige una para editarla."),w-24),left+12,top+30,0xFFAAAAAA);
  NickNotice.draw(g,font,data,left+12,top+266,w-24);
  g.drawString(font,font.plainSubstrByWidth(Ui.t("Página %s de %s · %s misiones",data.get("page").getAsInt()+1,data.get("pages").getAsInt(),number(data.get("total").getAsInt())),w-24),left+12,top+198,0xFFAAAAAA);
  renderWidgets(g,mx,my,dt);
 }
}
