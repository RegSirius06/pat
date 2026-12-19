package patgui;

import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.*;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;

/** Optional. The host supplies content and JEI retains all interaction with slots. */
public abstract class JeiCategory<T> implements IRecipeCategory<T> {
    public abstract RecipePanel panel(T card);
    public abstract List<ItemStack> alternatives(T card,int input);
    @Override public final void setRecipe(IRecipeLayoutBuilder b,T card,IFocusGroup focus){
        var view=panel(card);
        for(var slot:view.layout().slots()){
            var id=slot.key();
            if(id.equals("fluid") && card instanceof ViewerCard v){
                b.addSlot(RecipeIngredientRole.INPUT,slot.x()+1,slot.y()+1).addFluidStack(v.liquid(),v.amount());
                continue;
            }
            var role=id.startsWith("out")?RecipeIngredientRole.OUTPUT:id.startsWith("in")?
                    RecipeIngredientRole.INPUT:RecipeIngredientRole.CATALYST;
            var builder=b.addSlot(role,slot.x()+1,slot.y()+1);
            if(role==RecipeIngredientRole.INPUT)builder.addItemStacks(alternatives(card,Integer.parseInt(id.substring(2))));
            else builder.addItemStack(view.items().get(id));
        }
    }
    @Override public final void draw(T card,IRecipeSlotsView slots,GuiGraphics g,double x,double y){
        panel(card).draw(g,0,0);
    }
}
