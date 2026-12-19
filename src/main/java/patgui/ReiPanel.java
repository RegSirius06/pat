package patgui;
import java.util.*;
import me.shedaniel.math.*;
import me.shedaniel.rei.api.client.gui.widgets.*;
import me.shedaniel.rei.api.common.entry.EntryIngredient;
import me.shedaniel.rei.api.common.util.EntryStacks;
public final class ReiPanel {
    private ReiPanel(){}
    public static List<EntryIngredient> inputs(ViewerCard card){
        var result=new ArrayList<EntryIngredient>();
        for(var group:card.inputs())result.add(EntryIngredient.of(group.stream().map(EntryStacks::of).toList()));
        if(card.amount()>0) result.add(EntryIngredient.of(EntryStacks.of(card.liquid(),card.amount())));
        return List.copyOf(result);
    }
    public static List<Widget> draw(ViewerCard card,List<EntryIngredient> inputs,Rectangle b){
        List<Widget> w=new ArrayList<>();
        var panel=card.panel();
        int left=b.x+4,top=b.y+4;
        w.add(Widgets.createDrawableWidget((g,x,y,t)->panel.draw(g,left,top)));

        for(var cell:panel.layout().slots()){
            String id=cell.key();
            var slot=Widgets.createSlot(new Point(left+cell.x()+1,top+cell.y()+1)).disableBackground();
            if(id.equals("fluid"))slot.entries(inputs.getLast()).markInput();
            else if(id.startsWith("in"))slot.entries(inputs.get(Integer.parseInt(id.substring(2)))).markInput();
            else{
                slot.entry(EntryStacks.of(panel.items().get(id)));
                if(id.startsWith("out"))slot.markOutput();
            }
            w.add(slot);
        }
        return w;
    }
}
