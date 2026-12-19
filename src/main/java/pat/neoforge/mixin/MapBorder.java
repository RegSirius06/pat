package pat.neoforge.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.MapRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.level.saveddata.maps.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MapRenderer.class)
abstract class MapBorder {
    @Inject(method="render",at=@At("TAIL"))
    private void pat$frame(PoseStack pose,MultiBufferSource buffers,MapId id,MapItemSavedData data,boolean frame,int light,CallbackInfo ci){
        patgui.Vanilla.mapBorder(pose,buffers);
    }
}
