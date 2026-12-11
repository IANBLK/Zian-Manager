package com.ianblk.zianmanager.client;
import com.google.gson.*;
import com.ianblk.zianmanager.ManagerNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

/** Admin: lista de apodos (6 por página, paginada y buscada en el servidor), poner, quitar, deshacer y acceso al filtro. */
public final class NickScreen extends ManagerThemedScreen {
 private final JsonObject data;private final UUID token;private int left,top,w,h;
 private String search,target="",nick="";
 public NickScreen(JsonObject data){super(Component.literal(Ui.t("Apodos")));this.data=data;token=UUID.fromString(data.get("token").getAsString());search=data.get("search").getAsString();}
 static void tip(AbstractWidget widget,String es){widget.setTooltip(Tooltip.create(Component.literal(es)));}
 private Button button(int x,int y,int size,String text,String help,Runnable action){var b=addRenderableWidget(themed(x,y,size,20,Component.literal(text),x0->action.run()));tip(b,help);return b;}
 private EditBox box(int x,int y,int size,String hint,String help,String value,int max,java.util.function.Consumer<String> changed){var b=new EditBox(font,x,y,size,20,Component.literal(hint));b.setHint(Component.literal(hint));b.setMaxLength(max);b.setValue(value);b.setResponder(changed);tip(b,help);return addRenderableWidget(b);}
 @Override protected void init(){fitViewport(600,360);w=Math.min(430,width-24);h=Math.min(294,height-16);left=(width-w)/2;top=(height-h)/2;
  var searchBox=box(left+12,top+44,w-24-72,Ui.t("Buscar por apodo o nombre"),Ui.t("Escribe parte de un apodo o del nombre real y pulsa Buscar. Ejemplo: rei"),search,32,v->search=v);
  button(left+w-80,top+44,68,Ui.t("Buscar"),Ui.t("Muestra solo los apodos que contengan ese texto."),()->request(0));
  var entries=data.getAsJsonArray("entries");
  for(int i=0;i<entries.size();i++){var e=entries.get(i).getAsJsonObject();String nickName=e.get("name").getAsString(),real=e.get("real").getAsString();
   button(left+12,top+70+i*22,w-24,nickName+" · "+real,Ui.t("Pulsa para copiar el jugador y su apodo a los campos de abajo."),()->{target=real;nick=nickName;rebuildWidgets();});}
  int page=data.get("page").getAsInt(),pages=data.get("pages").getAsInt();
  button(left+12,top+216,30,"<",Ui.t("Página anterior."),()->request(page-1)).active=page>0;
  button(left+46,top+216,30,">",Ui.t("Página siguiente."),()->request(page+1)).active=page+1<pages;
  button(left+w-184,top+216,90,Ui.t("Filtro…"),Ui.t("Palabras bloqueadas: ningún apodo puede contener una de ellas. Ejemplo: añadir tonto."),()->PacketDistributor.sendToServer(new ManagerNetwork.Request("nickfilter","")));
  button(left+w-88,top+216,76,Ui.t("Volver"),Ui.t("Vuelve al panel principal."),()->PacketDistributor.sendToServer(new ManagerNetwork.Request("root","")));
  box(left+12,top+240,150,Ui.t("Jugador"),Ui.t("Nombre real del jugador, conectado o que haya entrado antes. Ejemplo: Steve"),target,16,v->target=v);
  button(left+166,top+240,86,Ui.t("En línea…"),Ui.t("Elige un jugador conectado de una lista."),()->minecraft.setScreen(new ChoiceScreen(this,Ui.t("Jugadores en línea"),data.getAsJsonArray("online"),false,v->{target=v;minecraft.setScreen(this);})));
  box(left+256,top+240,w-268,Ui.t("Apodo"),Ui.t("De 3 a 16 caracteres: letras sin tilde, números y _. Ejemplo: Rey_Leon"),nick,16,v->nick=v);
  button(left+12,top+264,130,Ui.t("Poner apodo"),Ui.t("Asigna ese apodo al jugador; se ve en tab, chat y sobre la cabeza. Se puede deshacer. Ejemplo: Steve y Rey_Leon."),()->send("nick_set"));
  button(left+148,top+264,130,Ui.t("Quitar apodo"),Ui.t("Quita el apodo del jugador escrito y vuelve a verse su nombre real."),()->send("nick_remove"));
  button(left+284,top+264,w-296,Ui.t("Deshacer último"),Ui.t("Deshace el último cambio de apodos o del filtro. Pulsa dos veces en 30 segundos para confirmar."),()->send("nick_undo"));
 }
 private void request(int page){PacketDistributor.sendToServer(new ManagerNetwork.Request("nicks",Math.max(0,page)+"|"+search));}
 private void send(String operation){var f=new JsonObject();f.addProperty("target",target.trim());f.addProperty("nick",nick.trim());PacketDistributor.sendToServer(new ManagerNetwork.Action(token,operation,f.toString()));}
 @Override public void onClose(){PacketDistributor.sendToServer(new ManagerNetwork.Request("root",""));}
 @Override protected void renderCanvas(GuiGraphics g,int mx,int my,float dt){panel(g,left,top,w,h);
  g.drawString(font,font.plainSubstrByWidth(Ui.t("Los apodos se ven en tab, chat y sobre la cabeza."),w-24),left+12,top+30,0xFFAAAAAA);
  NickNotice.draw(g,font,data,left+12,top+206,w-24);
  g.drawCenteredString(font,font.plainSubstrByWidth(Ui.t("Página %s de %s · %s apodos",data.get("page").getAsInt()+1,data.get("pages").getAsInt(),String.format("%,d",data.get("total").getAsInt())),w-300),left+(w-184+76)/2,top+222,0xFFDDDDDD);
  renderWidgets(g,mx,my,dt);
 }
}
