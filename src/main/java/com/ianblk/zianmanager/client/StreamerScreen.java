package com.ianblk.zianmanager.client;
import com.google.gson.*;
import com.ianblk.zianmanager.ManagerNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.UUID;

/** Admin: modo streamer. Activar, intervalo, probabilidad, aviso, visión nocturna, estado de la conexión y acceso a las listas de premios. Los cambios los valida y guarda el servidor. */
public final class StreamerScreen extends QuestScreenBase{
 private final JsonObject data;private final UUID token;private String interval,chance;
 public StreamerScreen(JsonObject data){super(Component.literal(Ui.t("Streamer")));this.data=data;token=UUID.fromString(data.get("token").getAsString());interval=""+data.get("interval").getAsInt();chance=""+data.get("chance").getAsInt();}
 private boolean flag(String key){return data.get(key).getAsBoolean();}
 private void send(String operation,String value){var f=new JsonObject();f.addProperty("value",value);PacketDistributor.sendToServer(new ManagerNetwork.Action(token,operation,f.toString()));}
 private void list(String which){PacketDistributor.sendToServer(new ManagerNetwork.Request("streamerlist",which+"|0"));}
 @Override protected void init(){layout();
  boolean on=flag("enabled");
  button(left+12,top+62,w-24,on?Ui.t("Modo streamer: activado"):Ui.t("Modo streamer: apagado"),Ui.t("Enciende o apaga la conexión con Twitch, el tiempo de visualización y los premios. Al apagarlo no se pierde nada de lo guardado."),()->send("enabled",""+!on));
  int labelEnd=left+12+font.width(Ui.t("Probabilidad del drop (porcentaje)"))+8;
  box(labelEnd,top+88,40,"30",Ui.t("Minutos de directo que hay que ver para ganar premios, de 1 a 1440 (por defecto 30). Escribe el número y pulsa OK."),interval,4,v->interval=v).setFilter(s->s.matches("\\d*"));
  button(labelEnd+44,top+88,32,"OK",Ui.t("Guarda el intervalo."),()->send("interval",interval));
  box(labelEnd,top+112,40,"100",Ui.t("Probabilidad de 1 a 100 de que caiga el drop sorteado cada vez que se completa un intervalo (por defecto 100). Los premios fijos caen siempre."),chance,3,v->chance=v).setFilter(s->s.matches("\\d*"));
  button(labelEnd+44,top+112,32,"OK",Ui.t("Guarda la probabilidad."),()->send("chance",chance));
  int half=(w-30)/2;boolean announce=flag("announce"),night=flag("night");
  button(left+12,top+138,half,announce?Ui.t("Aviso de directo: sí"):Ui.t("Aviso de directo: no"),Ui.t("Avisa en el chat del servidor cuando un canal vigilado empieza el directo."),()->send("announce",""+!announce));
  button(left+18+half,top+138,half,night?Ui.t("Visión nocturna: sí"):Ui.t("Visión nocturna: no"),Ui.t("Da visión nocturna infinita a cada streamer mientras su canal está en directo."),()->send("night",""+!night));
  int third=(w-36)/3;
  button(left+12,top+164,third,Ui.t("Drops…"),Ui.t("Premios que se sortean con peso cada intervalo. Objeto de tu mano o comando de la lista blanca."),()->list("drops"));
  button(left+18+third,top+164,third,Ui.t("Premios fijos…"),Ui.t("Premios que se dan siempre en cada intervalo, además del sorteo."),()->list("fixed"));
  button(left+24+2*third,top+164,w-36-2*third,Ui.t("Canjes de puntos…"),Ui.t("Canjes de puntos del canal principal que dan un premio. El título debe ser exacto."),()->list("redemptions"));
  button(left+12,top+240,half,Ui.t("Deshacer último"),Ui.t("Deshace el último cambio de la configuración del streamer. Pulsa dos veces en 30 segundos para confirmar."),()->send("undo",""));
  button(left+18+half,top+240,half,Ui.t("Volver"),Ui.t("Vuelve al panel principal."),this::onClose);
 }
 /** Una línea que, si no cabe, acaba en "…" y se ve entera en el globo al pasar el ratón. */
 private void line(GuiGraphics g,int mx,int my,String text,int y,int color){
  int max=w-24;if(font.width(text)<=max){g.drawString(font,text,left+12,y,color);return;}
  g.drawString(font,font.plainSubstrByWidth(text,max-font.width("…"))+"…",left+12,y,color);
  if(mx>=left+12&&mx<left+12+max&&my>=y&&my<y+font.lineHeight)queueTooltip(font.getSplitter().splitLines(text,Math.min(max,240),net.minecraft.network.chat.Style.EMPTY).stream().map(l->(Component)Component.literal(l.getString())).toList());
 }
 @Override public void onClose(){PacketDistributor.sendToServer(new ManagerNetwork.Request("root",""));}
 @Override protected void renderCanvas(GuiGraphics g,int mx,int my,float dt){panel(g,left,top,w,h);
  g.drawString(font,font.plainSubstrByWidth(Ui.t("Premios por ver los directos de los canales vigilados."),w-24),left+12,top+30,0xFFAAAAAA);
  String state=switch(data.get("state").getAsString()){case "CONNECTED"->Ui.t("conectada");case "CONNECTING"->Ui.t("conectando");case "ERROR"->Ui.t("con error");default->Ui.t("apagada");};
  boolean error=data.get("state").getAsString().equals("ERROR");String detail=data.get("detail").getAsString();
  var reason=new java.util.ArrayList<Object>();data.getAsJsonArray("detailArgs").forEach(a->reason.add(a.getAsString()));
  line(g,mx,my,Ui.t("Conexión con Twitch: %s",state)+(detail.isEmpty()?"":" · "+Component.translatable(detail,reason.toArray()).getString()),top+48,error?0xFFFF7777:0xFF8FE88F);
  g.drawString(font,Ui.t("Intervalo (minutos)"),left+12,top+94,0xFFDDDDDD);
  g.drawString(font,Ui.t("Probabilidad del drop (porcentaje)"),left+12,top+118,0xFFDDDDDD);
  String live=data.get("live").getAsString();
  g.drawString(font,font.plainSubstrByWidth(Ui.t("Canal principal: %s · canales vigilados: %s · vinculados: %s",data.get("channel").getAsString(),data.get("channels").getAsInt(),data.get("links").getAsInt()),w-24),left+12,top+190,0xFFAAAAAA);
  g.drawString(font,font.plainSubstrByWidth(live.isEmpty()?Ui.t("Ningún canal en directo."):Ui.t("En directo: %s",live),w-24),left+12,top+202,live.isEmpty()?0xFFAAAAAA:0xFFD9A6FF);
  if(data.get("redemptionsMissing").getAsBoolean())line(g,mx,my,Ui.t("Puntos del canal apagados: falta twitch-broadcaster.json o su permiso channel:read:redemptions."),top+214,0xFFF7E2AC);
  NickNotice.draw(g,font,data,left+12,top+266,w-24);
  renderWidgets(g,mx,my,dt);
 }
}
