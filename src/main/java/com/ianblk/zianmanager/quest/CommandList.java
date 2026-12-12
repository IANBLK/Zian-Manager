package com.ianblk.zianmanager.quest;
import com.google.gson.*;
import com.ianblk.zianmanager.core.AtomicJson;
import com.ianblk.zianmanager.nick.*;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
/** Lista blanca de comandos de recompensa (config/zianmanager/quest-commands.json, versión 1). Falla cerrado: dañada o de versión futura = lista vacía y sin escrituras. */
public final class CommandList{
 public static final int VERSION=1,MAX=200,MAX_LENGTH=256;
 public static final String NAME="quest-commands.json";
 private static final String CORRUPT="El archivo %s está dañado y no se tocará; revísalo o restaura una copia en config/zianmanager/config-backups.";
 private final Path file;private volatile Set<String> commands=Set.of();private volatile NickProblem blocked;
 public CommandList(Path file){
  this.file=file;
  try{var json=NickFiles.read(file,VERSION);if(json!=null)commands=parse(json);}
  catch(NickException error){blocked=error.problem();NickLog.error.accept("[ZIAN-AUDIT] module=misiones op=load-commands result=BLOCKED reason="+error.getMessage());}
  catch(RuntimeException error){blocked=NickProblem.of("zianmanager.nick.err.file_corrupt",CORRUPT,NAME);NickLog.error.accept("[ZIAN-AUDIT] module=misiones op=load-commands result=BLOCKED reason="+error);}
 }
 static Set<String> parse(JsonObject json){
  var out=new TreeSet<String>();var list=json.has("commands")?json.getAsJsonArray("commands"):new JsonArray();
  for(var e:list){String c=e.getAsString();if(problem(c)!=null||!out.add(c))throw new IllegalArgumentException("comando inválido o repetido");}
  if(out.size()>MAX)throw new IllegalArgumentException("demasiados comandos");
  return Collections.unmodifiableSet(out);
 }
 /** null si el comando vale como entrada de la lista; si no, qué arreglar. */
 public static NickProblem problem(String c){
  if(c==null||c.isBlank()||c.length()>MAX_LENGTH||!c.equals(c.trim())||c.chars().anyMatch(ch->ch<32||ch==127))return NickProblem.of("zianmanager.quest.err.cmd_format","El comando debe tener de 1 a 256 caracteres, sin espacios al principio o al final ni saltos de línea. Usa {player} para el jugador.");
  if(c.startsWith("/"))return NickProblem.of("zianmanager.quest.err.cmd_slash","Escribe el comando sin la barra inicial. Ejemplo: avecoins add {player} 100");
  return null;
 }
 public NickProblem blocked(){return blocked;}
 public void requireWritable()throws NickException{var b=blocked;if(b!=null)throw new NickException(b);}
 public Set<String> commands(){return commands;}
 /** Solo cuenta si la lista se leyó bien. */
 public boolean allowed(String command){return blocked==null&&commands.contains(command);}
 public String toJson(){return toJson(commands);}
 static String toJson(Set<String> set){var root=new JsonObject();root.addProperty("version",VERSION);var a=new JsonArray();new TreeSet<>(set).forEach(a::add);root.add("commands",a);return AtomicJson.GSON.toJson(root);}
 public synchronized void add(String command)throws NickException{
  requireWritable();var p=problem(command);if(p!=null)throw new NickException(p);
  if(commands.contains(command))throw new NickException(NickProblem.of("zianmanager.quest.err.cmd_exists","Ese comando ya está en la lista blanca."));
  if(commands.size()>=MAX)throw new NickException(NickProblem.of("zianmanager.quest.err.cmd_full","La lista blanca ya tiene 200 comandos; quita alguno antes."));
  var next=new TreeSet<>(commands);next.add(command);write(next);
 }
 public synchronized void remove(String command)throws NickException{
  requireWritable();if(!commands.contains(command))throw new NickException(NickProblem.of("zianmanager.quest.err.cmd_missing","Ese comando no está en la lista blanca."));
  var next=new TreeSet<>(commands);next.remove(command);write(next);
 }
 public Set<String> parseBackup(String json)throws NickException{try{return parse(JsonParser.parseString(json).getAsJsonObject());}catch(RuntimeException error){throw new NickException(NickProblem.of("zianmanager.nick.err.file_corrupt",CORRUPT,NAME),error);}}
 public synchronized void replace(Set<String> next)throws NickException{requireWritable();write(new TreeSet<>(next));}
 private void write(Set<String> next)throws NickException{
  try{AtomicJson.writeEncoded(file,toJson(next));}catch(IOException error){throw new NickException(NickProblem.of("zianmanager.nick.err.write","No se pudo guardar %s; no se cambió nada. Revisa el disco y los permisos.",NAME),error);}
  commands=Collections.unmodifiableSet(next);
 }
}
