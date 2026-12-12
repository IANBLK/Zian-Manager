package com.ianblk.zianmanager.client;
import com.google.gson.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Recompensas del borrador (hasta 12): objetos de la mano y comandos elegidos de la lista blanca. El servidor vuelve a comprobar el permiso al guardar. */
final class QuestRewardsScreen extends QuestScreenBase{
 private final Screen parent;private final JsonObject quest;private final JsonArray commands;private final boolean canCommands;
 QuestRewardsScreen(Screen parent,JsonObject quest,JsonArray commands,boolean canCommands){super(Component.literal(Ui.t("Recompensas")));this.parent=parent;this.quest=quest;this.commands=commands;this.canCommands=canCommands;}
 @Override protected void init(){layout();var rewards=quest.getAsJsonArray("rewards");int col=(w-30)/2;
  for(int i=0;i<rewards.size();i++){int index=i;var r=rewards.get(i).getAsJsonObject();boolean cmd=r.has("command");
   String text=cmd?"⚙ "+r.get("command").getAsString():number(r.get("count").getAsInt())+" × "+itemName(r.get("item").getAsString()).getString();
   button(left+12+(i%2)*(col+6),top+46+(i/2)*22,col,font.plainSubstrByWidth(text,col-10),cmd?Ui.t("Comando de la lista blanca. Pulsa para quitarlo."):Ui.t("Pulsa para quitar esta recompensa."),()->confirm(Ui.t("¿Quitar recompensa?"),Ui.t("Se quita solo esta recompensa."),()->{rewards.remove(index);minecraft.setScreen(this);}));}
  int third=(w-36)/3;
  button(left+12,top+h-28,third,Ui.t("Añadir de la mano"),Ui.t("Añade como recompensa el objeto que sostienes, con la cantidad de tu mano. Si no cabe en el inventario, cae al suelo junto al jugador."),()->{var o=hand();if(o==null)return;if(rewards.size()>=12){local=Ui.t("Una misión admite como máximo 12 recompensas.");return;}rewards.add(o);rebuildWidgets();});
  var add=button(left+18+third,top+h-28,third,Ui.t("Añadir comando…"),canCommands?Ui.t("Elige un comando de la lista blanca. Se ejecuta como consola con {player} = jugador. Solo OP de nivel 4."):Ui.t("Solo un OP de nivel 4 puede añadir o cambiar recompensas de tipo comando."),()->minecraft.setScreen(new ChoiceScreen(this,Ui.t("Comandos permitidos"),commands,false,v->{var o=new JsonObject();o.addProperty("command",v);if(rewards.size()<12)rewards.add(o);minecraft.setScreen(this);})));add.active=canCommands&&commands.size()>0&&rewards.size()<12;
  button(left+24+2*third,top+h-28,third,Ui.t("Volver"),Ui.t("Vuelve a la misión. Los cambios se guardan al pulsar Guardar allí."),this::onClose);
 }
 @Override public void onClose(){minecraft.setScreen(parent);}
 @Override protected void renderCanvas(GuiGraphics g,int mx,int my,float dt){panel(g,left,top,w,h);
  g.drawString(font,font.plainSubstrByWidth(Ui.t("Se entregan al terminar el último paso."),w-24),left+12,top+30,0xFFAAAAAA);
  if(!canCommands)g.drawString(font,font.plainSubstrByWidth(Ui.t("Los comandos exigen OP de nivel 4."),w-24),left+12,top+h-42,0xFFF7E2AC);
  drawLocal(g,top+h-54);renderWidgets(g,mx,my,dt);
 }
}
