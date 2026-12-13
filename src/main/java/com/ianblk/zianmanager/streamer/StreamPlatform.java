package com.ianblk.zianmanager.streamer;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
/** Una plataforma de directos (hoy solo Twitch; Kick irá en otro PR). Las llamadas de red bloquean: nunca las hagas en el hilo del servidor. */
public interface StreamPlatform extends AutoCloseable{
 /** Canal vigilado: login en minúsculas e id de la plataforma (vacío si aún no se conoce). */
 record Channel(String id,String login){}
 /** Cuenta de espectador: id estable de la plataforma y nombre de usuario. */
 record Chatter(String id,String login){}
 /** Mensaje del chat de un canal vigilado. */
 record ChatMessage(String channel,String userId,String login,String text){}
 /** Canje de puntos del canal (solo el canal principal). */
 record Redemption(String userId,String login,String title){}
 enum State{OFF,CONNECTING,CONNECTED,ERROR}
 /** detail: clave de traducción del motivo (vacía si no hay) y args: sus argumentos ya limpios de secretos. */
 record Status(State state,String detail,List<String> args){public Status(State state,String detail){this(state,detail,List.of());}}
 /** Fallo con motivo traducible: la clave y sus argumentos; el mensaje es solo para el registro. */
 final class Reason extends IOException{private final String key;private final List<String> args;public Reason(String key,List<String> args){super(key+" "+args);this.key=key;this.args=args;}public String key(){return key;}public List<String> args(){return args;}}
 /** El token no tiene permiso sobre ese canal (en Twitch: ZIANBLK no es moderador de él). */
 final class Forbidden extends IOException{public Forbidden(String message){super(message);}}
 /** Identificador estable que se guarda en los vínculos, por ejemplo "twitch". */
 String name();
 /** Logins (minúsculas) de los canales dados que están en directo ahora; una sola consulta. */
 Set<String> live(List<Channel> channels)throws IOException;
 /** Espectadores presentes en el chat del canal (todas las páginas). Forbidden si falta permiso sobre ese canal. */
 List<Chatter> chatters(Channel channel)throws IOException;
 /** Canales cuyo chat se escucha; se puede llamar de nuevo cuando cambian. */
 void setChannels(List<Channel> channels);
 /** Empieza a escuchar el chat y los canjes; los callbacks llegan desde un hilo de la plataforma. No bloquea. */
 void listen(Consumer<ChatMessage> onMessage,Consumer<Redemption> onRedemption);
 /** false si falta el permiso para leer los canjes de puntos (se avisa y se sigue sin ellos). */
 boolean redemptionsAvailable();
 /** Nombre de la cuenta bot que lee el chat y los espectadores (la que los creadores hacen moderadora); vacío hasta que se conoce. */
 String account();
 Status status();
 @Override void close();
}
