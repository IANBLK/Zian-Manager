package com.ianblk.zianmanager.nick;
import java.io.IOException;
/** Operación rechazada o archivo bloqueado; lleva el motivo traducible. */
public final class NickException extends IOException{
 private final NickProblem problem;
 public NickException(NickProblem problem){super(String.format(problem.fallback(),problem.args().toArray()));this.problem=problem;}
 public NickException(NickProblem problem,Throwable cause){this(problem);initCause(cause);}
 public NickProblem problem(){return problem;}
}
