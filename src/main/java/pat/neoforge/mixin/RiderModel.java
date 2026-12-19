package pat.neoforge.mixin;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pat.neoforge.PatVehicle;

@Mixin(PlayerModel.class)
abstract class RiderModel {
    @Inject(method="setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",at=@At("TAIL"))
    private void pat$sit(LivingEntity rider,float phase,float speed,float age,float yaw,float pitch,CallbackInfo ci){
        var pose=PatVehicle.pose(rider);
        if(pose==null||!rider.isPassenger())return;
        PlayerModel<?> m=(PlayerModel<?>)(Object)this;
        m.rightArm.xRot=m.leftArm.xRot=(float)Math.toRadians(pose.arms());
        m.rightLeg.xRot=m.leftLeg.xRot=(float)Math.toRadians(pose.legs());
        m.rightSleeve.copyFrom(m.rightArm);m.leftSleeve.copyFrom(m.leftArm);
        m.rightPants.copyFrom(m.rightLeg);m.leftPants.copyFrom(m.leftLeg);
        for(var part:pose.hidden())switch(part){
            case HEAD->{m.head.visible=false;m.hat.visible=false;}
            case ARMS->{m.rightArm.visible=m.leftArm.visible=m.rightSleeve.visible=m.leftSleeve.visible=false;}
            case LEGS->{m.rightLeg.visible=m.leftLeg.visible=m.rightPants.visible=m.leftPants.visible=false;}
            case BODY->{m.body.visible=false;m.jacket.visible=false;}
        }
    }
}
