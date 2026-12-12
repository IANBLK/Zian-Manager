package com.ianblk.zianmanager.quest;
import com.google.gson.*;
import com.ianblk.zianmanager.core.AtomicJson;
import com.ianblk.zianmanager.nick.*;
import java.io.IOException;
import java.nio.file.Path;
/** Ajustes de misiones (config/zianmanager/quest-settings.json, versión 1): máximo de misiones activas por jugador. Dañado o de versión futura: se usa el valor por defecto y no se escribe nada. */
public final class QuestSettings{
 public static final int VERSION=1,DEFAULT_MAX_ACTIVE=10,MIN_MAX_ACTIVE=1,MAX_MAX_ACTIVE=50;
 public static final String NAME="quest-settings.json";
 private static final String CORRUPT="El archivo %s está dañado y no se tocará; revísalo o restaura una copia en config/zianmanager/config-backups.";
 private final Path file;private volatile int maxActive=DEFAULT_MAX_ACTIVE;private volatile NickProblem blocked;
 public QuestSettings(Path file){
  this.file=file;
  try{var json=NickFiles.read(file,VERSION);if(json!=null)maxActive=parse(json);}
  catch(NickException error){blocked=error.problem();NickLog.error.accept("[ZIAN-AUDIT] module=misiones op=load-settings result=BLOCKED reason="+error.getMessage());}
  catch(RuntimeException error){blocked=NickProblem.of("zianmanager.nick.err.file_corrupt",CORRUPT,NAME);NickLog.error.accept("[ZIAN-AUDIT] module=misiones op=load-settings result=BLOCKED reason="+error);}
 }
 static int parse(JsonObject json){
  if(!json.has("maxActive"))return DEFAULT_MAX_ACTIVE;
  int n=json.get("maxActive").getAsInt();if(n<MIN_MAX_ACTIVE||n>MAX_MAX_ACTIVE)throw new IllegalArgumentException("maxActive fuera de rango");
  return n;
 }
 public int parseBackup(String json)throws NickException{try{return parse(JsonParser.parseString(json).getAsJsonObject());}catch(RuntimeException error){throw new NickException(NickProblem.of("zianmanager.nick.err.file_corrupt",CORRUPT,NAME),error);}}
 public int maxActive(){return maxActive;}
 public NickProblem blocked(){return blocked;}
 public String toJson(){return toJson(maxActive);}
 static String toJson(int n){var root=new JsonObject();root.addProperty("version",VERSION);root.addProperty("maxActive",n);return AtomicJson.GSON.toJson(root);}
 public synchronized void set(int n)throws NickException{
  var b=blocked;if(b!=null)throw new NickException(b);
  if(n<MIN_MAX_ACTIVE||n>MAX_MAX_ACTIVE)throw new NickException(NickProblem.of("zianmanager.quest.err.max_active","El máximo de misiones activas debe estar entre 1 y 50 (por defecto 10)."));
  try{AtomicJson.writeEncoded(file,toJson(n));}catch(IOException error){throw new NickException(NickProblem.of("zianmanager.nick.err.write","No se pudo guardar %s; no se cambió nada. Revisa el disco y los permisos.",NAME),error);}
  maxActive=n;
 }
}
