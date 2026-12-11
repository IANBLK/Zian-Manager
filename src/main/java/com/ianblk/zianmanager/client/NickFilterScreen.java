package com.ianblk.zianmanager.client;
import com.google.gson.*;
import com.ianblk.zianmanager.ManagerNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

/** Admin: palabras que ningún apodo puede contener (añadir y quitar). */
public final class NickFilterScreen extends ManagerThemedScreen {
 private static final int PER=6;
 private final JsonObject data;private final UUID token;private int left,top,w,h,page;private String word="";
 public NickFilterScreen(JsonObject data){super(Component.literal(Ui.t("Palabras bloqueadas")));this.data=data;token=UUID.fromString(data.get("token").getAsString());}
 private Button button(int x,int y,int size,String text,String help,Runnable action){var b=addRenderableWidget(themed(x,y,size,20,Component.literal(text),x0->action.run()));NickScreen.tip(b,help);return b;}
 @Override protected void init(){fitViewport(600,360);w=Math.min(430,width-24);h=Math.min(294,height-16);left=(width-w)/2;top=(height-h)/2;
  var words=data.getAsJsonArray("words");int pages=Math.max(1,(words.size()+PER-1)/PER);page=Math.min(page,pages-1);
  for(int i=page*PER;i<Math.min(words.size(),(page+1)*PER);i++){String value=words.get(i).getAsString();button(left+12,top+50+(i-page*PER)*22,w-24,value,Ui.t("Pulsa para elegir esta palabra y poder quitarla."),()->{word=value;rebuildWidgets();});}
  button(left+12,top+216,30,"<",Ui.t("Página anterior."),()->{page--;rebuildWidgets();}).active=page>0;
  int last=pages;button(left+46,top+216,30,">",Ui.t("Página siguiente."),()->{page++;rebuildWidgets();}).active=page+1<last;
  button(left+w-88,top+216,76,Ui.t("Volver"),Ui.t("Vuelve a la lista de apodos."),()->PacketDistributor.sendToServer(new ManagerNetwork.Request("nicks","")));
  var box=new EditBox(font,left+12,top+240,w-24,20,Component.literal(Ui.t("Palabra")));box.setHint(Component.literal(Ui.t("Palabra")));box.setMaxLength(32);box.setValue(word);box.setResponder(v->word=v);NickScreen.tip(box,Ui.t("Palabra que ningún apodo podrá contener: de 3 a 32 caracteres, letras sin tilde, números o _. Ejemplo: tonto"));addRenderableWidget(box);
  button(left+12,top+264,(w-30)/2,Ui.t("Añadir palabra"),Ui.t("Añade la palabra al filtro; también bloquea versiones con números (0, 1, 3, 4, 5, 7) y con _. Se puede deshacer."),()->send("word_add"));
  button(left+18+(w-30)/2,top+264,(w-30)/2,Ui.t("Quitar palabra"),Ui.t("Quita del filtro la palabra escrita o elegida."),()->send("word_remove"));
 }
 private void send(String operation){var f=new JsonObject();f.addProperty("word",word.trim());PacketDistributor.sendToServer(new ManagerNetwork.Action(token,operation,f.toString()));}
 @Override public void onClose(){PacketDistributor.sendToServer(new ManagerNetwork.Request("nicks",""));}
 @Override protected void renderCanvas(GuiGraphics g,int mx,int my,float dt){panel(g,left,top,w,h);
  g.drawString(font,font.plainSubstrByWidth(Ui.t("Ningún apodo puede contener estas palabras, ni con números."),w-24),left+12,top+30,0xFFAAAAAA);
  NickNotice.draw(g,font,data,left+12,top+196,w-24);
  g.drawCenteredString(font,Ui.t("Página %s de %s",page+1,Math.max(1,(data.getAsJsonArray("words").size()+PER-1)/PER)),left+w/2,top+222,0xFFDDDDDD);
  renderWidgets(g,mx,my,dt);
 }
}
