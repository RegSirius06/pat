package patcompat;

import java.util.*;
import me.shedaniel.math.Point;
import me.shedaniel.rei.api.client.gui.widgets.*;
import me.shedaniel.rei.api.common.util.EntryStacks;
import pat.PatLayout;
import patgui.RecipePanel;

/** Return from DisplayCategory.setupDisplay, supplying the top left of the display. */
public final class ReiPanel {
    public static List<Widget> widgets(int left,int top,RecipePanel panel) {
        List<Widget> out=new ArrayList<>();
        out.add(Widgets.createDrawableWidget((g,x,y,t)->panel.draw(g,left,top)));
        for(var c:panel.layout().slots()) {
            var slot=Widgets.createSlot(new Point(left+c.x()+1,top+c.y()+1)).disableBackground()
                .entry(EntryStacks.of(panel.items().get(c.key())));
            out.add(c.kind()==PatLayout.Kind.OUTPUT ? slot.markOutput() : slot.markInput());
        }
        return out;
    }
}
