package com.ianblk.zianmanager.skin;
import com.ianblk.zianmanager.nick.*;
import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
/** Descarga bloqueante de una skin por https: tiempo total ~10 s, como máximo 64 KB+1 leídos y redirecciones revisadas una a una. Llamar fuera del hilo principal. */
public final class SkinFetch{
 public static final int TIMEOUT_MS=10_000;
 private static final int MAX_REDIRECTS=3;
 private final HostGuard.Resolver resolver;private final HttpClient client;
 public SkinFetch(HostGuard.Resolver resolver){
  this.resolver=resolver;
  client=HttpClient.newBuilder().connectTimeout(Duration.ofMillis(TIMEOUT_MS)).followRedirects(HttpClient.Redirect.NEVER).build();
 }
 /** Lee como máximo max+1 bytes: si devuelve más de max, el origen era demasiado grande. */
 static byte[] readLimited(InputStream in,int max)throws IOException{return in.readNBytes(max+1);}
 private static NickException err(String key,String fallback,Object... args){return new NickException(NickProblem.of(key,fallback,args));}
 /** shortcut: HostGuard valida las IP del host, pero HttpClient vuelve a resolver el nombre al conectar (no admite fijar la IP manteniendo Host y SNI), así que un DNS con rebinding de TTL 0 podría cambiar de IP entre la comprobación y la conexión; pasar a SSLSocket sobre la IP validada si el servidor queda expuesto a enlaces de terceros (hoy solo los pega un OP con nodo admin.skins y el resultado se valida como PNG de 64 KB). */
 public byte[] fetch(String url)throws NickException{
  long deadline=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(TIMEOUT_MS);
  URI uri=HostGuard.check(url,resolver);
  for(int hop=0;hop<=MAX_REDIRECTS;hop++){
   long left=TimeUnit.NANOSECONDS.toMillis(deadline-System.nanoTime());
   if(left<=0)throw err("zianmanager.skin.err.download_failed","No se pudo descargar la skin (tiempo agotado o fallo de conexión). Inténtalo de nuevo o sube el archivo.");
   try{
    var request=HttpRequest.newBuilder(uri).timeout(Duration.ofMillis(left)).header("Accept","image/png").header("User-Agent","ZianManager").GET().build();
    var response=client.send(request,HttpResponse.BodyHandlers.ofInputStream());
    int status=response.statusCode();
    try(var body=response.body()){
     if(status>=300&&status<400){
      var next=response.headers().firstValue("Location").orElse(null);
      if(next==null)throw err("zianmanager.skin.err.download_status","El servidor respondió con el código %s. Comprueba que el enlace lleve directamente a un PNG.",status);
      uri=HostGuard.check(uri.resolve(next).toString(),resolver);continue;
     }
     if(status!=200)throw err("zianmanager.skin.err.download_status","El servidor respondió con el código %s. Comprueba que el enlace lleve directamente a un PNG.",status);
     long length=response.headers().firstValueAsLong("Content-Length").orElse(-1);
     if(length>SkinValidator.MAX_BYTES)throw err("zianmanager.skin.err.too_big","La skin pesa %s bytes y el máximo es %s (64 KB). Exporta el PNG otra vez sin metadatos ni capas extra.",String.format("%,d",length),String.format("%,d",SkinValidator.MAX_BYTES));
     /* un cierre programado desbloquea la lectura si el servidor se queda callado */
     var cut=java.util.concurrent.CompletableFuture.delayedExecutor(Math.max(1,TimeUnit.NANOSECONDS.toMillis(deadline-System.nanoTime())),TimeUnit.MILLISECONDS);
     cut.execute(()->{try{body.close();}catch(IOException ignored){}});
     var data=readLimited(body,SkinValidator.MAX_BYTES);
     if(data.length>SkinValidator.MAX_BYTES)throw err("zianmanager.skin.err.too_big","La skin pesa %s bytes y el máximo es %s (64 KB). Exporta el PNG otra vez sin metadatos ni capas extra.",String.format("%,d+",SkinValidator.MAX_BYTES),String.format("%,d",SkinValidator.MAX_BYTES));
     return data;
    }
   }catch(IOException error){throw new NickException(NickProblem.of("zianmanager.skin.err.download_failed","No se pudo descargar la skin (tiempo agotado o fallo de conexión). Inténtalo de nuevo o sube el archivo."),error);}
   catch(InterruptedException error){Thread.currentThread().interrupt();throw new NickException(NickProblem.of("zianmanager.skin.err.download_failed","No se pudo descargar la skin (tiempo agotado o fallo de conexión). Inténtalo de nuevo o sube el archivo."),error);}
  }
  throw err("zianmanager.skin.err.download_failed","No se pudo descargar la skin (tiempo agotado o fallo de conexión). Inténtalo de nuevo o sube el archivo.");
 }
}
