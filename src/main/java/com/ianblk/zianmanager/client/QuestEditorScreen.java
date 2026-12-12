package com.ianblk.zianmanager.client;
import com.google.gson.*;
import com.ianblk.zianmanager.ManagerNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.UUID;

/** Admin: datos generales de una misión. El borrador vive en el cliente y solo se envía al pulsar Guardar; el servidor lo valida y lo guarda. */
public final class QuestEditorScreen extends QuestScreenBase{
 private final JsonObject data,quest;private final UUID token;private final boolean isNew;private String cooldownText;
 public QuestEditorScreen(JsonObject data){super(Component.literal((data.get("isNew").getAsBoolean()?Ui.t("Nueva misión"):Ui.t("Editar misión"))));this.data=data;quest=data.getAsJsonObject("quest");token=UUID.fromString(data.get("token").getAsString());isNew=data.get("isNew").getAsBoolean();cooldownText=quest.get("cooldownSeconds").getAsString();}
 private String npcName(String id){for(var e:data.getAsJsonArray("npcs")){var o=e.getAsJsonObject();if(o.get("id").getAsString().equals(id))return o.get("name").getAsString();}return "";}
 private boolean repeatable(){return quest.get("repeatable").getAsBoolean();}
 @Override protected void init(){layout();int col=(w-36)/2,x1=left+12,x2=left+24+col;
  var id=box(x1,top+56,col,Ui.t("Id"),Ui.t("Identificador interno, de 1 a 32 letras minúsculas sin tilde, números o _. No se puede cambiar después. Ejemplo: guardian_1"),quest.get("id").getAsString(),32,v->quest.addProperty("id",v));id.setEditable(isNew);
  box(x2,top+56,col,Ui.t("Nombre"),Ui.t("Nombre que ven los jugadores, hasta 48 caracteres. Ejemplo: El guardián del puente"),quest.get("name").getAsString(),48,v->quest.addProperty("name",v));
  String shown=npcName(quest.get("startNpc").getAsString());
  button(x1,top+96,w-24,shown.isEmpty()?Ui.t("Sin seleccionar"):font.plainSubstrByWidth(shown,w-40),Ui.t("El personaje con el que el jugador empieza la misión, desde su diálogo. Elígelo de la lista."),()->minecraft.setScreen(new ChoiceScreen(this,Ui.t("Elegir NPC de inicio"),data.getAsJsonArray("npcs"),false,v->{quest.addProperty("startNpc",v);minecraft.setScreen(this);})));
  button(x1,top+136,col,repeatable()?Ui.t("Repetible: sí"):Ui.t("Repetible: no"),Ui.t("Si es repetible, el jugador puede volver a hacerla tras la espera. Si no, solo una vez."),()->{quest.addProperty("repeatable",!repeatable());rebuildWidgets();});
  var wait=box(x2,top+136,col,Ui.t("Espera (segundos)"),Ui.t("Segundos que debe esperar para repetirla, de 0 a 2.592.000 (30 días). Ejemplo: 3600 = 1 hora"),cooldownText,7,v->{cooldownText=v;if(v.matches("\\d{1,7}"))quest.addProperty("cooldownSeconds",Long.parseLong(v));});wait.setEditable(repeatable());
  button(x1,top+176,col,Ui.t("Pasos (%s)…",quest.getAsJsonArray("steps").size()),Ui.t("Los pasos en orden: con qué NPC hablar, qué decirle y qué entregarle."),()->minecraft.setScreen(new QuestStepsScreen(this,quest,data.getAsJsonArray("npcs"))));
  button(x2,top+176,col,Ui.t("Recompensas (%s)…",quest.getAsJsonArray("rewards").size()),Ui.t("Objetos y comandos que recibe el jugador al terminar el último paso."),()->minecraft.setScreen(new QuestRewardsScreen(this,quest,data.getAsJsonArray("commands"),data.get("canCommands").getAsBoolean())));
  int third=(w-36)/3;
  button(x1,top+h-28,third,Ui.t("Guardar"),Ui.t("Comprueba la misión y la guarda. Si algo falla, el aviso dice cómo arreglarlo y no se pierde lo escrito."),this::save);
  var delete=button(x1+third+6,top+h-28,third,Ui.t("Eliminar…"),Ui.t("Borra la misión. Se puede deshacer desde la lista de misiones."),()->confirm(Ui.t("¿Eliminar misión?"),Ui.t("Los jugadores que la tengan en marcha dejarán de verla. Podrás deshacerlo desde la lista."),()->PacketDistributor.sendToServer(new ManagerNetwork.Action(token,"delete","{}"))));delete.active=!isNew;
  button(x1+2*(third+6),top+h-28,third,Ui.t("Volver"),Ui.t("Vuelve a la lista sin guardar."),this::onClose);
 }
 private void save(){
  if(!cooldownText.matches("\\d{1,7}")){local=Ui.t("La espera debe ser un número de segundos, sin letras.");return;}
  local="";var f=new JsonObject();f.add("quest",quest);PacketDistributor.sendToServer(new ManagerNetwork.Action(token,"save",f.toString()));
 }
 @Override public void onClose(){PacketDistributor.sendToServer(new ManagerNetwork.Request("quests",""));}
 @Override protected void renderCanvas(GuiGraphics g,int mx,int my,float dt){panel(g,left,top,w,h);int col=(w-36)/2;
  label(g,Ui.t("Id"),left+12,top+44);label(g,Ui.t("Nombre"),left+24+col,top+44);label(g,Ui.t("NPC de inicio"),left+12,top+84);label(g,Ui.t("Repetición"),left+12,top+124);label(g,Ui.t("Contenido"),left+12,top+164);
  NickNotice.draw(g,font,data,left+12,top+210,w-24);drawLocal(g,top+224);
  renderWidgets(g,mx,my,dt);
 }
}
