package com.ianblk.zianmanager.skin;
import com.ianblk.zianmanager.nick.*;
import java.io.ByteArrayInputStream;
import java.security.MessageDigest;
import java.util.HexFormat;
/** Validación pura de una skin: firma PNG, cabecera IHDR de 64x64 o 64x32, máximo 64 KB y que se pueda decodificar. Sin Minecraft. */
public final class SkinValidator{
 public static final int MAX_BYTES=64*1024;
 private static final byte[] SIGNATURE={(byte)0x89,'P','N','G',0x0D,0x0A,0x1A,0x0A};
 public record Info(int width,int height){public boolean legacy(){return height==32;}}
 private SkinValidator(){}
 private static NickException err(String key,String fallback,Object... args){return new NickException(NickProblem.of(key,fallback,args));}
 /** Comprueba los bytes tal como llegan; el mensaje de cada rechazo dice cómo arreglarlo. */
 public static Info validate(byte[] data)throws NickException{
  if(data==null||data.length==0)throw err("zianmanager.skin.err.empty","El archivo está vacío. Exporta la skin otra vez como PNG de 64x64 píxeles.");
  if(data.length>MAX_BYTES)throw err("zianmanager.skin.err.too_big","La skin pesa %s bytes y el máximo es %s (64 KB). Exporta el PNG otra vez sin metadatos ni capas extra.",String.format("%,d",data.length),String.format("%,d",MAX_BYTES));
  if(data.length<33)throw err("zianmanager.skin.err.not_png","El archivo no es un PNG: la firma no coincide. Guarda la skin como PNG desde tu editor; cambiar la extensión no basta.");
  for(int i=0;i<SIGNATURE.length;i++)if(data[i]!=SIGNATURE[i])throw err("zianmanager.skin.err.not_png","El archivo no es un PNG: la firma no coincide. Guarda la skin como PNG desde tu editor; cambiar la extensión no basta.");
  if(be(data,8)!=13||data[12]!='I'||data[13]!='H'||data[14]!='D'||data[15]!='R')throw err("zianmanager.skin.err.bad_header","La cabecera del PNG está dañada. Vuelve a exportar la skin desde tu editor.");
  int w=be(data,16),h=be(data,20);
  if(w!=64||(h!=64&&h!=32))throw err("zianmanager.skin.err.bad_size","La skin mide %sx%s y debe medir 64x64 o 64x32 píxeles. Cambia el tamaño del lienzo sin estirar la imagen.",w,h);
  decode(data,w,h);
  return new Info(w,h);
 }
 /** shortcut: si el JRE no trae java.desktop (LinkageError) se omite la decodificación; el cliente vuelve a decodificar con NativeImage y usa la skin por defecto si falla. */
 private static void decode(byte[] data,int w,int h)throws NickException{
  try{
   var image=javax.imageio.ImageIO.read(new ByteArrayInputStream(data));
   if(image==null||image.getWidth()!=w||image.getHeight()!=h)throw err("zianmanager.skin.err.unreadable","El PNG no se puede leer como imagen. Vuelve a exportarlo desde tu editor.");
  }catch(java.io.IOException|RuntimeException error){throw new NickException(NickProblem.of("zianmanager.skin.err.unreadable","El PNG no se puede leer como imagen. Vuelve a exportarlo desde tu editor."),error);}
  catch(LinkageError ignored){}
 }
 private static int be(byte[] d,int at){return (d[at]&255)<<24|(d[at+1]&255)<<16|(d[at+2]&255)<<8|(d[at+3]&255);}
 public static String sha256(byte[] data){
  try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));}catch(java.security.NoSuchAlgorithmException error){throw new AssertionError(error);}
 }
}
