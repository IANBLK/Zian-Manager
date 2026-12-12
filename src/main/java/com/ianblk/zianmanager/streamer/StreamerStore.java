package com.ianblk.zianmanager.streamer;
import com.google.gson.*;
import com.ianblk.zianmanager.core.AtomicJson;
import com.ianblk.zianmanager.nick.*;
import java.io.IOException;
import java.nio.file.Path;
/** streamer.json en memoria. Dañado o de versión futura: se usa la configuración por defecto (apagada) y no se escribe nada. */
public final class StreamerStore{
 private static final String CORRUPT="El archivo %s está dañado y no se tocará; revísalo o restaura una copia en config/zianmanager/config-backups.";
 private final Path file;private volatile StreamerConfig config=StreamerConfig.defaults();private volatile NickProblem blocked;
 public StreamerStore(Path file){
  this.file=file;
  try{var json=NickFiles.read(file,StreamerConfig.VERSION);if(json!=null)config=StreamerConfig.parse(json);}
  catch(NickException error){blocked=error.problem();NickLog.error.accept("[ZIAN-AUDIT] module=streamer op=load-config result=BLOCKED reason="+error.getMessage());}
  catch(RuntimeException error){blocked=NickProblem.of("zianmanager.nick.err.file_corrupt",CORRUPT,StreamerConfig.NAME);NickLog.error.accept("[ZIAN-AUDIT] module=streamer op=load-config result=BLOCKED reason="+error);}
 }
 public StreamerConfig config(){return config;}
 public NickProblem blocked(){return blocked;}
 public void requireWritable()throws NickException{var b=blocked;if(b!=null)throw new NickException(b);}
 public String toJson(){return config.toJson();}
 public StreamerConfig parseBackup(String json)throws NickException{try{return StreamerConfig.parse(JsonParser.parseString(json).getAsJsonObject());}catch(RuntimeException error){throw new NickException(NickProblem.of("zianmanager.nick.err.file_corrupt",CORRUPT,StreamerConfig.NAME),error);}}
 /** Primero escribe el archivo y solo si sale bien cambia la memoria. */
 public synchronized void set(StreamerConfig next)throws NickException{
  requireWritable();
  try{AtomicJson.writeEncoded(file,next.toJson());}catch(IOException error){throw new NickException(NickProblem.of("zianmanager.nick.err.write","No se pudo guardar %s; no se cambió nada. Revisa el disco y los permisos.",StreamerConfig.NAME),error);}
  config=next;
 }
}
