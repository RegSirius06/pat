package patcompat;

import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.widget.WidgetHolder;
import dev.emi.emi.api.stack.EmiStack;
import pat.PatLayout;
import patgui.RecipePanel;

/** Call from EmiRecipe.addWidgets. */
public final class EmiPanel {
    public static void widgets(WidgetHolder parent,EmiRecipe recipe,RecipePanel panel) {
        var layout=panel.layout();
        parent.addDrawable(0,0,layout.width(),layout.height(),(g,x,y,t)->panel.draw(g,0,0));
        for(var cell:layout.slots()) {
            var item=EmiStack.of(panel.items().get(cell.key()));
            var slot=parent.addSlot(item,cell.x(),cell.y()).drawBack(false);
            if(cell.kind()==PatLayout.Kind.OUTPUT) slot.recipeContext(recipe);
        }
    }
}
