package com.ianblk.zianmanager;
/** Error de validación que llega al jugador traducido: clave, texto español de reserva y argumentos (solo String o Number). */
public final class TranslatableException extends IllegalArgumentException{
 private final String key,fallback;private final Object[] args;
 public TranslatableException(String key,String fallback,Object... args){super(String.format(fallback,args));this.key=key;this.fallback=fallback;this.args=args;}
 public net.minecraft.network.chat.Component component(){return net.minecraft.network.chat.Component.translatableWithFallback(key,fallback,args);}
}
