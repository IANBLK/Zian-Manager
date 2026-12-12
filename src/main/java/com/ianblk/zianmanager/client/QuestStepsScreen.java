package com.ianblk.zianmanager.client;
import com.google.gson.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Lista de pasos del borrador (hasta 16): elegir uno para editarlo o añadir otro al final. */
final class QuestStepsScreen extends QuestScreenBase{
 private static final int PER=6;
 private final Screen parent;private final JsonObject quest;private final JsonArray npcs;private int page;
 QuestStepsScreen(Screen parent,JsonObject quest,JsonArray npcs){super(Component.literal(Ui.t("Pasos de la misión")));this.parent=parent;this.quest=quest;this.npcs=npcs;}
 private String npcName(String id){for(var e:npcs){var o=e.getAsJsonObject();if(o.get("id").getAsString().equals(id))return o.get("name").getAsString();}return Ui.t("Sin NPC");}
 @Override protected void init(){layout();var steps=quest.getAsJsonArray("steps");int pages=Math.max(1,(steps.size()+PER-1)/PER);page=Math.min(page,pages-1);
  for(int i=page*PER;i<Math.min(steps.size(),(page+1)*PER);i++){int index=i;var s=steps.get(i).getAsJsonObject();int deliveries=s.getAsJsonArray("deliveries").size();
   String name=npcName(s.get("npc").getAsString());int cut=name.indexOf(" · ");
   String full=(i+1)+". "+(cut<0?name:name.substring(0,cut))+(deliveries>0?" · "+(deliveries==1?Ui.t("1 entrega"):Ui.t("%s entregas",deliveries)):"")+" · "+s.get("text").getAsString().replace('\n',' ');String help=Ui.t("Pulsa para editar este paso: NPC, texto y entregas.");
   var row=button(left+12,top+46+(i-page*PER)*24,w-24,fit(full,w-24-12),help,()->minecraft.setScreen(new QuestStepScreen(this,quest,index,npcs)));
   if(!fit(full,w-24-12).equals(full))NickScreen.tip(row,full+"\n"+help);}
  button(left+12,top+216,30,"<",Ui.t("Página anterior."),()->{page--;rebuildWidgets();}).active=page>0;
  button(left+46,top+216,30,">",Ui.t("Página siguiente."),()->{page++;rebuildWidgets();}).active=page+1<pages;
  button(left+80,top+216,w-80-12-((w-24)/3)-6,Ui.t("Añadir paso"),Ui.t("Añade un paso al final (máximo 16). Luego elige su NPC."),()->{var s=new JsonObject();s.addProperty("npc","");s.addProperty("text","");s.add("deliveries",new JsonArray());steps.add(s);page=(steps.size()-1)/PER;rebuildWidgets();}).active=steps.size()<16;
  int vw=(w-24)/3;button(left+w-12-vw,top+216,vw,Ui.t("Volver"),Ui.t("Vuelve a la misión. Los cambios se guardan al pulsar Guardar allí."),this::onClose);
 }
 @Override public void onClose(){minecraft.setScreen(parent);}
 @Override protected void renderCanvas(GuiGraphics g,int mx,int my,float dt){panel(g,left,top,w,h);
  g.drawString(font,font.plainSubstrByWidth(Ui.t("Cada paso se resuelve hablando con su NPC, en este orden."),w-24),left+12,top+30,0xFFAAAAAA);
  renderWidgets(g,mx,my,dt);
 }
}
