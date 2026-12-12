package com.ianblk.zianmanager.quest;
import java.util.List;
/** Definición de una misión (config/zianmanager/quests.json, versión 1). Sin dependencias de Minecraft. */
public record Quest(String id,String name,String startNpc,List<Step> steps,List<Reward> rewards,boolean repeatable,long cooldownSeconds){
 /** Un paso: hablar con un NPC y, si hay entregas, llevarle esos objetos. */
 public record Step(String npc,String text,List<Delivery> deliveries){}
 public record Delivery(String item,int count){}
 /** Recompensa: un objeto (item+count) o un comando de la lista blanca (command), nunca los dos. */
 public record Reward(String item,int count,String command){
  public boolean isCommand(){return command!=null&&!command.isEmpty();}
  public static Reward item(String item,int count){return new Reward(item,count,"");}
  public static Reward command(String command){return new Reward("",0,command);}
 }
 public java.util.Set<String> commands(){var out=new java.util.TreeSet<String>();for(var r:rewards)if(r.isCommand())out.add(r.command());return out;}
}
