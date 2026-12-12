package com.ianblk.zianmanager.streamer;
import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;
/** Una plataforma de directos (hoy solo Twitch; Kick irá en otro PR). Las llamadas de red bloquean: nunca las hagas en el hilo del servidor. */
public interface StreamPlatform extends AutoCloseable{
 /** Cuenta de espectador: id estable de la plataforma y nombre de usuario. */
 record Chatter(String id,String login){}
 record ChatMessage(String userId,String login,String text){}
 enum State{OFF,CONNECTING,CONNECTED,ERROR}
 /** detail: motivo corto y ya limpio de secretos (puede estar vacío). */
 record Status(State state,String detail){}
 /** Identificador estable que se guarda en los vínculos, por ejemplo "twitch". */
 String name();
 boolean isLive()throws IOException;
 /** Espectadores presentes en el chat del canal (todas las páginas). */
 List<Chatter> chatters()throws IOException;
 /** Empieza a escuchar el chat; el callback llega desde un hilo de la plataforma. No bloquea. */
 void listen(Consumer<ChatMessage> onMessage);
 Status status();
 @Override void close();
}
