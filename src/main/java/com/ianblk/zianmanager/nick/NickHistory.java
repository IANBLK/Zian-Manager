package com.ianblk.zianmanager.nick;
import com.google.gson.JsonObject;
import com.ianblk.zianmanager.core.AtomicJson;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.LongSupplier;
import java.util.stream.Stream;
/** Copias previas rotadas (10 por archivo) en config-backups, deshacer el último cambio y registro JSONL de cambios. */
public final class NickHistory{
 public static final int KEEP=10;
 public record Backup(Path path,String name,String content){}
 private final Path dir,log;private final LongSupplier clock;private final String module;private long last=-1;
 public NickHistory(Path dir,Path log,LongSupplier clock){this(dir,log,clock,"apodos");}
 public NickHistory(Path dir,Path log,LongSupplier clock,String module){this.dir=dir;this.log=log;this.clock=clock;this.module=module;}
 private static String stampOf(Path file){String n=file.getFileName().toString();int i=n.indexOf('_');return i<0?"":n.substring(0,i);}
 private List<Path> files()throws IOException{
  if(!Files.isDirectory(dir))return List.of();
  try(Stream<Path> s=Files.list(dir)){return s.filter(f->f.getFileName().toString().endsWith(".bak")&&stampOf(f).matches("\\d{15}")).sorted(Comparator.comparing(f->f.getFileName().toString())).toList();}
 }
 /** Guarda el estado anterior de un archivo antes de cambiarlo. */
 public synchronized Path backup(String name,String content)throws IOException{
  if(last<0){last=0;for(var f:files())last=Math.max(last,Long.parseLong(stampOf(f)));}
  last=Math.max(clock.getAsLong(),last+1);
  var file=dir.resolve(String.format("%015d_%s.bak",last,name));
  AtomicJson.writeEncoded(file,content);
  var mine=files().stream().filter(f->f.getFileName().toString().endsWith("_"+name+".bak")).toList();
  for(int i=0;i<mine.size()-KEEP;i++)Files.deleteIfExists(mine.get(i));
  return file;
 }
 public synchronized Optional<Backup> latest()throws IOException{return latest(null);}
 /** La copia más reciente de los archivos indicados (null = de cualquiera); así cada módulo solo deshace lo suyo. */
 public synchronized Optional<Backup> latest(Collection<String> names)throws IOException{
  var all=files().stream().filter(f->{if(names==null)return true;String n=f.getFileName().toString();return names.contains(n.substring(n.indexOf('_')+1,n.length()-4));}).toList();if(all.isEmpty())return Optional.empty();
  var f=all.get(all.size()-1);String n=f.getFileName().toString();
  return Optional.of(new Backup(f,n.substring(n.indexOf('_')+1,n.length()-4),Files.readString(f,StandardCharsets.UTF_8)));
 }
 public synchronized void drop(Path backup){try{Files.deleteIfExists(backup);}catch(IOException error){NickLog.warn.accept("No se pudo borrar la copia "+backup+": "+error);}}
 /** Una línea JSON por cambio. Un fallo al registrar no deshace el cambio, pero se avisa. */
 public synchronized void log(UUID actor,String actorName,String summary){
  var o=new JsonObject();o.addProperty("at",java.time.Instant.ofEpochMilli(clock.getAsLong()).toString());o.addProperty("actorUuid",String.valueOf(actor));o.addProperty("actorName",actorName);o.addProperty("module",module);o.addProperty("summary",summary);
  try{Files.createDirectories(log.toAbsolutePath().getParent());Files.writeString(log,o+"\n",StandardCharsets.UTF_8,StandardOpenOption.CREATE,StandardOpenOption.APPEND);}
  catch(IOException error){NickLog.warn.accept("No se pudo escribir el registro de cambios de apodos: "+error);}
 }
}
