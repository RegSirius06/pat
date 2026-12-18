package patguild;

import java.util.*;
import pat.neoforge.PatProfession;
import pat.neoforge.PatProfession.Deal;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.*;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod("patguild")
public final class Guild {
    public Guild(IEventBus bus) {
        var blocks=DeferredRegister.createBlocks("patguild");
        var items=DeferredRegister.createItems("patguild");
        var bench=blocks.registerBlock("bench",Bench::new,BlockBehaviour.Properties.of().strength(2));
        items.registerSimpleBlockItem(bench);
        blocks.register(bus);
        Bench.MENUS.register(bus);
        items.register(bus);
        PatProfession.register(bus,ResourceLocation.parse("patguild:engineer"),bench,
            SoundEvents.VILLAGER_WORK_TOOLSMITH,List.of(
                buy(1,Items.COPPER_INGOT,10,2),sell(1,Items.REDSTONE,4,1,2),
                buy(2,Items.IRON_INGOT,6,10),sell(2,Items.REPEATER,2,3,5),
                buy(3,Items.QUARTZ,12,20),sell(3,Items.PISTON,2,4,10),
                sell(4,Items.COMPARATOR,3,4,15),sell(4,Items.OBSERVER,2,5,15),
                new Deal(5,()->new ItemCost(Items.EMERALD,8),()->Optional.of(new ItemCost(Items.IRON_INGOT,3)),
                    ()->new ItemStack(Items.HOPPER,4),4,30,0.1f),
                sell(5,Items.CRAFTER,1,12,30)));
    }
    static Deal buy(int level,Item item,int count,int xp) {
        return new Deal(level,()->new ItemCost(item,count),Optional::empty,()->new ItemStack(Items.EMERALD),16,xp,.05f);
    }
    static Deal sell(int level,Item item,int count,int price,int xp) {
        return new Deal(level,()->new ItemCost(Items.EMERALD,price),Optional::empty,()->new ItemStack(item,count),12,xp,.05f);
    }
}
