package pat.neoforge.mixin;
import pat.neoforge.PatSky;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;

import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class LocalSky {
    @Shadow private ClientLevel level;
    @Shadow private VertexBuffer starBuffer;
    // The vanilla sky dome, fog, sunrise and blindness checks have run. Replace only the celestial pass.
    @Inject(method="renderSky",at=@At(value="INVOKE",target="Lcom/mojang/blaze3d/systems/RenderSystem;blendFuncSeparate(Lcom/mojang/blaze3d/platform/GlStateManager$SourceFactor;Lcom/mojang/blaze3d/platform/GlStateManager$DestFactor;Lcom/mojang/blaze3d/platform/GlStateManager$SourceFactor;Lcom/mojang/blaze3d/platform/GlStateManager$DestFactor;)V"),cancellable=true)
    private void pat$orbitSky(Matrix4f view,Matrix4f projection,float partial,Camera camera,boolean foggy,Runnable fog,CallbackInfo ci){
        if(PatSky.find(level)==null)return;
        PatSky.draw(level,view,projection,starBuffer,partial,fog);
        ci.cancel();
    }
}
