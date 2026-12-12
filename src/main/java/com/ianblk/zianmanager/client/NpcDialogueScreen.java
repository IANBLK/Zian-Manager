package com.ianblk.zianmanager.client;
import com.google.gson.*;
import com.ianblk.zianmanager.ManagerNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.UUID;
public final class NpcDialogueScreen extends ManagerThemedScreen {
 private final JsonObject data;private int left,top,w,h,scroll,textBottom;
 public NpcDialogueScreen(JsonObject data){super(Component.literal("✦ "+data.get("title").getAsString()+" ✦"));this.data=data;}
 @Override protected void init(){fitViewport(600,360);w=Math.min(390,width-24);h=Math.min(310,height-24);left=(width-w)/2;top=(height-h)/2;var actions=data.getAsJsonArray("actions");int rows=(actions.size()+1)/2,start=top+h-32-rows*24;textBottom=start-10;for(int i=0;i<actions.size();i++){var action=actions.get(i).getAsJsonObject();int col=(w-30)/2;addRenderableWidget(themed(left+12+(i%2)*(col+6),start+(i/2)*24,col,20,Component.literal(label(action)),b->{b.active=false;var chosen=new JsonObject();chosen.addProperty("button",action.get("id").getAsString());PacketDistributor.sendToServer(new ManagerNetwork.Action(UUID.fromString(data.get("token").getAsString()),action.has("trade")?"npc_trade":action.has("quest")?"quest":"npc_command",chosen.toString()));onClose();}));}addRenderableWidget(themed(left+w-90,top+h-28,78,20,Component.translatableWithFallback("ui.zianmanager.4b0816bbd5e9", "Cerrar"),b->onClose()));}
 private static String label(JsonObject action){
  if(!action.has("quest"))return action.get("label").getAsString();
  String name=action.get("label").getAsString();
  return action.get("kind").getAsString().equals("start")?Ui.t("Empezar: %s",name):action.get("deliver").getAsBoolean()?Ui.t("Entregar: %s",name):Ui.t("Continuar: %s",name);
 }
 /** Texto del NPC y, debajo, cada misión que ofrece: el paso actual, su texto y lo que hay que entregar (verde si ya lo tienes, rojo si falta). */
 private net.minecraft.network.chat.MutableComponent body(){
  var out=Component.literal(data.get("text").getAsString());
  if(!data.has("quests"))return out;
  for(var e:data.getAsJsonArray("quests")){
   var q=e.getAsJsonObject();boolean start=q.get("kind").getAsString().equals("start");
   out.append("\n\n").append(Component.literal("✦ "+q.get("name").getAsString()).withStyle(net.minecraft.ChatFormatting.GOLD));
   if(start){out.append("\n").append(Component.literal(Ui.t("Misión nueva: pulsa el botón para empezarla.")).withStyle(net.minecraft.ChatFormatting.GRAY));continue;}
   out.append("\n").append(Component.literal(Ui.t("Paso %s de %s",q.get("number").getAsInt(),q.get("of").getAsInt())).withStyle(net.minecraft.ChatFormatting.GRAY));
   if(!q.get("text").getAsString().isBlank())out.append("\n").append(Component.literal(q.get("text").getAsString()));
   for(var i:q.getAsJsonArray("items")){var d=i.getAsJsonObject();int need=d.get("count").getAsInt(),have=d.get("have").getAsInt();
    out.append("\n").append(Component.literal(Ui.t("Entrega: %s × %s (tienes %s)",QuestScreenBase.number(need),QuestScreenBase.itemName(d.get("item").getAsString()).getString(),QuestScreenBase.number(have))).withStyle(have>=need?net.minecraft.ChatFormatting.GREEN:net.minecraft.ChatFormatting.RED));}
  }
  return out;
 }
 @Override public boolean canvasMouseScrolled(double x,double y,double dx,double dy){var lines=font.split(body(),w-24);scroll=Math.max(0,Math.min(Math.max(0,lines.size()-Math.max(1,(textBottom-top-38)/font.lineHeight)),scroll-(int)dy));return true;}
 @Override protected void renderCanvas(GuiGraphics g,int mx,int my,float dt){panel(g,left,top,w,h);var lines=font.split(body(),w-24);canvasScissor(g,left+12,top+38,left+w-12,textBottom);for(int i=scroll;i<lines.size();i++)g.drawString(font,lines.get(i),left+12,top+38+(i-scroll)*font.lineHeight,0xFFDDDDDD);g.disableScissor();renderWidgets(g,mx,my,dt);}
}
