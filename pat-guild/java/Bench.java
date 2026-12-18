package patguild;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.registries.*;
import pat.PatLayout;
import patgui.MenuSlots;

public final class Bench extends Block {
    static final DeferredRegister<MenuType<?>> MENUS=DeferredRegister.create(Registries.MENU,"patguild");
    static final java.util.function.Supplier<MenuType<Sort>> TYPE=MENUS.register("sort",
        ()->new MenuType<>((id,inv)->new Sort(id,inv,ContainerLevelAccess.NULL),FeatureFlags.DEFAULT_FLAGS));
    public Bench(Properties properties) { super(properties); }
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player p,BlockHitResult hit) {
        if(!level.isClientSide) p.openMenu(new SimpleMenuProvider(
            (id,inv,player)->new Sort(id,inv,ContainerLevelAccess.create(level,pos)),getName()));
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
    public static final class Sort extends AbstractContainerMenu {
        static final PatLayout UI=PatLayout.load(PatLayout.class,"/assets/patgui/gui/alloy.patgui");
        private final SimpleContainer tray=new SimpleContainer(5);
        private final ContainerLevelAccess access;
        Sort(int id,Inventory inv,ContainerLevelAccess access) {
            super(TYPE.get(),id);
            this.access=access;
            MenuSlots.add(UI,inv,this::addSlot,(cell,x,y)->new Slot(tray,cell.slot(),x,y) {
                @Override public boolean mayPlace(ItemStack stack) { return cell.kind()!=PatLayout.Kind.OUTPUT; }
            });
        }
        @Override public boolean stillValid(Player p) {
            return access.evaluate((l,pos)->l.getBlockState(pos).getBlock() instanceof Bench
                && p.canInteractWithBlock(pos,4.0),true);
        }
        @Override public boolean clickMenuButton(Player p,int id) {
            if(id!=0 || p.containerMenu!=this || !stillValid(p) || !tray.getItem(4).isEmpty()) return false;
            for(int i=0;i<4;i++) if(!tray.getItem(i).isEmpty()) {
                tray.setItem(4,tray.removeItem(i,1));
                broadcastChanges();
                return true;
            }
            return false;
        }
        @Override public ItemStack quickMoveStack(Player p,int idx) {
            if(idx<0 || idx>=slots.size()) return ItemStack.EMPTY;
            var s=getSlot(idx);
            var original=s.getItem();
            if(original.isEmpty()) return ItemStack.EMPTY;
            var before=original.copy();
            if(!(idx<5?moveItemStackTo(original,5,slots.size(),true):moveItemStackTo(original,0,4,false)))
                return ItemStack.EMPTY;
            if(original.isEmpty()) s.setByPlayer(ItemStack.EMPTY);
            else s.setChanged();
            s.onTake(p,original);
            return before;
        }
        @Override public void removed(Player p) {
            super.removed(p);
            if(!p.level().isClientSide) clearContainer(p,tray);
        }
    }
}
