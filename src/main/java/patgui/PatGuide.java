package patgui;

import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Tabbed, searchable in-game reference with scrollable article content. */
public final class PatGuide extends Screen {
    public record Page(Component category,Component title,ItemStack icon,Component body) {}
    private final List<Page> pages;
    private final List<Component> tabs;
    private final Screen back;
    private List<Page> matches;
    private EditBox search;
    private int tab,selected,first,scroll,left,top,rows;
    public PatGuide(Screen back,Component title,List<Page> entries) {
        super(title);
        this.back=back;
        pages=List.copyOf(entries);
        tabs=pages.stream().map(Page::category).distinct().toList();
        if(tabs.isEmpty()) throw new IllegalArgumentException("Empty guide");
    }
    @Override public void onClose() { minecraft.setScreen(back); }
    @Override protected void init() {
        left=width/2-150;top=height/2-102;
        rows=7;
        addRenderableWidget(Button.builder(Component.literal("<"),b->change(-1)).bounds(left+6,top+6,20,18).build());
        addRenderableWidget(Button.builder(Component.literal(">"),b->change(1)).bounds(left+113,top+6,20,18).build());
        addRenderableWidget(Button.builder(Component.literal("×"),b->onClose()).bounds(left+274,top+6,20,18).build());
        search=addRenderableWidget(new EditBox(font,left+7,top+31,125,16,Component.translatable("gui.recipebook.search_hint")));
        search.setHint(Component.translatable("gui.recipebook.search_hint"));
        search.setResponder(this::filter);
        filter("");
    }
    private void change(int delta) {
        tab=Math.floorMod(tab+delta,tabs.size());
        filter(search.getValue());
    }
    private void filter(String term) {
        String query=term.strip().toLowerCase(Locale.ROOT);
        matches=pages.stream().filter(p->p.category().equals(tabs.get(tab)))
            .filter(p->(p.title().getString()+" "+p.body().getString()).toLowerCase(Locale.ROOT).contains(query)).toList();
        first=selected=scroll=0;
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy) {
        int step=dy>0?-1:1;
        if(x<left+136) first=Math.clamp(first+step,0,Math.max(0,matches.size()-rows));
        else if(!matches.isEmpty()) scroll=Math.clamp(scroll+step*2,0,
            Math.max(0,font.split(matches.get(selected).body(),148).size()-13));
        return true;
    }
    @Override public boolean mouseClicked(double x,double y,int button) {
        if(button==0 && x>=left+6 && x<left+133 && y>=top+52 && y<top+52+rows*21) {
            int idx=first+(int)(y-top-52)/21;
            if(idx<matches.size()) { selected=idx; scroll=0; return true; }
        }
        return super.mouseClicked(x,y,button);
    }
    @Override public void render(GuiGraphics g,int x,int y,float frame) {
        super.render(g,x,y,frame);
        Panel.text(g,font,tabs.get(tab),left+30,top+11,80,0xff6cead1);
        Panel.text(g,font,title,left+142,top+11,128,0xfff8c370);
        for(int i=0;i<rows && first+i<matches.size();i++) {
            int py=top+52+i*21;
            var page=matches.get(first+i);
            g.fill(left+6,py,left+133,py+20,selected==first+i?0xff256069:0xff223644);
            g.renderItem(page.icon(),left+8,py+2);
            Panel.text(g,font,page.title(),left+28,py+6,102,-1);
        }
        if(matches.isEmpty()) { Panel.text(g,font,Component.literal("0"),left+145,top+34,100,-1); return; }
        var page=matches.get(selected);
        Panel.text(g,font,page.title(),left+142,top+34,151,0xff6cead1);
        var lines=font.split(page.body(),148);
        for(int i=0;i<13 && i+scroll<lines.size();i++)
            g.drawString(font,lines.get(i+scroll),left+142,top+53+i*11,0xffdaeaf2,false);
    }
    @Override public void renderBackground(GuiGraphics g,int x,int y,float frame) {
        super.renderBackground(g,x,y,frame);
        g.fill(left,top,left+300,top+204,0xfa111c28);
        Panel.frame(g,left,top,300,204,0xff527082);
    }
}
