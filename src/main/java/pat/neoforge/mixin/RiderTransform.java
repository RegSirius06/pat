package pat.neoforge.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pat.neoforge.PatVehicle;

@Mixin(PlayerRenderer.class)
abstract class RiderTransform {
    @Inject(method="setupRotations(Lnet/minecraft/client/player/AbstractClientPlayer;Lcom/mojang/blaze3d/vertex/PoseStack;FFFF)V",at=@At("TAIL"))
    private void pat$pose(AbstractClientPlayer player,PoseStack stack,float age,float yaw,float partial,float scale,CallbackInfo ci){
        var pose=PatVehicle.pose(player);
        if(pose==null)return;
        stack.translate(pose.x(),pose.y(),pose.z());
        stack.translate(0,1,0);
        stack.mulPose(Axis.XP.rotationDegrees(pose.pitch()));
        stack.mulPose(Axis.ZP.rotationDegrees(pose.roll()));
        stack.translate(0,-1,0);
    }
}
