package pat.neoforge.mixin;
import pat.neoforge.PatSky;


import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientLevel.class)
abstract class LocalColors {
    @Inject(method="getSkyDarken(F)F",at=@At("RETURN"),cancellable=true)
    private void pat$brightness(float partial,CallbackInfoReturnable<Float> result){
        var world=(ClientLevel)(Object)this;
        if(PatSky.find(world)!=null)result.setReturnValue(PatSky.find(world).light(world,partial,result.getReturnValue()));
    }
    @Inject(method="getSkyColor",at=@At("RETURN"),cancellable=true)
    private void pat$sky(Vec3 pos,float partial,CallbackInfoReturnable<Vec3> result){
        var world=(ClientLevel)(Object)this;
        if(PatSky.find(world)!=null)result.setReturnValue(PatSky.find(world).tint(world,partial,result.getReturnValue()));
    }
    @Inject(method="getCloudColor",at=@At("RETURN"),cancellable=true)
    private void pat$clouds(float partial,CallbackInfoReturnable<Vec3> result){
        var world=(ClientLevel)(Object)this;
        if(PatSky.find(world)!=null)result.setReturnValue(PatSky.find(world).tint(world,partial,result.getReturnValue()));
    }
}
