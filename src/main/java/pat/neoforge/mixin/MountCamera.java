package pat.neoforge.mixin;

import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pat.neoforge.PatVehicle;

@Mixin(Camera.class)
abstract class MountCamera {
    @Shadow protected abstract void move(float forward,float up,float right);
    @Shadow private float getMaxZoom(float distance){throw new AssertionError();}
    @Inject(method="setup",at=@At("TAIL"))
    private void pat$seat(BlockGetter level,Entity viewer,boolean external,boolean reverse,float partial,CallbackInfo ci){
        var view=PatVehicle.resolve(viewer,external);
        if(view!=null)move(view.forward()-getMaxZoom(view.pullback()),view.up(),view.right());
    }
}
