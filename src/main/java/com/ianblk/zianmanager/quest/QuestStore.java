package com.ianblk.zianmanager.quest;
import com.google.gson.JsonParser;
import com.ianblk.zianmanager.core.AtomicJson;
import com.ianblk.zianmanager.nick.*;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
/** Misiones en memoria respaldadas por quests.json. Si el archivo está dañado o es de una versión futura no se escribe nada (falla cerrado). */
public final class QuestStore{
 public static final String NAME="quests.json";
 private static final String CORRUPT="El archivo %s está dañado y no se tocará; revísalo o restaura una copia en config/zianmanager/config-backups.";
 private final Path file;private volatile Map<String,Quest> quests=Map.of();private volatile NickProblem blocked;
 public QuestStore(Path file){
  this.file=file;
  try{var json=NickFiles.read(file,QuestJson.VERSION);if(json!=null)quests=Collections.unmodifiableMap(QuestJson.parse(json));}
  catch(NickException error){blocked=error.problem();NickLog.error.accept("[ZIAN-AUDIT] module=misiones op=load result=BLOCKED reason="+error.getMessage());}
  catch(IllegalArgumentException error){blocked=NickProblem.of("zianmanager.nick.err.file_corrupt",CORRUPT,NAME);NickLog.error.accept("[ZIAN-AUDIT] module=misiones op=load result=BLOCKED reason="+error.getMessage());}
 }
 public NickProblem blocked(){return blocked;}
 public void requireWritable()throws NickException{var b=blocked;if(b!=null)throw new NickException(b);}
 public Map<String,Quest> all(){return quests;}
 public Quest get(String id){return quests.get(id);}
 public String toJson(){return QuestJson.toJson(quests);}
 /** Primero escribe el archivo y solo si sale bien cambia la memoria. */
 public synchronized void put(Quest q)throws NickException{var next=new LinkedHashMap<>(quests);next.put(q.id(),q);write(next);}
 public synchronized Quest remove(String id)throws NickException{requireWritable();var old=quests.get(id);if(old==null)return null;var next=new LinkedHashMap<>(quests);next.remove(id);write(next);return old;}
 /** Para deshacer: valida el texto, lo escribe y reemplaza la memoria. */
 public synchronized Map<String,Quest> parseBackup(String json)throws NickException{
  try{return QuestJson.parse(JsonParser.parseString(json).getAsJsonObject());}catch(RuntimeException error){throw new NickException(NickProblem.of("zianmanager.nick.err.file_corrupt",CORRUPT,NAME),error);}
 }
 public synchronized void replace(Map<String,Quest> next)throws NickException{write(new LinkedHashMap<>(next));}
 private void write(Map<String,Quest> next)throws NickException{
  requireWritable();
  try{AtomicJson.writeEncoded(file,QuestJson.toJson(next));}catch(IOException error){throw new NickException(NickProblem.of("zianmanager.nick.err.write","No se pudo guardar %s; no se cambió nada. Revisa el disco y los permisos.",NAME),error);}
  quests=Collections.unmodifiableMap(next);
 }
}
