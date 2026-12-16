import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import pat.neoforge.PatVisuals;

/** Call register on your client mod bus. Implement State on the consuming block entity. */
public final class TurntableClient {
    public interface State {
        double rpm();
        boolean running();
        boolean broken();
        int rgb();
        int energy();
        int capacity();
        ItemStack product();
    }

    public static <T extends BlockEntity & State> void register(IEventBus bus, Supplier<BlockEntityType<T>> type) {
        PatVisuals.blockEntity(bus, type, ResourceLocation.fromNamespaceAndPath("factory", "turntable"),
            (machine, inputs, partialTick) -> inputs
                .set("rpm", machine.rpm())
                .set("running", machine.running())
                .set("broken", machine.broken())
                .color("paint", machine.rgb())
                .set("energy", machine.energy())
                .set("capacity", machine.capacity())
                .item("product", machine.product()));
    }
}
