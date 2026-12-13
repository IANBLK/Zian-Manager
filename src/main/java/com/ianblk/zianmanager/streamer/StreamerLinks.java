package com.ianblk.zianmanager.streamer;
import com.google.gson.*;
import com.ianblk.zianmanager.core.AtomicJson;
import com.ianblk.zianmanager.nick.*;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.function.UnaryOperator;
/** Vínculos jugador-cuenta de la plataforma y segundos de visualización acumulados hacia el próximo drop (world/data/zianmanager/streamer/links.json, versión 1). Una cuenta por jugador y un jugador por cuenta. */
public final class StreamerLinks{
 public static final int VERSION=1;
 public static final String NAME="links.json";
 public record Link(String platform,String accountId,String login,long at){}
 /** channels: creadores (UUID) cuyo canal está registrado como vigilado; el archivo anterior no lo tiene y se lee como vacío. */
 public record State(Map<UUID,Link> links,Map<UUID,Long> seconds,Set<UUID> channels){public State{links=Map.copyOf(links);seconds=Map.copyOf(seconds);channels=Set.copyOf(channels);}}
 private static final String CORRUPT="El archivo %s está dañado y no se tocará; revísalo o restaura una copia en config/zianmanager/config-backups.";
 private final Path file;private volatile State state=new State(Map.of(),Map.of(),Set.of());private volatile NickProblem blocked;
 public StreamerLinks(Path file){
  this.file=file;
  try{var json=NickFiles.read(file,VERSION);if(json!=null)state=parse(json);}
  catch(NickException error){blocked=error.problem();NickLog.error.accept("[ZIAN-AUDIT] module=streamer op=load-links result=BLOCKED reason="+error.getMessage());}
  catch(RuntimeException error){blocked=NickProblem.of("zianmanager.nick.err.file_corrupt",CORRUPT,NAME);NickLog.error.accept("[ZIAN-AUDIT] module=streamer op=load-links result=BLOCKED reason="+error);}
 }
 static State parse(JsonObject json){
  var links=new HashMap<UUID,Link>();var seconds=new HashMap<UUID,Long>();var accounts=new HashSet<String>();
  if(json.has("links"))for(var e:json.getAsJsonObject("links").entrySet()){
   var o=e.getValue().getAsJsonObject();var l=new Link(o.get("platform").getAsString(),o.get("accountId").getAsString(),o.get("login").getAsString(),o.has("at")?o.get("at").getAsLong():0);
   if(l.accountId().isEmpty()||!accounts.add(l.platform()+":"+l.accountId()))throw new IllegalArgumentException("vínculo repetido");links.put(UUID.fromString(e.getKey()),l);
  }
  if(json.has("seconds"))for(var e:json.getAsJsonObject("seconds").entrySet()){long s=e.getValue().getAsLong();if(s<0)throw new IllegalArgumentException("segundos negativos");seconds.put(UUID.fromString(e.getKey()),s);}
  var channels=new HashSet<UUID>();
  if(json.has("channels"))for(var e:json.getAsJsonArray("channels")){var id=UUID.fromString(e.getAsString());if(!links.containsKey(id))throw new IllegalArgumentException("canal sin vínculo");channels.add(id);}
  return new State(links,seconds,channels);
 }
 static String toJson(State s){
  var root=new JsonObject();root.addProperty("version",VERSION);var l=new JsonObject();var q=new JsonObject();
  new TreeMap<>(s.links()).forEach((id,v)->{var o=new JsonObject();o.addProperty("platform",v.platform());o.addProperty("accountId",v.accountId());o.addProperty("login",v.login());o.addProperty("at",v.at());l.add(id.toString(),o);});
  new TreeMap<>(s.seconds()).forEach((id,v)->{if(v>0)q.addProperty(id.toString(),v);});
  var c=new JsonArray();new TreeSet<>(s.channels()).forEach(id->c.add(id.toString()));
  root.add("links",l);root.add("seconds",q);root.add("channels",c);return AtomicJson.GSON.toJson(root);
 }
 public NickProblem blocked(){return blocked;}
 public State state(){return state;}
 public Link get(UUID player){return state.links().get(player);}
 public long seconds(UUID player){return state.seconds().getOrDefault(player,0L);}
 public UUID byAccount(String platform,String accountId){for(var e:state.links().entrySet())if(e.getValue().platform().equals(platform)&&e.getValue().accountId().equals(accountId))return e.getKey();return null;}
 /** Jugador vinculado a ese nombre de cuenta (sin distinguir mayúsculas), o null. */
 public UUID byLogin(String platform,String login){for(var e:state.links().entrySet())if(e.getValue().platform().equals(platform)&&e.getValue().login().equalsIgnoreCase(login))return e.getKey();return null;}
 /** Escribe el archivo con el cambio y solo si sale bien actualiza la memoria. */
 public synchronized void update(UnaryOperator<State> change)throws NickException{
  var b=blocked;if(b!=null)throw new NickException(b);
  var next=change.apply(state);
  try{AtomicJson.writeEncoded(file,toJson(next));}catch(IOException error){throw new NickException(NickProblem.of("zianmanager.nick.err.write","No se pudo guardar %s; no se cambió nada. Revisa el disco y los permisos.",NAME),error);}
  state=next;
 }
}
