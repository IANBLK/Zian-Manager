package com.ianblk.zianmanager.quest;
import com.google.gson.*;
import java.util.*;
/** Lectura y escritura de quests.json (versión 1). Cualquier forma inesperada lanza IllegalArgumentException (el archivo se trata como dañado). */
public final class QuestJson{
 public static final int VERSION=1;
 private QuestJson(){}
 private static String str(JsonObject o,String key,String fallback){if(!o.has(key)||o.get(key).isJsonNull())return fallback;if(!o.get(key).isJsonPrimitive())throw new IllegalArgumentException(key);return o.get(key).getAsString();}
 private static long num(JsonObject o,String key,long fallback){return o.has(key)&&!o.get(key).isJsonNull()?o.get(key).getAsLong():fallback;}
 private static JsonArray arr(JsonObject o,String key){return o.has(key)&&!o.get(key).isJsonNull()?o.getAsJsonArray(key):new JsonArray();}
 public static Quest quest(JsonObject o){
  var steps=new ArrayList<Quest.Step>();
  for(var e:arr(o,"steps")){var s=e.getAsJsonObject();var d=new ArrayList<Quest.Delivery>();for(var x:arr(s,"deliveries")){var y=x.getAsJsonObject();d.add(new Quest.Delivery(str(y,"item",""),(int)Math.max(Integer.MIN_VALUE,Math.min(Integer.MAX_VALUE,num(y,"count",0)))));}steps.add(new Quest.Step(str(s,"npc",""),str(s,"text",""),List.copyOf(d)));}
  var rewards=new ArrayList<Quest.Reward>();
  for(var e:arr(o,"rewards")){var r=e.getAsJsonObject();rewards.add(new Quest.Reward(str(r,"item",""),(int)Math.max(Integer.MIN_VALUE,Math.min(Integer.MAX_VALUE,num(r,"count",0))),str(r,"command","")));}
  return new Quest(str(o,"id",""),str(o,"name",""),str(o,"startNpc",""),List.copyOf(steps),List.copyOf(rewards),o.has("repeatable")&&o.get("repeatable").getAsBoolean(),num(o,"cooldownSeconds",0));
 }
 public static JsonObject json(Quest q){
  var o=new JsonObject();o.addProperty("id",q.id());o.addProperty("name",q.name());o.addProperty("startNpc",q.startNpc());o.addProperty("repeatable",q.repeatable());o.addProperty("cooldownSeconds",q.cooldownSeconds());
  var steps=new JsonArray();for(var s:q.steps()){var j=new JsonObject();j.addProperty("npc",s.npc());j.addProperty("text",s.text());var d=new JsonArray();for(var x:s.deliveries()){var y=new JsonObject();y.addProperty("item",x.item());y.addProperty("count",x.count());d.add(y);}j.add("deliveries",d);steps.add(j);}o.add("steps",steps);
  var rewards=new JsonArray();for(var r:q.rewards()){var j=new JsonObject();if(r.isCommand())j.addProperty("command",r.command());else{j.addProperty("item",r.item());j.addProperty("count",r.count());}rewards.add(j);}o.add("rewards",rewards);
  return o;
 }
 /** Archivo completo → misiones por id (en orden). Id repetido o con forma inválida = archivo dañado. */
 public static LinkedHashMap<String,Quest> parse(JsonObject root){
  var out=new LinkedHashMap<String,Quest>();
  try{
   for(var e:arr(root,"quests")){var q=quest(e.getAsJsonObject());if(!QuestRules.validate(q,QuestRules.Context.LENIENT).isEmpty()||out.put(q.id(),q)!=null)throw new IllegalArgumentException("misión inválida o repetida: "+q.id());}
  }catch(RuntimeException error){throw new IllegalArgumentException("quests.json ilegible",error);}
  return out;
 }
 public static String toJson(Map<String,Quest> quests){
  var root=new JsonObject();root.addProperty("version",VERSION);var list=new JsonArray();new TreeMap<>(quests).values().forEach(q->list.add(json(q)));root.add("quests",list);
  return com.ianblk.zianmanager.core.AtomicJson.GSON.toJson(root);
 }
}
