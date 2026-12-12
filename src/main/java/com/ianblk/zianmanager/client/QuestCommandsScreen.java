package com.ianblk.zianmanager.client;
import com.google.gson.*;
import com.ianblk.zianmanager.ManagerNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.UUID;

/** Lista blanca de comandos de recompensa. Solo un OP de nivel 4 puede cambiarla; el servidor lo comprueba en cada acción y pide pulsar dos veces. */
public final class QuestCommandsScreen extends QuestScreenBase{
 private final JsonObject data;private final UUID token;private final boolean can;private String command="";
 public QuestCommandsScreen(JsonObject data){super(Component.literal(Ui.t("Lista blanca de comandos")));this.data=data;token=UUID.fromString(data.get("token").getAsString());can=data.get("canCommands").getAsBoolean();}
 @Override protected void init(){layout();
  var entries=data.getAsJsonArray("entries");
  for(int i=0;i<entries.size();i++){var e=entries.get(i).getAsJsonObject();String c=e.get("name").getAsString(),uses=e.get("uses").getAsString();
   var b=button(left+12,top+46+i*24,w-24,font.plainSubstrByWidth(c+(uses.isEmpty()?"":" · "+Ui.t("en uso: %s",uses)),w-40),can?Ui.t("Pulsa para quitarlo de la lista. No se puede quitar si una misión lo usa."):Ui.t("Solo un OP de nivel 4 puede cambiar la lista."),()->confirm(Ui.t("¿Quitar comando?"),Ui.t("Las recompensas ya no podrán usarlo. Después pulsa de nuevo en la lista para confirmar el cambio."),()->{send("cmd_remove",c);}));b.active=can;}
  int page=data.get("page").getAsInt(),pages=data.get("pages").getAsInt();
  button(left+12,top+198,30,"<",Ui.t("Página anterior."),()->request(page-1)).active=page>0;
  button(left+46,top+198,30,">",Ui.t("Página siguiente."),()->request(page+1)).active=page+1<pages;
  var box=box(left+12,top+222,w-24-120-6,Ui.t("Comando nuevo, sin barra"),Ui.t("Comando que una recompensa podrá ejecutar como consola, sin la barra inicial. Usa {player} para el jugador. Ejemplo: avecoins add {player} 100"),command,256,v->command=v);box.setEditable(can);
  button(left+w-12-120,top+222,120,Ui.t("Añadir"),can?Ui.t("Añade el comando a la lista. Pulsa dos veces en 30 segundos para confirmar."):Ui.t("Solo un OP de nivel 4 puede cambiar la lista."),()->send("cmd_add",command.trim())).active=can;
  button(left+12,top+246,(w-30)/2,Ui.t("Deshacer último"),Ui.t("Deshace el último cambio de misiones o de la lista blanca. Pulsa dos veces en 30 segundos para confirmar."),()->send("undo",""));
  button(left+18+(w-30)/2,top+246,(w-30)/2,Ui.t("Volver"),Ui.t("Vuelve a la lista de misiones."),this::onClose);
 }
 private void request(int page){PacketDistributor.sendToServer(new ManagerNetwork.Request("questwl",""+Math.max(0,page)));}
 private void send(String operation,String text){var f=new JsonObject();f.addProperty("command",text);PacketDistributor.sendToServer(new ManagerNetwork.Action(token,operation,f.toString()));}
 @Override public void onClose(){PacketDistributor.sendToServer(new ManagerNetwork.Request("quests",""));}
 @Override protected void renderCanvas(GuiGraphics g,int mx,int my,float dt){panel(g,left,top,w,h);
  g.drawString(font,font.plainSubstrByWidth(can?Ui.t("Solo estos comandos pueden usarse como recompensa."):Ui.t("Solo lectura: cambiar la lista exige OP de nivel 4."),w-24),left+12,top+30,can?0xFFAAAAAA:0xFFF7E2AC);
  NickNotice.draw(g,font,data,left+12,top+272,w-24);
  g.drawString(font,font.plainSubstrByWidth(Ui.t("Página %s de %s · %s comandos",data.get("page").getAsInt()+1,data.get("pages").getAsInt(),number(data.get("total").getAsInt())),w-100),left+84,top+204,0xFFAAAAAA);
  renderWidgets(g,mx,my,dt);
 }
}
