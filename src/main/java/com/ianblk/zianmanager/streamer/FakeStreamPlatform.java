package com.ianblk.zianmanager.streamer;
import java.io.IOException;
import java.util.*;
import java.util.function.Consumer;
/** Plataforma de mentira para pruebas y para la smoke: los directos, los espectadores, el chat y los canjes los manda quien la use. */
public final class FakeStreamPlatform implements StreamPlatform{
 public final Set<String> liveChannels=Collections.synchronizedSet(new HashSet<>());
 public volatile IOException failure;public volatile boolean redemptionsOk=true;
 private final Map<String,List<Chatter>> chatters=new java.util.concurrent.ConcurrentHashMap<>();private final Set<String> forbidden=Collections.synchronizedSet(new HashSet<>());
 private volatile List<Channel> channels=List.of();private volatile Consumer<ChatMessage> chat;private volatile Consumer<Redemption> redemption;private volatile boolean closed;
 public void setLive(String... logins){liveChannels.clear();liveChannels.addAll(Arrays.asList(logins));}
 public void setChatters(String channel,Chatter... all){chatters.put(channel,List.of(all));}
 public void forbid(String channel){forbidden.add(channel);}
 /** Simula un mensaje del chat; no hace nada si nadie escucha. */
 public void say(String channel,String userId,String login,String text){var l=chat;if(l!=null)l.accept(new ChatMessage(channel,userId,login,text));}
 public void redeem(String userId,String login,String title){var l=redemption;if(l!=null)l.accept(new Redemption(userId,login,title));}
 public List<Channel> channels(){return channels;}
 @Override public String name(){return "twitch";}
 @Override public Set<String> live(List<Channel> wanted)throws IOException{
  if(failure!=null)throw failure;var out=new HashSet<String>();for(var c:wanted)if(liveChannels.contains(c.login()))out.add(c.login());return out;
 }
 @Override public List<Chatter> chatters(Channel channel)throws IOException{
  if(failure!=null)throw failure;if(forbidden.contains(channel.login()))throw new Forbidden("sin permiso");return chatters.getOrDefault(channel.login(),List.of());
 }
 @Override public void setChannels(List<Channel> next){channels=List.copyOf(next);}
 @Override public void listen(Consumer<ChatMessage> onMessage,Consumer<Redemption> onRedemption){chat=onMessage;redemption=onRedemption;}
 @Override public boolean redemptionsAvailable(){return redemptionsOk;}
 @Override public String account(){return "zianbot";}
 @Override public Status status(){return new Status(closed?State.OFF:chat==null?State.CONNECTING:State.CONNECTED,"");}
 @Override public void close(){closed=true;chat=null;redemption=null;}
}
