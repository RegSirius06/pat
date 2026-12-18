package patgui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import pat.PatLayout;

/** Native input, narration and focus with three texture states. */
public final class SkinButton extends Button {
    private final String skin;
    public SkinButton(PatLayout.Cell cell,int left,int top,Panel.Data data) {
        super(left+cell.x(),top+cell.y(),cell.w(),cell.h(),data.text(cell.key()),b->{
            if(data.enabled(cell.key())) data.press(cell.key());
            b.setMessage(data.text(cell.key()));
        },DEFAULT_NARRATION);
        skin=cell.skin();
        active=data.enabled(cell.key());
    }
    @Override protected void renderWidget(GuiGraphics g,int x,int y,float tick) {
        if(skin.isEmpty()) { super.renderWidget(g,x,y,tick); return; }
        Panel.image(g,skin+(!active?"_disabled":isHoveredOrFocused()?"_hover":""),
            getX(),getY(),getWidth(),getHeight());
        var font=Minecraft.getInstance().font;
        var text=getMessage();
        int width=getWidth()-4;
        Panel.text(g,font,text,getX()+2+Math.max(0,(width-font.width(text))/2),
            getY()+(getHeight()-8)/2,width,active?0xffefffff:0xff919eaa);
    }
}
