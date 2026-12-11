package com.ianblk.zianmanager.client;
import com.google.gson.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Un paso del borrador: NPC, texto que ve el jugador y objetos a entregar (se toman de la mano). */
final class QuestStepScreen extends QuestScreenBase{
 private final Screen parent;private final JsonObject quest,step;private final int index;private final JsonArray npcs;
 QuestStepScreen(Screen parent,JsonObject quest,int index,JsonArray npcs){super(Component.literal(Ui.t("Paso %s",index+1)));this.parent=parent;this.quest=quest;this.index=index;step=quest.getAsJsonArray("steps").get(index).getAsJsonObject();this.npcs=npcs;}
 private String npcName(String id){for(var e:npcs){var o=e.getAsJsonObject();if(o.get("id").getAsString().equals(id))return o.get("name").getAsString();}return "";}
 @Override protected void init(){layout();
  String shown=npcName(step.get("npc").getAsString());
  button(left+12,top+56,w-24,shown.isEmpty()?Ui.t("Sin seleccionar"):font.plainSubstrByWidth(shown,w-40),Ui.t("El personaje con el que se resuelve este paso. Elígelo de la lista."),()->minecraft.setScreen(new ChoiceScreen(this,Ui.t("Elegir NPC del paso"),npcs,false,v->{step.addProperty("npc",v);minecraft.setScreen(this);})));
  var text=new MultiLineEditBox(font,left+12,top+96,w-24,52,Component.literal(Ui.t("Lo que el NPC le dice al jugador en este paso…")),Component.literal(Ui.t("Texto del paso")));
  text.setCharacterLimit(400);text.setValue(step.get("text").getAsString());text.setValueListener(v->step.addProperty("text",v));NickScreen.tip(text,Ui.t("Hasta 400 caracteres. Se muestra en el diálogo del NPC mientras el jugador está en este paso."));addRenderableWidget(text);
  var deliveries=step.getAsJsonArray("deliveries");int col=(w-30)/2;
  for(int i=0;i<deliveries.size();i++){int index=i;var d=deliveries.get(i).getAsJsonObject();
   button(left+12+(i%2)*(col+6),top+172+(i/2)*22,col,number(d.get("count").getAsInt())+" × "+font.plainSubstrByWidth(itemName(d.get("item").getAsString()).getString(),col-40),Ui.t("Pulsa para quitar esta entrega."),()->confirm(Ui.t("¿Quitar entrega?"),Ui.t("Se quita solo esta entrega del paso."),()->{deliveries.remove(index);minecraft.setScreen(this);}));}
  int third=(w-36)/3;
  button(left+12,top+h-28,third,Ui.t("Añadir de la mano"),Ui.t("Añade como entrega el objeto que sostienes, con la cantidad de tu mano (máximo 8 entregas; repetir el objeto cambia su cantidad)."),()->{var o=hand();if(o==null)return;
   for(int i=0;i<deliveries.size();i++)if(deliveries.get(i).getAsJsonObject().get("item").getAsString().equals(o.get("item").getAsString())){deliveries.set(i,o);rebuildWidgets();return;}
   if(deliveries.size()<8)deliveries.add(o);else local=Ui.t("Un paso admite como máximo 8 entregas.");rebuildWidgets();});
  var remove=button(left+18+third,top+h-28,third,Ui.t("Quitar paso…"),Ui.t("Borra este paso de la misión (la misión necesita al menos uno)."),()->confirm(Ui.t("¿Quitar paso?"),Ui.t("Se borra este paso y sus entregas. Los siguientes suben un puesto."),()->{quest.getAsJsonArray("steps").remove(index);minecraft.setScreen(parent);}));remove.active=quest.getAsJsonArray("steps").size()>1;
  button(left+24+2*third,top+h-28,third,Ui.t("Volver"),Ui.t("Vuelve a la lista de pasos."),this::onClose);
 }
 @Override public void onClose(){minecraft.setScreen(parent);}
 @Override protected void renderCanvas(GuiGraphics g,int mx,int my,float dt){panel(g,left,top,w,h);
  label(g,Ui.t("NPC de este paso"),left+12,top+44);label(g,Ui.t("Texto del paso"),left+12,top+84);label(g,Ui.t("Entregas: objetos que el jugador debe llevar a este NPC"),left+12,top+158);
  drawLocal(g,top+30);renderWidgets(g,mx,my,dt);
 }
}
