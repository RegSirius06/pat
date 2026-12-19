package patgui;

import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import pat.PatLayout;

/** Shared category art and named item bindings. Host mods register their own categories. */
public record RecipePanel(PatLayout layout, Component title, Panel.Data data, Map<String,ItemStack> items, PatTheme theme) {
    public RecipePanel(PatLayout layout,Component title,Panel.Data data,Map<String,ItemStack> items){
        this(layout,title,data,items,new PatTheme(Map.of(),null,null));
    }
    public RecipePanel themed(PatTheme style){return new RecipePanel(layout,title,data,items,Objects.requireNonNull(style));}
    public RecipePanel {
        items=Map.copyOf(items);
        for(var cell:layout.cells()) {
            if(cell.kind()==PatLayout.Kind.BUTTON || cell.kind()==PatLayout.Kind.INVENTORY)
                throw new IllegalArgumentException("Recipe views cannot own interactive menu controls");
            if(cell.slot()>=0 && !items.containsKey(cell.key()))
                throw new IllegalArgumentException("Unbound recipe item "+cell.key());
        }
    }
    public void draw(GuiGraphics g,int x,int y) { Panel.draw(g,layout,x,y,title,data,theme); }
}
