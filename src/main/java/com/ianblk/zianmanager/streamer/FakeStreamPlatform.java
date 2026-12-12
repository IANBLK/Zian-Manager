package com.ianblk.zianmanager.streamer;
import java.io.IOException;
import java.util.*;
import java.util.function.Consumer;
/** Plataforma de mentira para pruebas y para la smoke: el directo, los espectadores y el chat los manda quien la use. */
public final class FakeStreamPlatform implements StreamPlatform{
 public volatile boolean live;public volatile IOException failure;private volatile List<Chatter> chatters=List.of();private volatile Consumer<ChatMessage> listener;private volatile boolean closed;
 public void setChatters(Chatter... all){chatters=List.of(all);}
 /** Simula un mensaje del chat; no hace nada si nadie escucha. */
 public void say(String userId,String login,String text){var l=listener;if(l!=null)l.accept(new ChatMessage(userId,login,text));}
 @Override public String name(){return "twitch";}
 @Override public boolean isLive()throws IOException{if(failure!=null)throw failure;return live;}
 @Override public List<Chatter> chatters()throws IOException{if(failure!=null)throw failure;return chatters;}
 @Override public void listen(Consumer<ChatMessage> onMessage){listener=onMessage;}
 @Override public Status status(){return new Status(closed?State.OFF:listener==null?State.CONNECTING:State.CONNECTED,"");}
 @Override public void close(){closed=true;listener=null;}
}
