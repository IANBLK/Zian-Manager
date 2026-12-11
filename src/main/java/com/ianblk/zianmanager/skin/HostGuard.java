package com.ianblk.zianmanager.skin;
import com.ianblk.zianmanager.nick.*;
import java.net.*;
/** Anti-SSRF para los enlaces de skins: solo https, sin usuario, puerto 443 y todas las direcciones del host públicas. Sin Minecraft. */
public final class HostGuard{
 public interface Resolver{InetAddress[] resolve(String host)throws UnknownHostException;}
 public static final Resolver SYSTEM=InetAddress::getAllByName;
 private HostGuard(){}
 private static NickException err(String key,String fallback,Object... args){return new NickException(NickProblem.of(key,fallback,args));}
 /** Direcciones locales, privadas, loopback, de enlace, multicast, compartidas o reservadas no son públicas. */
 public static boolean isPublic(InetAddress a){
  if(a.isAnyLocalAddress()||a.isLoopbackAddress()||a.isLinkLocalAddress()||a.isSiteLocalAddress()||a.isMulticastAddress())return false;
  byte[] b=a.getAddress();
  if(b.length==4){
   int x=b[0]&255,y=b[1]&255;
   return !(x==0||x>=240||(x==100&&(y&0xC0)==64)||(x==192&&y==0&&b[2]==0)||(x==198&&(y&0xFE)==18)||(x==192&&y==0&&b[2]==2)||(x==198&&y==51&&b[2]==100)||(x==203&&y==0&&b[2]==113));
  }
  int x=b[0]&255,y=b[1]&255;
  if((x&0xFE)==0xFC)return false;
  if(x==0x20&&y==0x02)return false;
  if(x==0x20&&y==0x01&&b[2]==0&&b[3]==0)return false;
  if(x==0x20&&y==0x01&&(b[2]&255)==0x0d&&(b[3]&255)==0xb8)return false;
  if(x==0x00&&y==0x64&&(b[2]&255)==0xff&&(b[3]&255)==0x9b)return false;
  return true;
 }
 /** Devuelve el URI validado o lanza el motivo. Se llama en cada salto de redirección. */
 public static URI check(String url,Resolver resolver)throws NickException{
  URI uri;
  try{if(url==null||url.isBlank()||url.length()>512)throw new IllegalArgumentException();uri=new URI(url.trim());}
  catch(URISyntaxException|IllegalArgumentException error){throw err("zianmanager.skin.err.url_bad","El enlace no es válido. Pega la dirección completa, por ejemplo https://ejemplo.com/skin.png");}
  if(!"https".equalsIgnoreCase(uri.getScheme()))throw err("zianmanager.skin.err.url_https","Solo se admiten enlaces https. Usa una dirección que empiece por https://");
  String host=uri.getHost();
  if(host==null||host.isBlank()||uri.getUserInfo()!=null||(uri.getPort()!=-1&&uri.getPort()!=443))throw err("zianmanager.skin.err.url_bad","El enlace no es válido. Pega la dirección completa, por ejemplo https://ejemplo.com/skin.png");
  InetAddress[] all;
  try{all=resolver.resolve(host);}catch(UnknownHostException|RuntimeException error){throw err("zianmanager.skin.err.url_unresolved","No se pudo encontrar el servidor %s. Revisa la dirección del enlace.",host);}
  if(all==null||all.length==0)throw err("zianmanager.skin.err.url_unresolved","No se pudo encontrar el servidor %s. Revisa la dirección del enlace.",host);
  for(var a:all)if(!isPublic(a))throw err("zianmanager.skin.err.url_private","El enlace apunta a una dirección interna o privada, y eso no se permite. Usa una web pública.");
  return uri;
 }
}
