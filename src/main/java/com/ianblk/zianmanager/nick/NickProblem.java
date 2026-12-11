package com.ianblk.zianmanager.nick;
import java.util.List;
/** Motivo traducible: clave de idioma, texto español de reserva (con %s) y argumentos (solo String o Number). */
public record NickProblem(String key,String fallback,List<Object> args){
 public static NickProblem of(String key,String fallback,Object... args){return new NickProblem(key,fallback,List.of(args));}
}
