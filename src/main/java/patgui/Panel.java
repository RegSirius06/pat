package patgui;
import pat.PatLayout;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import pat.PatImage;

/** Shared renderer for the gallery and native container screens. */
public final class Panel {
    private Panel() {}
    public interface Data {
        default double value(String key) { return 0; }
        default Component text(String key) { return Component.translatable(key); }
        default double[] series(String key) { return new double[0]; }
        default PatImage icon(String key) { return null; }
        default boolean enabled(String key) { return true; }
        default void press(String key) {}
        default Component hint(PatLayout.Cell c) {
            return switch (c.kind()) {
                case BAR,TANK -> text(c.key()).copy().append(" "+Math.round(PatLayout.fraction(value(c.key()))*100)+"%");
                default -> null;
            };
        }
    }
    static void image(GuiGraphics g,String skin,int x,int y,int w,int h) {
        var id=net.minecraft.resources.ResourceLocation.parse(skin);
        g.blit(id.withPath(path->"textures/"+path+".png"),x,y,0f,0f,w,h,w,h);
    }
    public static void graph(GuiGraphics g,int x,int y,int w,int h,int color,double[] data) {
        g.fill(x,y,x+w,y+h,0xff0d1620);
        for(int i=1;i<=3;i++) g.fill(x,y+i*h/4,x+w,y+i*h/4+1,0xff253444);
        int start=Math.max(0,data.length-w+2), last=-1;
        for(int i=start;i<data.length;i++) {
            int u=x+1+(i-start)*(w-3)/Math.max(1,data.length-start-1);
            int v=y+h-2-Math.round(PatLayout.fraction(data[i])*(h-3));
            if(last<0) last=v;
            int end=x+1+(i-start+1)*(w-3)/Math.max(1,data.length-start-1);
            g.fill(u,Math.min(v,last),u+1,Math.max(v,last)+1,color);
            g.fill(u,v,Math.min(x+w-1,end+1),v+1,color);
            last=v;
        }
    }
    static void frame(GuiGraphics g,int x,int y,int w,int h,int color) {
        g.fill(x,y,x+w,y+1,color);
        g.fill(x,y+h-1,x+w,y+h,color);
        g.fill(x,y+1,x+1,y+h-1,color);
        g.fill(x+w-1,y+1,x+w,y+h-1,color);
    }
    static void slot(GuiGraphics g,int x,int y,int color) {
        g.fill(x,y,x+18,y+18,0xff101923);
        frame(g,x,y,18,18,color);
        g.fill(x+1,y+1,x+17,y+2,0xff090f17);
    }
    static void meter(GuiGraphics g,int x,int y,int w,int h,int color,double fraction,boolean vertical) {
        g.fill(x,y,x+w,y+h,0xff0a1119);
        frame(g,x,y,w,h,0xff485665);
        int n=Math.round(PatLayout.fraction(fraction)*((vertical?h:w)-4));
        if(n==0) return;
        if(vertical) g.fill(x+2,y+h-2-n,x+w-2,y+h-2,color);
        else g.fill(x+2,y+2,x+2+n,y+h-2,color);
    }
    private static void icon(GuiGraphics g,PatImage p,int x,int y) {
        if(p==null) return;
        int w=Math.min(16,p.width()), h=Math.min(16,p.height());
        x+=(18-w)/2; y+=(18-h)/2;
        for(int j=0;j<h;j++) for(int i=0;i<w;i++) {
            int argb=p.argb(i*p.width()/w,j*p.height()/h);
            if((argb>>>24)!=0) g.fill(x+i,y+j,x+i+1,y+j+1,argb);
        }
    }
    static void text(GuiGraphics g,Font f,Component text,int x,int y,int max,int color) {
        g.drawString(f,net.minecraft.locale.Language.getInstance().getVisualOrder(f.substrByWidth(text,max)),x,y,color,false);
    }
    public static void draw(GuiGraphics g,PatLayout l,int left,int top,Component title,Data d) {
        draw(g,l,left,top,title,d,new PatTheme(java.util.Map.of(),null,null));
    }
    public static void draw(GuiGraphics g,PatLayout l,int left,int top,Component title,Data d,PatTheme theme) {
        Font f=Minecraft.getInstance().font;
        int w=l.width(), h=l.height(), accent=theme.color("accent",l.accent());
        title=theme.apply(title);
        g.fill(left+2,top+3,left+w+2,top+h+3,0x77000000);
        g.fill(left,top,left+w,top+h,theme.color("panel",0xff202c38));
        frame(g,left,top,w,h,theme.color("rim",0xff617382));
        g.fill(left+1,top+1,left+w-1,top+15,0xff101b26);
        g.fill(left+1,top+1,left+4,top+15,accent);
        for(var c:l.cells()) if(c.kind()==PatLayout.Kind.ART)
            image(g,c.skin(),left+c.x(),top+c.y(),c.w(),c.h());
        text(g,f,title,left+8,top+4,w-16,0xfff0f7ff);
        for(var c:l.cells()) {
            int x=left+c.x(), y=top+c.y();
            String k=c.key();
            switch(c.kind()) {
                case INPUT,OUTPUT,FUEL,INVENTORY -> {
                    int rim=switch(c.kind()) {
                        case OUTPUT -> theme.color("selection",0xffffce72);
                        case INPUT -> accent;
                        case FUEL -> 0xffff8254;
                        default -> 0xff435769;
                    };
                    if(c.skin().isEmpty()) slot(g,x,y,rim);
                    else image(g,c.skin(),x,y,18,18);
                    if(k.equals("inv.9")) text(g,f,Component.translatable("container.inventory"),x,y-11,162,0xffb7c9d7);
                }
                case GRAPH -> graph(g,x,y,c.w(),c.h(),accent,d.series(k));
                case ART -> {}
                case ICON -> icon(g,d.icon(k),x,y);
                case BAR -> meter(g,x,y+(c.h()-Math.min(c.h(),12))/2,c.w(),Math.min(c.h(),12),accent,d.value(k),false);
                case TANK -> meter(g,x,y,c.w(),c.h(),0xff58aaf9,d.value(k),true);
                case LABEL -> text(g,f,d.text(k),x,y+(c.h()-8)/2,c.w(),0xffedf5ff);
                case BUTTON -> {} // native widgets draw after the panel
            }
        }
    }
}
