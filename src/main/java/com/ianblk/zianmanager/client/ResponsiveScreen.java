package com.ianblk.zianmanager.client;


import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** 1.21.1 adaptation: one render transform, inverse input, native unscaled tooltips. */
public abstract class ResponsiveScreen extends Screen {
  private ResponsiveLayout layout;
  private List<Component> tooltip = List.of();
  private net.minecraft.world.item.ItemStack itemTooltip;

  protected ResponsiveScreen(Component title) {
    super(title);
  }

  protected final void fitViewport(int minimumWidth, int minimumHeight) {
    // Rebuilding widgets must read the real logical viewport, never rescale the previous virtual
    // one.
    layout =
        ResponsiveLayout.fit(
            minecraft.getWindow().getGuiScaledWidth(),
            minecraft.getWindow().getGuiScaledHeight(),
            minimumWidth,
            minimumHeight);
    width = layout.width();
    height = layout.height();
  }

  protected void renderCanvas(GuiGraphics graphics, int mouseX, int mouseY, float partial) { renderWidgets(graphics,mouseX,mouseY,partial); }

  protected final void renderWidgets(GuiGraphics g, int x, int y, float partial) {
    super.render(g, x, y, partial);
  }

  protected final void queueTooltip(List<Component> lines) {
    tooltip = List.copyOf(lines);
  }

  @Override
  public final void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
    tooltip = List.of();
    itemTooltip = null;
    g.pose().pushPose();
    try {
      g.pose().translate(layout.x(), layout.y(), 0);
      g.pose().scale((float) layout.scale(), (float) layout.scale(), 1);
      renderCanvas(
          g,
          (int) Math.floor(layout.mouseX(mouseX)),
          (int) Math.floor(layout.mouseY(mouseY)),
          partial);
    } finally {
      g.pose().popPose();
    }
    // Tooltip bounds are calculated by Minecraft in its actual logical viewport.
    if(itemTooltip!=null)g.renderTooltip(font,itemTooltip,mouseX,mouseY);
    else if (!tooltip.isEmpty()) g.renderComponentTooltip(font, tooltip, mouseX, mouseY);
  }

  @Override
  public final boolean mouseClicked(double x, double y, int button) {
    return canvasMouseClicked(layout.mouseX(x), layout.mouseY(y), button);
  }

  @Override
  public final boolean mouseReleased(double x, double y, int button) {
    return canvasMouseReleased(layout.mouseX(x), layout.mouseY(y), button);
  }

  @Override
  public final void mouseMoved(double x, double y) {
    canvasMouseMoved(layout.mouseX(x), layout.mouseY(y));
  }

  @Override
  public final boolean mouseDragged(double x, double y, int button, double dx, double dy) {
    return canvasMouseDragged(
        layout.mouseX(x), layout.mouseY(y), button, dx / layout.scale(), dy / layout.scale());
  }

  @Override
  public final boolean mouseScrolled(double x, double y, double dx, double dy) {
    return canvasMouseScrolled(layout.mouseX(x), layout.mouseY(y), dx, dy);
  }

  protected boolean canvasMouseClicked(double x,double y,int button){return super.mouseClicked(x,y,button);}
  protected boolean canvasMouseReleased(double x,double y,int button){return super.mouseReleased(x,y,button);}
  protected boolean canvasMouseDragged(double x,double y,int button,double dx,double dy){return super.mouseDragged(x,y,button,dx,dy);}
  protected boolean canvasMouseScrolled(double x,double y,double dx,double dy){return super.mouseScrolled(x,y,dx,dy);}
  protected void canvasMouseMoved(double x,double y){super.mouseMoved(x,y);}
  protected final void canvasScissor(GuiGraphics g,int left,int top,int right,int bottom){
    g.enableScissor((int)Math.floor(layout.x()+left*layout.scale()),(int)Math.floor(layout.y()+top*layout.scale()),(int)Math.ceil(layout.x()+right*layout.scale()),(int)Math.ceil(layout.y()+bottom*layout.scale()));
  }
  /** 1.21.1: enableScissor ignora la pose escalada; esta caja recorta con el scissor del lienzo. */
  protected final net.minecraft.client.gui.components.MultiLineEditBox scaledEditBox(net.minecraft.client.gui.Font f,int x,int y,int bw,int bh,Component hint,Component msg){
    return new net.minecraft.client.gui.components.MultiLineEditBox(f,x,y,bw,bh,hint,msg){
      /* El sprite de 9 porciones deja una raya vertical con el lienzo escalado: se dibuja el borde a mano. */
      @Override protected void renderBorder(GuiGraphics g,int x,int y,int bw,int bh){g.fill(x,y,x+bw,y+bh,isFocused()?0xFFFFFFFF:0xFFA0A0A0);g.fill(x+1,y+1,x+bw-1,y+bh-1,0xFF000000);}
      @Override public void renderWidget(GuiGraphics g,int mx,int my,float pt){if(!visible)return;renderBackground(g);canvasScissor(g,getX()+1,getY()+1,getX()+width-1,getY()+height-1);g.pose().pushPose();g.pose().translate(0.0,-scrollAmount(),0.0);renderContents(g,mx,my,pt);g.pose().popPose();g.disableScissor();renderDecorations(g);}
    };
  }
  /** Caja de una línea: el sprite de 9 porciones deja una raya vertical con el lienzo escalado; borde a mano y texto con el dibujo sin borde. */
  protected final net.minecraft.client.gui.components.EditBox textBox(net.minecraft.client.gui.Font f,int x,int y,int bw,int bh,Component msg){
    return new net.minecraft.client.gui.components.EditBox(f,x,y,bw,bh,msg){
      @Override public void renderWidget(GuiGraphics g,int mx,int my,float pt){if(!isVisible()||!isBordered()){super.renderWidget(g,mx,my,pt);return;}int bx=getX(),by=getY(),bw=getWidth();g.fill(bx,by,bx+bw,by+height,isFocused()?0xFFFFFFFF:0xFFA0A0A0);g.fill(bx+1,by+1,bx+bw-1,by+height-1,0xFF000000);
        setBordered(false);setX(bx+4);setY(by+(height-8)/2);setWidth(bw-8);try{super.renderWidget(g,mx,my,pt);}finally{setX(bx);setY(by);setWidth(bw);setBordered(true);}}
    };
  }
  @Override public void setTooltipForNextRenderPass(java.util.List<net.minecraft.util.FormattedCharSequence> lines,net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner positioner,boolean replace){
    super.setTooltipForNextRenderPass(lines,net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner.INSTANCE,replace);
  }
  protected final void queueItemTooltip(net.minecraft.world.item.ItemStack stack){itemTooltip=stack;}
}
