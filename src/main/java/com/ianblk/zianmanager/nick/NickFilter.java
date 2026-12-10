package com.ianblk.zianmanager.nick;
import com.google.gson.*;
import com.ianblk.zianmanager.core.AtomicJson;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
/** Lista de palabras bloqueadas (config/zianmanager/nick-filter.json, version 1), editable en el juego. Si el archivo no se puede leer, se usa la lista inicial en memoria y no se escribe. */
public final class NickFilter{
 public static final int VERSION=1;
 public static final String NAME="nick-filter.json";
 public static final int MAX_WORDS=300,MIN_WORD=3,MAX_WORD=32;
 static final List<String> DEFAULTS=List.of("puta","mierda","pendejo","cabron","nigger","nigga","fuck","shit","bitch","faggot","cunt","hitler");
 private final Path file;
 private volatile List<String> words=List.of();
 private volatile NickProblem blocked;
 public NickFilter(Path file){
  this.file=file;
  try{var json=NickFiles.read(file,VERSION);
   if(json==null){words=List.copyOf(DEFAULTS);try{AtomicJson.writeEncoded(file,toJson(words));}catch(IOException|RuntimeException error){NickLog.warn.accept("No se pudo crear "+NAME+": "+error);}}
   else words=parse(json);
  }catch(NickException error){blocked=error.problem();words=List.copyOf(DEFAULTS);NickLog.error.accept("[ZIAN-AUDIT] module=apodos op=load_filter result=BLOCKED reason="+error.getMessage());}
 }
 static List<String> parse(JsonObject json)throws NickException{
  try{var out=new TreeSet<String>();for(var e:json.getAsJsonArray("words")){String w=clean(e.getAsString());if(w==null)throw new IllegalArgumentException("palabra inválida");out.add(w);}return List.copyOf(out);}
  catch(RuntimeException error){throw new NickException(NickProblem.of("zianmanager.nick.err.file_corrupt","El archivo %s está dañado y no se tocará; revísalo o restaura una copia en config/zianmanager/config-backups.",NAME),error);}
 }
 /** Minúsculas y sin espacios; null si no es una palabra aceptable. */
 public static String clean(String word){if(word==null)return null;String w=word.trim().toLowerCase(Locale.ROOT);return w.length()>=MIN_WORD&&w.length()<=MAX_WORD&&w.matches("[a-z0-9_]+")?w:null;}
 public List<String> words(){return words;}
 public NickProblem blocked(){return blocked;}
 public boolean blocks(String nick){return NickRules.blocked(nick,words);}
 public static String toJson(List<String> words){var root=new JsonObject();root.addProperty("version",VERSION);var a=new JsonArray();words.forEach(a::add);root.add("words",a);return AtomicJson.GSON.toJson(root);}
 public synchronized String toJson(){return toJson(words);}
 private void writable()throws NickException{var b=blocked;if(b!=null)throw new NickException(b);}
 public void requireWritable()throws NickException{writable();}
 private void save(List<String> next)throws NickException{
  try{AtomicJson.writeEncoded(file,toJson(next));}catch(IOException error){throw new NickException(NickProblem.of("zianmanager.nick.err.write","No se pudo guardar %s; no se cambió nada. Revisa el disco y los permisos.",NAME),error);}
  words=List.copyOf(next);
 }
 /** false si la palabra ya estaba. */
 public synchronized boolean add(String word)throws NickException{
  writable();String w=clean(word);if(w==null)throw new NickException(NickProblem.of("zianmanager.nick.err.word","La palabra debe tener entre %s y %s caracteres (letras sin tilde, números o _).",MIN_WORD,MAX_WORD));
  if(words.contains(w))return false;if(words.size()>=MAX_WORDS)throw new NickException(NickProblem.of("zianmanager.nick.err.word_limit","La lista ya tiene %s palabras, que es el máximo; quita alguna antes.",MAX_WORDS));
  var next=new TreeSet<>(words);next.add(w);save(new ArrayList<>(next));return true;
 }
 public synchronized boolean remove(String word)throws NickException{
  writable();String w=clean(word);if(w==null||!words.contains(w))return false;
  var next=new ArrayList<>(words);next.remove(w);save(next);return true;
 }
 public synchronized void restore(String json)throws NickException{
  writable();List<String> next;
  try{next=parse(JsonParser.parseString(json).getAsJsonObject());}catch(IllegalStateException|JsonParseException error){throw new NickException(NickProblem.of("zianmanager.nick.err.file_corrupt","El archivo %s está dañado y no se tocará; revísalo o restaura una copia en config/zianmanager/config-backups.",NAME),error);}
  save(next);
 }
}
