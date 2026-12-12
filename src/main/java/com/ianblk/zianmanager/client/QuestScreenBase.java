package com.ianblk.zianmanager.client;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.components.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import java.util.function.Consumer;

/** Base de las pantallas de misiones: panel carbón y oro responsivo, botones de 20 px de alto, cajas de 20 px y ayuda al pasar el ratón en cada campo. */
abstract class QuestScreenBase extends ManagerThemedScreen{
 protected int left,top,w,h;
 protected String local="";
 protected QuestScreenBase(Component title){super(title);}
 protected final void layout(){fitViewport(600,360);w=Math.min(430,width-24);h=Math.min(294,height-16);left=(width-w)/2;top=(height-h)/2;}
 protected final Button button(int x,int y,int size,String text,String help,Runnable action){var b=addRenderableWidget(themed(x,y,size,20,Component.literal(text),x0->action.run()));NickScreen.tip(b,help);return b;}
 protected final EditBox box(int x,int y,int size,String hint,String help,String value,int max,Consumer<String> changed){var b=new EditBox(font,x,y,size,20,Component.literal(hint));b.setHint(Component.literal(hint));b.setMaxLength(max);b.setValue(value);b.setResponder(changed);NickScreen.tip(b,help);return addRenderableWidget(b);}
 /** Recorta con «…» si no cabe en el ancho dado. */
 protected final String fit(String text,int width){return font.width(text)<=width?text:font.plainSubstrByWidth(text,Math.max(0,width-font.width("…")))+"…";}
 protected final void label(net.minecraft.client.gui.GuiGraphics g,String text,int x,int y){g.drawString(font,font.plainSubstrByWidth(text,w-24),x,y,0xFFDDDDDD);}
 /** Nombre traducido de un objeto por su id; si no existe en este cliente se muestra el id. */
 static Component itemName(String id){var rl=ResourceLocation.tryParse(id);return rl!=null&&BuiltInRegistries.ITEM.containsKey(rl)?BuiltInRegistries.ITEM.get(rl).getDescription():Component.literal(id);}
 static String number(int n){return String.format("%,d",n);}
 /** Objeto y cantidad de la mano principal, o null si está vacía (aviso local). */
 protected final JsonObject hand(){
  var stack=minecraft.player==null?net.minecraft.world.item.ItemStack.EMPTY:minecraft.player.getMainHandItem();
  if(stack.isEmpty()){local=Ui.t("Sostén un objeto en la mano principal y vuelve a pulsar.");return null;}
  var o=new JsonObject();o.addProperty("item",BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());o.addProperty("count",Math.min(2304,stack.getCount()));local="";return o;
 }
 protected final void confirm(String title,String message,Runnable yes){minecraft.setScreen(new ManagerConfirmScreen(ok->{if(ok)yes.run();else minecraft.setScreen(this);},Component.literal(title),Component.literal(message)));}
 protected final void drawLocal(net.minecraft.client.gui.GuiGraphics g,int y){if(!local.isEmpty())g.drawString(font,font.plainSubstrByWidth(local,w-24),left+12,y,0xFFFF7777);}
}
