package com.ianblk.zianmanager.client;
import com.google.gson.*;
import com.ianblk.zianmanager.ManagerNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.UUID;

/** Admin: una de las listas del streamer (drops con sorteo, premios fijos o canjes de puntos). Se añade el objeto de la mano o un comando de la lista blanca; pulsar una entrada la quita. */
public final class StreamerListScreen extends QuestScreenBase{
 private final JsonObject data;private final UUID token;private final String which;private final boolean can;private String weight="1",title="";private int pick;
 public StreamerListScreen(JsonObject data){super(Component.literal(titleOf(data.get("list").getAsString())));this.data=data;token=UUID.fromString(data.get("token").getAsString());which=data.get("list").getAsString();can=data.get("canCommands").getAsBoolean();}
 private static String titleOf(String which){return switch(which){case "fixed"->Ui.t("Premios fijos");case "redemptions"->Ui.t("Canjes de puntos");default->Ui.t("Drops con sorteo");};}
 private String describe(JsonObject e){
  String reward=e.get("kind").getAsString().equals("command")?Ui.t("comando: %s",e.get("command").getAsString()):Ui.t("%s × %s",number(e.get("count").getAsInt()),itemName(e.get("item").getAsString()).getString());
  return which.equals("redemptions")?e.get("title").getAsString()+" → "+reward:which.equals("drops")?Ui.t("peso %s",e.get("weight").getAsInt())+" ("+String.format(java.util.Locale.ROOT,"%.1f %%",100.0*e.get("weight").getAsInt()/Math.max(1,data.get("weightTotal").getAsInt()))+") · "+reward:reward;
 }
 private void add(JsonObject f){f.addProperty("list",which);if(which.equals("drops"))f.addProperty("weight",weight);if(which.equals("redemptions"))f.addProperty("title",title);PacketDistributor.sendToServer(new ManagerNetwork.Action(token,"add",f.toString()));}
 @Override protected void init(){layout();
  var entries=data.getAsJsonArray("entries");
  for(int i=0;i<entries.size();i++){var e=entries.get(i).getAsJsonObject();String id=e.get("id").getAsString();String text=describe(e);boolean cmd=e.get("kind").getAsString().equals("command");boolean weighted=which.equals("drops");int rowW=weighted?w-24-56:w-24;int wt=weighted?e.get("weight").getAsInt():0;
   button(left+12,top+46+i*22,rowW,fit(text,rowW-16),Ui.t("Pulsa para quitar esta entrada."),()->confirm(Ui.t("¿Quitar entrada?"),text,()->{var f=new JsonObject();f.addProperty("list",which);f.addProperty("id",id);PacketDistributor.sendToServer(new ManagerNetwork.Action(token,"remove",f.toString()));})).active=!cmd||can;
   if(weighted){button(left+w-12-52,top+46+i*22,24,"−",Ui.t("Baja el peso de este premio (Mayús: de 10 en 10): sale menos a menudo."),()->weight(id,wt-(hasShiftDown()?10:1))).active=wt>1&&(!cmd||can);button(left+w-12-24,top+46+i*22,24,"+",Ui.t("Sube el peso de este premio (Mayús: de 10 en 10): sale más a menudo."),()->weight(id,wt+(hasShiftDown()?10:1))).active=wt<1000&&(!cmd||can);}}

  int page=data.get("page").getAsInt(),pages=data.get("pages").getAsInt();
  button(left+12,top+254,30,"<",Ui.t("Página anterior."),()->request(page-1)).active=page>0;
  button(left+46,top+254,30,">",Ui.t("Página siguiente."),()->request(page+1)).active=page+1<pages;
  int x=left+12;
  if(which.equals("drops")){box(x,top+182,40,"1",Ui.t("Peso en el sorteo, de 1 a 1000: un peso mayor sale más a menudo."),weight,4,v->weight=v).setFilter(s->s.matches("\\d*"));x+=44;}
  if(which.equals("redemptions")){box(x,top+182,w-24-170,Ui.t("Título exacto del canje"),Ui.t("Título del canje de puntos en Twitch, escrito exactamente igual (mayúsculas incluidas)."),title,60,v->title=v);x+=w-24-166;}
  button(x,top+182,left+w-12-x,Ui.t("Añadir objeto de la mano"),Ui.t("Añade el objeto que llevas en la mano principal, con su cantidad."),()->{var h=hand();if(h!=null)add(h);else rebuildWidgets();});
  var commands=data.getAsJsonArray("commands");
  String chosen=commands.isEmpty()?Ui.t("(lista blanca vacía)"):commands.get(Math.floorMod(pick,commands.size())).getAsString();
  button(left+12,top+206,w-24-130,fit(Ui.t("Comando: %s",chosen),w-24-142),Ui.t("Pulsa para elegir otro comando de la lista blanca compartida con las misiones."),()->{pick++;rebuildWidgets();}).active=!commands.isEmpty()&&can;
  button(left+w-12-124,top+206,124,Ui.t("Añadir comando"),can?Ui.t("Añade el comando elegido como premio. Solo un OP de nivel 4 puede hacerlo."):Ui.t("Solo un OP de nivel 4 puede cambiar los comandos."),()->{var f=new JsonObject();f.addProperty("command",commands.get(Math.floorMod(pick,commands.size())).getAsString());add(f);}).active=!commands.isEmpty()&&can;
  button(left+w-88,top+254,76,Ui.t("Volver"),Ui.t("Vuelve a la pantalla del streamer."),this::onClose);
 }
 private void weight(String id,int value){var f=new JsonObject();f.addProperty("list",which);f.addProperty("id",id);f.addProperty("weight",Math.max(1,Math.min(1000,value)));PacketDistributor.sendToServer(new ManagerNetwork.Action(token,"weight",f.toString()));}
 private void request(int page){PacketDistributor.sendToServer(new ManagerNetwork.Request("streamerlist",which+"|"+Math.max(0,page)));}
 @Override public void onClose(){PacketDistributor.sendToServer(new ManagerNetwork.Request("streamer",""));}
 @Override protected void renderCanvas(GuiGraphics g,int mx,int my,float dt){panel(g,left,top,w,h);
  String help=switch(which){case "fixed"->Ui.t("Se dan siempre en cada intervalo, además del sorteo.");case "redemptions"->Ui.t("Canje de puntos del canal principal que da un premio al espectador vinculado.");default->Ui.t("Cada intervalo se sortea uno de estos premios, según su peso.");};
  g.drawString(font,font.plainSubstrByWidth(help,w-24),left+12,top+30,0xFFAAAAAA);
  int total=data.get("total").getAsInt();
  g.drawString(font,font.plainSubstrByWidth(Ui.t("Página %s de %s · %s entradas",data.get("page").getAsInt()+1,data.get("pages").getAsInt(),number(total)),w-100),left+84,top+260,0xFFAAAAAA);
  drawLocal(g,top+232);
  NickNotice.draw(g,font,data,left+12,top+280,w-24);
  renderWidgets(g,mx,my,dt);
 }
}
