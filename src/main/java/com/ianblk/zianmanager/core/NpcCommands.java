package com.ianblk.zianmanager.core;
import java.nio.file.Path;
import java.io.IOException;
import java.util.*;
/** Persist intent before running a configured command; ambiguous executions never replay automatically. */
public final class NpcCommands {
    public record Entry(String state,long at){}
    public record Data(int schema,Map<String,Entry> entries){public Data{if(schema!=1 || entries.size()>100000)throw new IllegalArgumentException("Diario NPC inválido");entries=Map.copyOf(entries);}}
    private final Path path;private Data data;
    public NpcCommands(Path path)throws IOException{this.path=path;data=AtomicJson.read(path,Data.class,new Data(1,Map.of()));}
    private String key(UUID npc,UUID player,String button){return npc+":"+player+(button.equals("main")?"":":"+button);}
    public void begin(UUID npc,UUID player,int cooldown,long now)throws IOException{begin(npc,player,"main",cooldown,now);}
    public void begin(UUID npc,UUID player,String button,int cooldown,long now)throws IOException{Definitions.id(button);
        var old=data.entries().get(key(npc,player,button));if(old!=null){if(!old.state().equals("DONE"))throw new IllegalArgumentException("Acción NPC pendiente de revisión; no se repetirá.");if(now-old.at()<cooldown*1000L)throw new IllegalArgumentException("Espera antes de volver a usar este NPC.");}put(npc,player,button,new Entry("STARTED",now));
    }
    public void complete(UUID npc,UUID player,boolean success,long now)throws IOException{complete(npc,player,"main",success,now);}
    public void complete(UUID npc,UUID player,String button,boolean success,long now)throws IOException{put(npc,player,button,new Entry(success?"DONE":"FAILED",now));}
    public void reset(UUID npc)throws IOException{var map=new HashMap<>(data.entries());map.keySet().removeIf(k->k.startsWith(npc+":"));var next=new Data(1,map);AtomicJson.write(path,next);data=next;}
    static final int SOFT_LIMIT=50000;int limit=SOFT_LIMIT;
    static final long MAX_COOLDOWN_MILLIS=30L*86400000L;
    /** At the limit only DONE entries older than the longest possible cooldown (30 days) are forgotten; FAILED and STARTED are evidence and stay. */
    static void trim(Map<String,Entry> map,int limit,long now){if(map.size()<limit)return;map.values().removeIf(e->e.state().equals("DONE") && now-e.at()>MAX_COOLDOWN_MILLIS);}
    private void put(UUID npc,UUID player,String button,Entry entry)throws IOException{var map=new HashMap<>(data.entries());String k=key(npc,player,button);boolean grows=!map.containsKey(k);map.put(k,entry);trim(map,limit,entry.at());if(grows && map.size()>limit){com.ianblk.zianmanager.OpAlerts.npcJournal();throw new IllegalStateException("Diario de comandos NPC lleno; revisa el archivo antes de continuar");}var next=new Data(1,map);AtomicJson.write(path,next);data=next;}
}
