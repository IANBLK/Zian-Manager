package com.ianblk.zianmanager.nick;
import java.util.function.Consumer;
/** Salida de avisos del módulo; el mod la conecta a su logger (en las pruebas va a java.util.logging). */
public final class NickLog{
 private NickLog(){}
 public static volatile Consumer<String> warn=m->java.util.logging.Logger.getLogger("zianmanager").warning(m);
 public static volatile Consumer<String> error=m->java.util.logging.Logger.getLogger("zianmanager").severe(m);
}
