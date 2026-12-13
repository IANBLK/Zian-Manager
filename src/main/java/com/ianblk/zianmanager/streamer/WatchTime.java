package com.ianblk.zianmanager.streamer;
/** Cuenta los segundos reales entre dos sondeos con el canal en directo, con un máximo de 2 intervalos de sondeo por paso (un corte de red no regala minutos). */
public final class WatchTime{
 private final long pollMs;private long last=-1;
 public WatchTime(long pollMs){this.pollMs=pollMs;}
 /** Segundos que cuentan desde el sondeo anterior. El primer sondeo en directo (o el primero tras un directo apagado) solo marca el inicio. */
 public synchronized long step(long now,boolean live){
  if(!live){last=-1;return 0;}
  if(last<0||now<=last){last=now;return 0;}
  long ms=Math.min(now-last,2*pollMs);last=now;return ms/1000;
 }
}
