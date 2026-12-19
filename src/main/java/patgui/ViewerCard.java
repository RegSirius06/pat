package patgui;
import java.util.List;
import pat.PatProcess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;

/** A compact recipe with real stacks for the viewer's native navigation and tooltips. */
public interface ViewerCard {
    ResourceLocation id();
    ItemStack machine();
    default ItemStack addon(){return ItemStack.EMPTY;}
    List<List<ItemStack>> inputs();
    List<ItemStack> outputs();
    PatProcess process();
    default PatProcess.Slot fluidInput(){
        return process().slots().stream().filter(s->s.medium()==PatProcess.Medium.FLUID
                &&s.role()==PatProcess.Role.INPUT).findFirst().orElse(null);
    }
    default int amount(){var s=fluidInput();return s==null?0:s.amount();}
    default Fluid liquid(){return BuiltInRegistries.FLUID.get(ResourceLocation.parse(fluidInput().options().getFirst()));}
    default RecipePanel panel(){return ProcessLayout.of(machine(),addon(),inputs(),outputs(),process());}
}
