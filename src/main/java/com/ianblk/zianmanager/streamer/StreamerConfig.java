package com.ianblk.zianmanager.streamer;
import com.google.gson.*;
import com.ianblk.zianmanager.core.AtomicJson;
import com.ianblk.zianmanager.nick.NickProblem;
import com.ianblk.zianmanager.quest.CommandList;
import java.util.*;
import java.util.function.IntUnaryOperator;
import java.util.function.Predicate;
/**
 * Configuración del modo streamer (config/zianmanager/streamer.json, versión 1). Sin Minecraft.
 * Un drop es un objeto con cantidad o un comando de la lista blanca. drops: sorteo con pesos (común a todos los canales); fixed: premios que se dan siempre
 * en cada intervalo; redemptions: canje de puntos del canal (título exacto) -> premio. En fixed y redemptions el peso no se usa (1).
 */
public record StreamerConfig(boolean enabled,String channel,int intervalMinutes,int dropChance,boolean announce,boolean nightVision,List<Drop> drops,List<Drop> fixed,List<Redemption> redemptions){
 public static final int VERSION=1,MIN_INTERVAL=1,MAX_INTERVAL=1440,DEFAULT_INTERVAL=30,MAX_DROPS=100,MAX_FIXED=20,MAX_REDEMPTIONS=50,MAX_COUNT=2304,MAX_WEIGHT=1000,MAX_TITLE=60;
 public static final String NAME="streamer.json",DEFAULT_CHANNEL="zianblk";
 /** item+count o command (uno solo de los dos). */
 public record Drop(String id,int weight,String item,int count,String command){
  public boolean isCommand(){return command!=null&&!command.isEmpty();}
  public static Drop item(String id,int weight,String item,int count){return new Drop(id,weight,item,count,"");}
  public static Drop command(String id,int weight,String command){return new Drop(id,weight,"",0,command);}
 }
 public record Redemption(String title,Drop reward){}
 public StreamerConfig{drops=List.copyOf(drops);fixed=List.copyOf(fixed);redemptions=List.copyOf(redemptions);}
 public static StreamerConfig defaults(){return new StreamerConfig(false,DEFAULT_CHANNEL,DEFAULT_INTERVAL,100,true,true,List.of(),List.of(),List.of());}
 public StreamerConfig with(boolean enabled,int interval,boolean announce,boolean nightVision){return new StreamerConfig(enabled,channel,interval,dropChance,announce,nightVision,drops,fixed,redemptions);}
 public StreamerConfig withChance(int chance){return new StreamerConfig(enabled,channel,intervalMinutes,chance,announce,nightVision,drops,fixed,redemptions);}
 public StreamerConfig withDrops(List<Drop> next){return new StreamerConfig(enabled,channel,intervalMinutes,dropChance,announce,nightVision,next,fixed,redemptions);}
 public StreamerConfig withFixed(List<Drop> next){return new StreamerConfig(enabled,channel,intervalMinutes,dropChance,announce,nightVision,drops,next,redemptions);}
 public StreamerConfig withRedemptions(List<Redemption> next){return new StreamerConfig(enabled,channel,intervalMinutes,dropChance,announce,nightVision,drops,fixed,next);}
 /** Todos los comandos que usa algún premio (para la lista blanca compartida con las misiones). */
 public Set<String> commands(){
  var out=new TreeSet<String>();
  for(var d:drops)if(d.isCommand())out.add(d.command());
  for(var d:fixed)if(d.isCommand())out.add(d.command());
  for(var r:redemptions)if(r.reward().isCommand())out.add(r.reward().command());
  return out;
 }
 public long intervalSeconds(){return intervalMinutes*60L;}
 static boolean validId(String id){return id!=null&&id.matches("[a-z0-9_]{1,24}");}
 static boolean validChannel(String c){return c!=null&&c.matches("[a-z0-9_]{3,25}");}
 static boolean validTitle(String t){return t!=null&&!t.isBlank()&&t.equals(t.trim())&&t.length()<=MAX_TITLE&&t.chars().noneMatch(Character::isISOControl);}
 private static boolean dropShape(Drop d,boolean weighted){
  if(!validId(d.id())||(weighted&&(d.weight()<1||d.weight()>MAX_WEIGHT)))return false;
  if(d.isCommand())return d.item().isEmpty()&&CommandList.problem(d.command())==null;
  return !d.item().isEmpty()&&d.item().length()<=100&&d.count()>=1&&d.count()<=MAX_COUNT;
 }
 private static Drop readDrop(JsonObject o,boolean weighted){
  String item=o.has("item")?o.get("item").getAsString():"",command=o.has("command")?o.get("command").getAsString():"";
  var d=new Drop(o.get("id").getAsString(),weighted?o.get("weight").getAsInt():1,item,o.has("count")?o.get("count").getAsInt():0,command);
  if(!dropShape(d,weighted))throw new IllegalArgumentException("drop inválido");return d;
 }
 private static JsonObject writeDrop(Drop d,boolean weighted){
  var o=new JsonObject();o.addProperty("id",d.id());if(weighted)o.addProperty("weight",d.weight());
  if(d.isCommand())o.addProperty("command",d.command());else{o.addProperty("item",d.item());o.addProperty("count",d.count());}return o;
 }
 /** Lee y valida la estructura; IllegalArgumentException si algo no cuadra (el archivo se trata como dañado). Lo que falta toma el valor por defecto. */
 public static StreamerConfig parse(JsonObject json){
  boolean enabled=json.has("enabled")&&json.get("enabled").getAsBoolean();
  String channel=json.has("channel")?json.get("channel").getAsString():DEFAULT_CHANNEL;
  int interval=json.has("intervalMinutes")?json.get("intervalMinutes").getAsInt():DEFAULT_INTERVAL,chance=json.has("dropChance")?json.get("dropChance").getAsInt():100;
  boolean announce=!json.has("announce")||json.get("announce").getAsBoolean(),night=!json.has("nightVision")||json.get("nightVision").getAsBoolean();
  if(!validChannel(channel))throw new IllegalArgumentException("canal inválido");
  if(interval<MIN_INTERVAL||interval>MAX_INTERVAL||chance<1||chance>100)throw new IllegalArgumentException("valor fuera de rango");
  var drops=new ArrayList<Drop>();var fixed=new ArrayList<Drop>();var reds=new ArrayList<Redemption>();
  if(json.has("drops"))for(var e:json.getAsJsonArray("drops"))drops.add(readDrop(e.getAsJsonObject(),true));
  if(json.has("fixedEntries"))for(var e:json.getAsJsonArray("fixedEntries"))fixed.add(readDrop(e.getAsJsonObject(),false));
  if(json.has("redemptions"))for(var e:json.getAsJsonArray("redemptions")){var o=e.getAsJsonObject();String title=o.get("title").getAsString();if(!validTitle(title))throw new IllegalArgumentException("título inválido");reds.add(new Redemption(title,readDrop(o.getAsJsonObject("reward"),false)));}
  var c=new StreamerConfig(enabled,channel,interval,chance,announce,night,drops,fixed,reds);
  if(drops.size()>MAX_DROPS||fixed.size()>MAX_FIXED||reds.size()>MAX_REDEMPTIONS||c.duplicates())throw new IllegalArgumentException("demasiadas entradas o repetidas");
  return c;
 }
 private boolean duplicates(){
  var a=new HashSet<String>();for(var d:drops)if(!a.add(d.id()))return true;
  var b=new HashSet<String>();for(var d:fixed)if(!b.add(d.id()))return true;
  var c=new HashSet<String>();for(var r:redemptions)if(!c.add(r.title())||!c.add("#"+r.reward().id()))return true;
  return false;
 }
 public String toJson(){
  var root=new JsonObject();root.addProperty("version",VERSION);root.addProperty("enabled",enabled);root.addProperty("channel",channel);root.addProperty("intervalMinutes",intervalMinutes);root.addProperty("dropChance",dropChance);root.addProperty("announce",announce);root.addProperty("nightVision",nightVision);
  var a=new JsonArray();for(var d:drops)a.add(writeDrop(d,true));root.add("drops",a);
  var f=new JsonArray();for(var d:fixed)f.add(writeDrop(d,false));root.add("fixedEntries",f);
  var r=new JsonArray();for(var x:redemptions){var o=new JsonObject();o.addProperty("title",x.title());o.add("reward",writeDrop(x.reward(),false));r.add(o);}root.add("redemptions",r);
  return AtomicJson.GSON.toJson(root);
 }
 private NickProblem dropProblem(Drop d,boolean weighted,Predicate<String> itemExists,Predicate<String> commandAllowed){
  if(!dropShape(d,weighted))return NickProblem.of("zianmanager.streamer.err.drop_bad","Un premio no es válido: usa un objeto o un comando de la lista blanca, con peso de 1 a 1000 y cantidad de 1 a 2304.");
  if(d.isCommand())return commandAllowed.test(d.command())?null:NickProblem.of("zianmanager.streamer.err.drop_cmd","El comando «%s» no está en la lista blanca de comandos.",d.command());
  return itemExists.test(d.item())?null:NickProblem.of("zianmanager.streamer.err.drop_item","El objeto %s no existe en este servidor.",d.item());
 }
 /** Validación al guardar desde la GUI o los comandos: además de la estructura mira qué objetos existen y qué comandos permite la lista blanca. null si todo vale. */
 public NickProblem problem(Predicate<String> itemExists,Predicate<String> commandAllowed){
  if(!validChannel(channel))return NickProblem.of("zianmanager.streamer.err.channel","El canal no es válido: de 3 a 25 letras minúsculas, números o guiones bajos.");
  if(intervalMinutes<MIN_INTERVAL||intervalMinutes>MAX_INTERVAL)return NickProblem.of("zianmanager.streamer.err.interval","El intervalo debe estar entre 1 y 1440 minutos (por defecto 30).");
  if(dropChance<1||dropChance>100)return NickProblem.of("zianmanager.streamer.err.chance","La probabilidad debe estar entre 1 y 100 (por defecto 100).");
  if(drops.size()>MAX_DROPS||fixed.size()>MAX_FIXED||redemptions.size()>MAX_REDEMPTIONS)return NickProblem.of("zianmanager.streamer.err.drop_full","Hay demasiadas entradas (100 drops, 20 premios fijos, 50 canjes); quita alguna antes.");
  if(duplicates())return NickProblem.of("zianmanager.streamer.err.drop_bad","Un premio no es válido: usa un objeto o un comando de la lista blanca, con peso de 1 a 1000 y cantidad de 1 a 2304.");
  for(var r:redemptions)if(!validTitle(r.title()))return NickProblem.of("zianmanager.streamer.err.title","El título del canje debe tener de 1 a 60 caracteres, sin espacios al principio o al final.");
  for(var d:drops){var p=dropProblem(d,true,itemExists,commandAllowed);if(p!=null)return p;}
  for(var d:fixed){var p=dropProblem(d,false,itemExists,commandAllowed);if(p!=null)return p;}
  for(var r:redemptions){var p=dropProblem(r.reward(),false,itemExists,commandAllowed);if(p!=null)return p;}
  return null;
 }
 /** Sorteo con pesos: rnd.applyAsInt(total) debe dar un número en [0,total). null si no hay drops. */
 public Drop pick(IntUnaryOperator rnd){
  int total=0;for(var d:drops)total+=d.weight();if(total<=0)return null;
  int r=rnd.applyAsInt(total);for(var d:drops){if(r<d.weight())return d;r-=d.weight();}
  return drops.get(drops.size()-1);
 }
}
