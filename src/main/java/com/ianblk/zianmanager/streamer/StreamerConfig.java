package com.ianblk.zianmanager.streamer;
import com.google.gson.*;
import com.ianblk.zianmanager.core.AtomicJson;
import com.ianblk.zianmanager.nick.NickProblem;
import com.ianblk.zianmanager.quest.CommandList;
import java.util.*;
import java.util.function.IntUnaryOperator;
import java.util.function.Predicate;
/** Configuración del modo streamer (config/zianmanager/streamer.json, versión 1). Sin Minecraft. Un drop es un objeto con cantidad o un comando de la lista blanca, con peso para el sorteo. */
public record StreamerConfig(boolean enabled,String channel,int intervalMinutes,boolean announce,boolean nightVision,List<Drop> drops){
 public static final int VERSION=1,MIN_INTERVAL=1,MAX_INTERVAL=1440,DEFAULT_INTERVAL=30,MAX_DROPS=100,MAX_COUNT=2304,MAX_WEIGHT=1000;
 public static final String NAME="streamer.json",DEFAULT_CHANNEL="zianblk";
 /** item+count o command (uno solo de los dos). */
 public record Drop(String id,int weight,String item,int count,String command){
  public boolean isCommand(){return command!=null&&!command.isEmpty();}
  public static Drop item(String id,int weight,String item,int count){return new Drop(id,weight,item,count,"");}
  public static Drop command(String id,int weight,String command){return new Drop(id,weight,"",0,command);}
 }
 public StreamerConfig{drops=List.copyOf(drops);}
 public static StreamerConfig defaults(){return new StreamerConfig(false,DEFAULT_CHANNEL,DEFAULT_INTERVAL,true,true,List.of());}
 public StreamerConfig with(boolean enabled,int interval,boolean announce,boolean nightVision){return new StreamerConfig(enabled,channel,interval,announce,nightVision,drops);}
 public StreamerConfig withDrops(List<Drop> next){return new StreamerConfig(enabled,channel,intervalMinutes,announce,nightVision,next);}
 public Set<String> commands(){var out=new TreeSet<String>();for(var d:drops)if(d.isCommand())out.add(d.command());return out;}
 public long intervalSeconds(){return intervalMinutes*60L;}
 static boolean validId(String id){return id!=null&&id.matches("[a-z0-9_]{1,24}");}
 static boolean validChannel(String c){return c!=null&&c.matches("[a-z0-9_]{3,25}");}
 /** Lee y valida la estructura; IllegalArgumentException si algo no cuadra (el archivo se trata como dañado). */
 public static StreamerConfig parse(JsonObject json){
  boolean enabled=json.has("enabled")&&json.get("enabled").getAsBoolean();
  String channel=json.has("channel")?json.get("channel").getAsString():DEFAULT_CHANNEL;
  int interval=json.has("intervalMinutes")?json.get("intervalMinutes").getAsInt():DEFAULT_INTERVAL;
  boolean announce=!json.has("announce")||json.get("announce").getAsBoolean(),night=!json.has("nightVision")||json.get("nightVision").getAsBoolean();
  if(!validChannel(channel))throw new IllegalArgumentException("canal inválido");
  if(interval<MIN_INTERVAL||interval>MAX_INTERVAL)throw new IllegalArgumentException("intervalo fuera de rango");
  var drops=new ArrayList<Drop>();var ids=new HashSet<String>();
  if(json.has("drops"))for(var e:json.getAsJsonArray("drops")){
   var o=e.getAsJsonObject();String id=o.get("id").getAsString();int weight=o.get("weight").getAsInt();
   String item=o.has("item")?o.get("item").getAsString():"",command=o.has("command")?o.get("command").getAsString():"";int count=o.has("count")?o.get("count").getAsInt():0;
   if(!validId(id)||!ids.add(id)||weight<1||weight>MAX_WEIGHT)throw new IllegalArgumentException("drop inválido");
   if(command.isEmpty()){if(item.isEmpty()||item.length()>100||count<1||count>MAX_COUNT)throw new IllegalArgumentException("drop inválido");}
   else if(!item.isEmpty()||CommandList.problem(command)!=null)throw new IllegalArgumentException("drop inválido");
   drops.add(new Drop(id,weight,item,count,command));
  }
  if(drops.size()>MAX_DROPS)throw new IllegalArgumentException("demasiados drops");
  return new StreamerConfig(enabled,channel,interval,announce,night,drops);
 }
 public String toJson(){
  var root=new JsonObject();root.addProperty("version",VERSION);root.addProperty("enabled",enabled);root.addProperty("channel",channel);root.addProperty("intervalMinutes",intervalMinutes);root.addProperty("announce",announce);root.addProperty("nightVision",nightVision);
  var a=new JsonArray();
  for(var d:drops){var o=new JsonObject();o.addProperty("id",d.id());o.addProperty("weight",d.weight());if(d.isCommand())o.addProperty("command",d.command());else{o.addProperty("item",d.item());o.addProperty("count",d.count());}a.add(o);}
  root.add("drops",a);return AtomicJson.GSON.toJson(root);
 }
 /** Validación al guardar desde la GUI o los comandos: ajena a la estructura, mira qué objetos existen y qué comandos permite la lista blanca. null si todo vale. */
 public NickProblem problem(Predicate<String> itemExists,Predicate<String> commandAllowed){
  if(!validChannel(channel))return NickProblem.of("zianmanager.streamer.err.channel","El canal no es válido: de 3 a 25 letras minúsculas, números o guiones bajos.");
  if(intervalMinutes<MIN_INTERVAL||intervalMinutes>MAX_INTERVAL)return NickProblem.of("zianmanager.streamer.err.interval","El intervalo debe estar entre 1 y 1440 minutos (por defecto 30).");
  if(drops.size()>MAX_DROPS)return NickProblem.of("zianmanager.streamer.err.drop_full","Ya hay 100 drops; quita alguno antes.");
  var ids=new HashSet<String>();
  for(var d:drops){
   if(!validId(d.id())||!ids.add(d.id())||d.weight()<1||d.weight()>MAX_WEIGHT||(d.isCommand()?!d.item().isEmpty()||CommandList.problem(d.command())!=null:d.item().isEmpty()||d.count()<1||d.count()>MAX_COUNT))return NickProblem.of("zianmanager.streamer.err.drop_bad","Un drop no es válido: usa un objeto o un comando de la lista blanca, con peso de 1 a 1000 y cantidad de 1 a 2304.");
   if(d.isCommand()){if(!commandAllowed.test(d.command()))return NickProblem.of("zianmanager.streamer.err.drop_cmd","El comando «%s» no está en la lista blanca de comandos.",d.command());}
   else if(!itemExists.test(d.item()))return NickProblem.of("zianmanager.streamer.err.drop_item","El objeto %s no existe en este servidor.",d.item());
  }
  return null;
 }
 /** Sorteo con pesos: rnd.applyAsInt(total) debe dar un número en [0,total). null si no hay drops. */
 public Drop pick(IntUnaryOperator rnd){
  int total=0;for(var d:drops)total+=d.weight();if(total<=0)return null;
  int r=rnd.applyAsInt(total);for(var d:drops){if(r<d.weight())return d;r-=d.weight();}
  return drops.get(drops.size()-1);
 }
}
