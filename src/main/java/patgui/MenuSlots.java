package patgui;
import pat.PatLayout;

import net.minecraft.world.inventory.Slot;
import net.minecraft.world.entity.player.Inventory;
import java.util.function.Consumer;

/** Server and client must call this with the same layout before opening a PatScreen. */
public final class MenuSlots {
    private MenuSlots() {}
    @FunctionalInterface public interface Factory {
        Slot create(PatLayout.Cell cell,int x,int y);
    }
    public static void add(PatLayout layout, Inventory player, Consumer<Slot> addSlot, Factory factory) {
        for(var c:layout.slots()) {
            int x=c.x()+1, y=c.y()+1;
            Slot slot=c.kind()==PatLayout.Kind.INVENTORY
                ? new Slot(player,Integer.parseInt(c.key().substring(4)),x,y)
                : factory.create(c,x,y);
            if(slot.x!=x || slot.y!=y) throw new IllegalArgumentException("Invalid slot coordinates: "+c.key());
            addSlot.accept(slot);
        }
    }
}
