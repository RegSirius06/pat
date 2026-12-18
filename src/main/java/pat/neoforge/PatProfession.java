package pat.neoforge;

import com.google.common.collect.ImmutableSet;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.*;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.village.VillagerTradesEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Native careers. Register during mod construction, with a unique job block and POI tag. */
public final class PatProfession {
    private PatProfession() {}
    public record Deal(int level,Supplier<ItemCost> cost,Supplier<Optional<ItemCost>> second,
                       Supplier<ItemStack> result,int stock,int xp,float multiplier) {
        public Deal {
            Objects.requireNonNull(cost);
            Objects.requireNonNull(second);
            Objects.requireNonNull(result);
            if(level<1 || level>5 || stock<1 || xp<0 || !Float.isFinite(multiplier) || multiplier<0)
                throw new IllegalArgumentException("Invalid trade terms");
        }
        public MerchantOffer create() {
            var output=result.get().copy();
            if(output.isEmpty() || output.getCount()>output.getMaxStackSize())
                throw new IllegalArgumentException("Invalid result count");
            return new MerchantOffer(cost.get(),second.get(),output,stock,xp,multiplier);
        }
    }
    public static Supplier<VillagerProfession> register(IEventBus bus,ResourceLocation id,
            Supplier<? extends Block> station,SoundEvent sound,List<Deal> deals) {
        if(id.getNamespace().equals("minecraft")) throw new IllegalArgumentException("Use your own namespace");
        var entries=List.copyOf(deals);
        var sites=DeferredRegister.create(Registries.POINT_OF_INTEREST_TYPE,id.getNamespace());
        var jobs=DeferredRegister.create(Registries.VILLAGER_PROFESSION,id.getNamespace());
        var site=sites.register(id.getPath(),()->new PoiType(
            Set.copyOf(station.get().getStateDefinition().getPossibleStates()),1,1));
        var job=jobs.register(id.getPath(),()->new VillagerProfession(id.toString(),
            candidate->candidate.is(site.getKey()),candidate->candidate.is(site.getKey()),
            ImmutableSet.of(),ImmutableSet.of(),sound));
        sites.register(bus);
        jobs.register(bus);
        NeoForge.EVENT_BUS.addListener((VillagerTradesEvent event)->{
            if(event.getType()==job.get()) for(var deal:entries)
                event.getTrades().get(deal.level()).add((entity,random)->deal.create());
        });
        return job;
    }
}
