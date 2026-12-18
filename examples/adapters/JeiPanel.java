package patcompat;

import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.recipe.RecipeIngredientRole;
import pat.PatLayout;
import patgui.RecipePanel;

/** Call from IRecipeCategory.setRecipe and call panel.draw(graphics,0,0) in draw. */
public final class JeiPanel {
    public static void slots(IRecipeLayoutBuilder builder,RecipePanel panel) {
        for(var cell:panel.layout().slots()) {
            var role=cell.kind()==PatLayout.Kind.OUTPUT ? RecipeIngredientRole.OUTPUT : RecipeIngredientRole.INPUT;
            builder.addSlot(role,cell.x()+1,cell.y()+1).addItemStack(panel.items().get(cell.key()));
        }
    }
}
