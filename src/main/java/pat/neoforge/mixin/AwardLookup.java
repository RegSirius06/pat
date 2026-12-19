package pat.neoforge.mixin;

import java.util.Map;
import net.minecraft.advancements.*;
import net.minecraft.client.multiplayer.ClientAdvancements;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.*;

@Mixin(ClientAdvancements.class)
abstract class AwardLookup implements patgui.Discovery.Awards {
    @Shadow @Final private Map<AdvancementHolder,AdvancementProgress> progress;
    @Override public boolean pat$completed(ResourceLocation key){
        var entry=((ClientAdvancements)(Object)this).get(key);
        if(entry==null)return false;
        var p=progress.get(entry);
        return p!=null&&p.isDone();
    }
}
