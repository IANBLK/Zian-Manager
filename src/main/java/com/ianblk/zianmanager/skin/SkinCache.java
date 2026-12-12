package com.ianblk.zianmanager.skin;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
/** Caché de PNG en disco del cliente: como máximo MAX_FILES archivos, se borran primero los más antiguos. Sin Minecraft. */
public final class SkinCache{
 public static final int MAX_FILES=200;
 private SkinCache(){}
 /** Devuelve cuántos archivos borró; los fallos de borrado se ignoran (se reintenta la próxima vez). */
 public static int prune(Path dir,int max){
  if(!Files.isDirectory(dir))return 0;
  var files=new ArrayList<Path>();
  try(var list=Files.list(dir)){list.filter(f->f.getFileName().toString().endsWith(".png")&&Files.isRegularFile(f)).forEach(files::add);}catch(IOException error){return 0;}
  if(files.size()<=max)return 0;
  files.sort(Comparator.comparing((Path f)->{try{return Files.getLastModifiedTime(f).toMillis();}catch(IOException error){return 0L;}}).thenComparing(f->f.getFileName().toString()));
  int deleted=0;
  for(var f:files.subList(0,files.size()-max)){try{Files.delete(f);deleted++;}catch(IOException ignored){}}
  return deleted;
 }
}
