package com.ianblk.zianmanager.client;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/** Vista previa 2D de frente de una skin 64x64 (cabeza, cuerpo, brazos, piernas y capa exterior); mide 16 x 32 unidades de escala. */
final class SkinFigure{
 private SkinFigure(){}
 private static void part(GuiGraphics g,ResourceLocation t,int x,int y,int s,int w,int h,int u,int v){g.blit(t,x,y,w*s,h*s,u,v,w,h,64,64);}
 static void draw(GuiGraphics g,ResourceLocation t,int x,int y,int s,boolean slim){
  int a=slim?3:4;
  RenderSystem.enableBlend();
  part(g,t,x+4*s,y,s,8,8,8,8);
  part(g,t,x+4*s,y+8*s,s,8,12,20,20);
  part(g,t,x+(4-a)*s,y+8*s,s,a,12,44,20);
  part(g,t,x+12*s,y+8*s,s,a,12,36,52);
  part(g,t,x+4*s,y+20*s,s,4,12,4,20);
  part(g,t,x+8*s,y+20*s,s,4,12,20,52);
  part(g,t,x+4*s,y,s,8,8,40,8);
  part(g,t,x+4*s,y+8*s,s,8,12,20,36);
  part(g,t,x+(4-a)*s,y+8*s,s,a,12,44,36);
  part(g,t,x+12*s,y+8*s,s,a,12,52,52);
  part(g,t,x+4*s,y+20*s,s,4,12,4,36);
  part(g,t,x+8*s,y+20*s,s,4,12,4,52);
  RenderSystem.disableBlend();
 }
}
