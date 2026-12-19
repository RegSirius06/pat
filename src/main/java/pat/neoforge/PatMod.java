package pat.neoforge;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.minecraft.server.packs.PackType;

/** A mod dependency only: no blocks, registries, world data or custom network packets. */
@Mod("pat")
public final class PatMod {
    public PatMod(IEventBus modBus) {
        modBus.addListener(this::addPacks);
    }
    private void addPacks(AddPackFindersEvent event) {
        if(event.getPackType()==PackType.CLIENT_RESOURCES) event.addRepositorySource(GeneratedPatPack::register);
    }
}
