package com.ianblk.zianmanager.client;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Resultado de la última acción, que el servidor manda como clave de idioma y argumentos. */
final class NickNotice{
 private NickNotice(){}
 static void draw(GuiGraphics g,Font font,JsonObject data,int x,int y,int width){
  if(!data.has("noticeKey"))return;
  var args=new Object[data.getAsJsonArray("noticeArgs").size()];for(int i=0;i<args.length;i++)args[i]=data.getAsJsonArray("noticeArgs").get(i).getAsString();
  String text=Component.translatable(data.get("noticeKey").getAsString(),args).getString();String kind=data.get("noticeKind").getAsString();
  g.drawString(font,font.plainSubstrByWidth(text,width),x,y,kind.equals("e")?0xFFFF7777:kind.equals("w")?0xFFF7E2AC:0xFF8FE88F);
 }
}
