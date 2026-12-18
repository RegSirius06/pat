package patgui;
import pat.PatLayout;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import java.util.*;

public class PatScreen<M extends AbstractContainerMenu> extends AbstractContainerScreen<M> {
    private final PatLayout layout;
    private final Panel.Data data;
    private final Map<Button,String> buttons=new LinkedHashMap<>();
    public PatScreen(M menu, Inventory player, Component title, PatLayout layout, Panel.Data data) {
        super(menu,player,title);
        this.layout=layout;
        this.data=data;
        imageWidth=layout.width();
        imageHeight=layout.height();
        if(menu.slots.size()!=layout.slots().size()) throw new IllegalArgumentException("Menu slot count differs from PATGUI");
        for(var c:layout.slots()) {
            var s=menu.getSlot(c.slot());
            if(s.x!=c.x()+1 || s.y!=c.y()+1) throw new IllegalArgumentException("Misaligned slot "+c.key());
        }
    }
    @Override protected void init() {
        super.init();
        buttons.clear();
        for(var c:layout.cells()) if(c.kind()==PatLayout.Kind.BUTTON) {
            String key=c.key();
            var b=new SkinButton(c,leftPos,topPos,data);
            b.active=data.enabled(key);
            buttons.put(addRenderableWidget(b),key);
        }
    }
    @Override protected void renderBg(GuiGraphics g,float partial,int x,int y) {
        Panel.draw(g,layout,leftPos,topPos,title,data);
    }
    @Override protected void renderLabels(GuiGraphics g,int x,int y) {}
    @Override public void render(GuiGraphics g,int x,int y,float partial) {
        buttons.forEach((b,k)->{ b.active=data.enabled(k); b.setMessage(data.text(k)); });
        super.render(g,x,y,partial);
        renderTooltip(g,x,y);
        for(var c:layout.cells()) if(c.slot()<0 && c.contains(x-leftPos,y-topPos)) {
            var hint=data.hint(c);
            if(hint!=null) g.renderTooltip(font,hint,x,y);
        }
    }
}
