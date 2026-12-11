package com.ianblk.zianmanager.nick;
import com.google.gson.JsonObject;
import com.ianblk.zianmanager.core.AtomicJson;
import com.ianblk.zianmanager.storage.StorageFiles;
import java.io.IOException;
import java.nio.file.Path;
/** Lectura con versión de formato: null si el archivo no existe; falla cerrado si está corrupto o es de una versión futura. */
public final class NickFiles{
 private NickFiles(){}
 public static JsonObject read(Path file,int current)throws NickException{
  JsonObject json;
  try{json=AtomicJson.read(file,JsonObject.class,null);}catch(IOException|RuntimeException error){throw new NickException(NickProblem.of("zianmanager.nick.err.file_corrupt","El archivo %s está dañado y no se tocará; revísalo o restaura una copia en config/zianmanager/config-backups.",file.getFileName().toString()),error);}
  if(json==null){if(StorageFiles.exists(file))throw new NickException(NickProblem.of("zianmanager.nick.err.file_corrupt","El archivo %s está dañado y no se tocará; revísalo o restaura una copia en config/zianmanager/config-backups.",file.getFileName().toString()));return null;}
  return checkVersion(json,file.getFileName().toString(),current);
 }
 public static JsonObject checkVersion(JsonObject json,String name,int current)throws NickException{
  int version;
  try{version=json.has("version")?json.get("version").getAsInt():0;}catch(RuntimeException error){throw new NickException(NickProblem.of("zianmanager.nick.err.file_corrupt","El archivo %s está dañado y no se tocará; revísalo o restaura una copia en config/zianmanager/config-backups.",name),error);}
  if(version>current)throw new NickException(NickProblem.of("zianmanager.nick.err.file_future","El archivo %s es de una versión más nueva (%s) que este mod (%s); no se modificará.",name,version,current));
  if(version<0)throw new NickException(NickProblem.of("zianmanager.nick.err.file_corrupt","El archivo %s está dañado y no se tocará; revísalo o restaura una copia en config/zianmanager/config-backups.",name));
  return json;
 }
}
