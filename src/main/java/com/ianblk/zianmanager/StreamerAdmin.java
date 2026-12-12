package com.ianblk.zianmanager;
import com.google.gson.*;
import com.ianblk.zianmanager.nick.*;
import com.ianblk.zianmanager.streamer.*;
import java.util.*;

/** Operaciones de administración del modo streamer, comunes a los comandos y a la pantalla de la GUI. Cada acción vuelve a comprobar el permiso en el servidor y deja una línea [ZIAN-AUDIT]. */
final class StreamerAdmin{
 private StreamerAdmin(){}
 private static NickRuntime.Outcome fail(NickProblem p){return new NickRuntime.Outcome('e',p);}
 private static NickRuntime.Outcome done(String key,String fallback,Object... args){return new NickRuntime.Outcome('o',NickProblem.of(key,fallback,args));}
 private static void audit(NickService.Actor actor,String op,String result,String detail){ZianManager.LOGGER.info("[ZIAN-AUDIT] module=streamer admin={}({}) op={} result={} detail={}",actor.name(),actor.uuid(),op,result,detail);}
 static NickProblem notReady(){return NickProblem.of("zianmanager.streamer.err.not_ready","El modo streamer no está disponible; revisa el registro del servidor.");}
 private static String str(JsonObject f,String key){return f.has(key)&&f.get(key).isJsonPrimitive()?f.get(key).getAsString():"";}
 private static int num(JsonObject f,String key,String errKey,String errText)throws NickException{try{return Integer.parseInt(str(f,key).trim());}catch(NumberFormatException error){throw StreamerModel.error(errKey,errText);}}
 private static boolean bool(JsonObject f){return Boolean.parseBoolean(str(f,"value"));}
 private static String nextId(String prefix,Collection<String> used){for(int i=1;;i++)if(!used.contains(prefix+i))return prefix+i;}
 /** Un premio con los datos del formulario: item+count o command; peso solo en la lista con sorteo. */
 private static StreamerConfig.Drop drop(String id,JsonObject f)throws NickException{
  int weight=f.has("weight")?num(f,"weight","zianmanager.streamer.err.drop_bad","Un premio no es válido: usa un objeto o un comando de la lista blanca, con peso de 1 a 1000 y cantidad de 1 a 2304."):1;
  String command=str(f,"command").trim();
  if(!command.isEmpty())return StreamerConfig.Drop.command(id,weight,command);
  return StreamerConfig.Drop.item(id,weight,str(f,"item").trim(),num(f,"count","zianmanager.streamer.err.drop_bad","Un premio no es válido: usa un objeto o un comando de la lista blanca, con peso de 1 a 1000 y cantidad de 1 a 2304."));
 }
 /** La configuración resultante de aplicar la operación y el resumen para el historial. */
 private static Map.Entry<StreamerConfig,String> change(StreamerConfig c,String op,JsonObject f)throws NickException{
  switch(op){
   case "enabled":{boolean v=bool(f);return Map.entry(c.with(v,c.intervalMinutes(),c.announce(),c.nightVision()),v?"activar el modo streamer":"desactivar el modo streamer");}
   case "interval":{int n=num(f,"value","zianmanager.streamer.err.interval","El intervalo debe estar entre 1 y 1440 minutos (por defecto 30).");return Map.entry(c.with(c.enabled(),n,c.announce(),c.nightVision()),"intervalo de "+n+" minutos");}
   case "chance":{int n=num(f,"value","zianmanager.streamer.err.chance","La probabilidad debe estar entre 1 y 100 (por defecto 100).");return Map.entry(c.withChance(n),"probabilidad de drop "+n+" %");}
   case "announce":return Map.entry(c.with(c.enabled(),c.intervalMinutes(),bool(f),c.nightVision()),"aviso de directo "+bool(f));
   case "night":return Map.entry(c.with(c.enabled(),c.intervalMinutes(),c.announce(),bool(f)),"visión nocturna "+bool(f));
   case "add":{
    String list=str(f,"list");
    switch(list){
     case "drops":{var next=new ArrayList<>(c.drops());var d=drop(nextId("d",next.stream().map(StreamerConfig.Drop::id).toList()),f);next.add(d);return Map.entry(c.withDrops(next),"añadir drop "+d.id());}
     case "fixed":{var next=new ArrayList<>(c.fixed());var d=drop(nextId("f",next.stream().map(StreamerConfig.Drop::id).toList()),f);next.add(d);return Map.entry(c.withFixed(next),"añadir premio fijo "+d.id());}
     case "redemptions":{var next=new ArrayList<>(c.redemptions());var d=drop(nextId("r",next.stream().map(r->r.reward().id()).toList()),f);String title=str(f,"title");next.add(new StreamerConfig.Redemption(title,d));return Map.entry(c.withRedemptions(next),"añadir canje «"+title+"»");}
     default:throw new IllegalArgumentException("lista");
    }
   }
   case "remove":{
    String list=str(f,"list"),id=str(f,"id");boolean[] hit={false};
    switch(list){
     case "drops":{var next=new ArrayList<>(c.drops());hit[0]=next.removeIf(d->d.id().equals(id));if(hit[0])return Map.entry(c.withDrops(next),"quitar drop "+id);break;}
     case "fixed":{var next=new ArrayList<>(c.fixed());hit[0]=next.removeIf(d->d.id().equals(id));if(hit[0])return Map.entry(c.withFixed(next),"quitar premio fijo "+id);break;}
     case "redemptions":{var next=new ArrayList<>(c.redemptions());hit[0]=next.removeIf(r->r.reward().id().equals(id));if(hit[0])return Map.entry(c.withRedemptions(next),"quitar canje "+id);break;}
     default:throw new IllegalArgumentException("lista");
    }
    throw StreamerModel.error("zianmanager.streamer.err.drop_missing","Ese premio ya no existe; vuelve a abrir la pantalla.");
   }
   case "weight":{
    String id=str(f,"id");int w=num(f,"weight","zianmanager.streamer.err.drop_bad","Un premio no es válido: usa un objeto o un comando de la lista blanca, con peso de 1 a 1000 y cantidad de 1 a 2304.");
    var next=new ArrayList<StreamerConfig.Drop>();boolean hit=false;
    for(var d:c.drops()){if(d.id().equals(id)){next.add(new StreamerConfig.Drop(d.id(),w,d.item(),d.count(),d.command()));hit=true;}else next.add(d);}
    if(!hit)throw StreamerModel.error("zianmanager.streamer.err.drop_missing","Ese premio ya no existe; vuelve a abrir la pantalla.");
    return Map.entry(c.withDrops(next),"peso del drop "+id+": "+w);
   }
   default:throw new IllegalArgumentException(op);
  }
 }
 /** op4: el actor es OP 4 comprobado ahora en el servidor (los comandos como premio lo exigen). */
 static NickRuntime.Outcome execute(NickService.Actor actor,boolean op4,String op,JsonObject f){
  var m=StreamerRuntime.model();if(m==null)return fail(notReady());
  try{
   if(op.equals("undo")){
    if(!QuestAdmin.confirmed(actor.uuid(),"streamer-undo",""))return new NickRuntime.Outcome('w',NickProblem.of("zianmanager.streamer.cmd.undo_confirm","Esto deshace el último cambio de la configuración del streamer. Repite la orden en 30 segundos para confirmar."));
    boolean was=m.config().enabled();m.undo(actor,StreamerRuntime.env(),op4);audit(actor,op,"DONE","-");if(was!=m.config().enabled())StreamerRuntime.reconfigure();
    return done("zianmanager.streamer.cmd.undone","Último cambio de la configuración del streamer deshecho.");
   }
   var before=m.config();var change=change(before,op,f);
   m.save(actor,change.getKey(),StreamerRuntime.env(),op4,change.getValue());audit(actor,op,"DONE",change.getValue());
   if(before.enabled()!=change.getKey().enabled())StreamerRuntime.reconfigure();
   return op.equals("enabled")?(change.getKey().enabled()?done("zianmanager.streamer.cmd.enabled","Modo streamer activado."):done("zianmanager.streamer.cmd.disabled","Modo streamer desactivado.")):done("zianmanager.streamer.cmd.saved","Configuración del streamer guardada.");
  }catch(NickException error){audit(actor,op,"REJECTED",error.getMessage());return fail(error.problem());}
 }
}
