package com.ianblk.zianmanager.nick;
import java.util.Collection;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
/** Reglas de un apodo; sin Minecraft para poder probarlas. */
public final class NickRules{
 public static final int MIN=3,MAX=16;
 private static final Pattern CHARS=Pattern.compile("[A-Za-z0-9_]+");
 private NickRules(){}
 /** Minúsculas, 0→o 1→i 3→e 4→a 5→s 7→t y sin "_": así "F_u3ck" se compara como "fueck". */
 public static String normalize(String text){
  var out=new StringBuilder();
  for(char c:text.toLowerCase(Locale.ROOT).toCharArray())switch(c){case '_'->{}case '0'->out.append('o');case '1'->out.append('i');case '3'->out.append('e');case '4'->out.append('a');case '5'->out.append('s');case '7'->out.append('t');default->out.append(c);}
  return out.toString();
 }
 public static boolean blocked(String nick,Collection<String> words){
  String normalized=normalize(nick);
  for(String word:words){String w=normalize(word);if(!w.isEmpty()&&normalized.contains(w))return true;}
  return false;
 }
 /** realNameOwner y nickOwner reciben el texto en minúsculas y devuelven el UUID dueño (o null). Devuelve null si el apodo es válido. */
 public static NickProblem check(String nick,UUID target,Function<String,UUID> realNameOwner,Function<String,UUID> nickOwner,Collection<String> words){
  if(nick==null||nick.length()<MIN||nick.length()>MAX)return NickProblem.of("zianmanager.nick.err.length","El apodo debe tener entre %s y %s caracteres; ahora tiene %s.",MIN,MAX,nick==null?0:nick.length());
  if(!CHARS.matcher(nick).matches())return NickProblem.of("zianmanager.nick.err.chars","El apodo solo puede llevar letras sin tilde, números y guion bajo (_); quita espacios y símbolos.");
  if(blocked(nick,words))return NickProblem.of("zianmanager.nick.err.filter","Ese apodo contiene una palabra bloqueada; elige otro.");
  String lower=nick.toLowerCase(Locale.ROOT);
  var owner=nickOwner.apply(lower);
  if(owner!=null)return owner.equals(target)?NickProblem.of("zianmanager.nick.err.same","El jugador ya tiene ese apodo."):NickProblem.of("zianmanager.nick.err.taken","El apodo %s ya lo usa otro jugador; elige uno distinto.",nick);
  var real=realNameOwner.apply(lower);
  if(real!=null&&!real.equals(target))return NickProblem.of("zianmanager.nick.err.real_name","El apodo %s coincide con el nombre real de otro jugador; elige uno distinto.",nick);
  return null;
 }
}
