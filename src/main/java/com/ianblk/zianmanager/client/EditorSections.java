package com.ianblk.zianmanager.client;
import java.util.*;
/** Semantic groups shared by presentation and coverage checks. */
public final class EditorSections {
 private EditorSections(){}
 /** Los nombres de pestaña de groups() son identificadores internos (en español); esto es solo la etiqueta que se dibuja. */
 public static String tabLabel(String id){return Ui.t(id);}
 public static Map<String,List<String>> groups(String type){var m=new LinkedHashMap<String,List<String>>();switch(type){
  case "mob"->{m.put("Básico",List.of("name","entity","boss","loot"));m.put("Combate",List.of("health","damage","armor","toughness","knockback"));m.put("Equipo",List.of("slot"));m.put("Efectos",List.of());m.put("Avanzado",List.of("id","effects"));}
  case "loot"->{m.put("Tabla",List.of("id","category","rolls"));m.put("Objetos",List.of("weight","min","max"));m.put("Avanzado",List.of("table"));}
  case "zone"->{m.put("General",List.of("id","name","team","enabled"));m.put("Ubicación",List.of());m.put("Tamaño",List.of("radiusX","radiusZ","above","below"));m.put("Oleadas",List.of("waves","pauseSeconds","respawnSeconds","completionLoot"));}
  case "entrance"->{m.put("Dungeon",List.of("id","name"));m.put("Puntos",List.of("pointName","pointId"));}
  case "npc"->{m.put("Apariencia",List.of("name","skin"));m.put("Diálogo",List.of("text"));m.put("Acción",List.of("button","command","cooldownSeconds","entrance"));}
  case "time"->{m.put("Mundos",List.of("enabled","worlds","timezone"));m.put("DEFAULT",List.of("defaultWeekday","defaultWeekend"));m.put("VIP",List.of("vipWeekday","vipWeekend","vipPermission"));m.put("Salida",List.of("exitCommand","bypassPermission"));m.put("Rangos",List.of());m.put("Mensajes",List.of("resetMessage","exhaustedMessage","warningMessage"));m.put("Pantalla",List.of("hudEnabled","hudX","hudY","hudTitle"));}
  case "vault"->{m.put("Ajustes",List.of("enabled","normalMinutes","ominousMinutes"));m.put("Mi espera",List.of("adjustMinutes"));}
  case "chest"->m.put("Cofre",List.of("loot","noCooldown","minutes"));
 }return Collections.unmodifiableMap(m);}
 public static String title(String type){return switch(type){case "entrances"->Ui.t("Entradas de dungeon");case "entrance"->Ui.t("Configurar entradas");case "vault"->Ui.t("Bóvedas vanilla");case "root"->"Zian Manager";case "nicks"->Ui.t("Apodos");case "quests"->Ui.t("Misiones");case "streamer"->Ui.t("Streamer");case "skins"->Ui.t("Skins");case "times"->Ui.t("Tiempos por mundo");case "time"->Ui.t("Configurar tiempo diario");case "mobs"->Ui.t("Mobs y jefes");case "lootlist"->Ui.t("Recompensas de cofres");case "zones"->Ui.t("Zonas de dungeon");case "npcs"->Ui.t("Personajes y diálogos");case "chests"->Ui.t("Cofres de dungeon");case "mob"->Ui.t("Editar mob o jefe");case "loot"->Ui.t("Editar recompensas");case "zone"->Ui.t("Editar zona");case "npc"->Ui.t("Editar personaje");case "chest"->Ui.t("Configurar cofre");case "claim"->Ui.t("Tus recompensas");default->"Zian Manager";};}
}
