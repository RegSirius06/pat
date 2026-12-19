package pat.neoforge;

import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import pat.*;
import java.util.*;

/** Optional ground probes and animation events, evaluated near the camera only. */
public final class PatGait {
    private static final class State{
        final PatDynamics.Spring[] offsets={new PatDynamics.Spring(),new PatDynamics.Spring()};
        final PatDynamics.Spring yaw=new PatDynamics.Spring();
        final double[] heights=new double[2];
        long last=Long.MIN_VALUE,step=Long.MIN_VALUE;
    }
    private static final Map<LivingEntity,State> states=new WeakHashMap<>();
    private static final PatTransform.Vec3 DOWN=new PatTransform.Vec3(0,0,-1);
    public static void sample(LivingEntity e,PatVisual v,double spacing,double length,ResourceLocation footstep,ParticleOptions dust){
        if(v.value("distance",0)>Math.min(PatProfile.quality.distance,32)||e.isPassenger()||e.isSwimming())return;
        if(!(length>0&&spacing>0))throw new IllegalArgumentException("Invalid leg geometry");
        var state=states.computeIfAbsent(e,k->new State());
        long tick=e.level().getGameTime();
        double time=tick+v.value("partial_tick",0);
        double yaw=v.value("head_yaw",0);
        v.set("look_lag",Math.clamp(yaw-state.yaw.sample(yaw,time,.55),-35,35));
        double turn=Math.toRadians(e.yBodyRot);
        double phase=v.value("walk_phase",0)*.666;
        long step=(long)Math.floor(phase/Math.PI);
        for(int i=0;i<2;i++){
            double shift=spacing*(i==0?-1:1);
            var centre=e.position().add(shift*Math.cos(turn),0,shift*Math.sin(turn));
            if(state.last!=tick){
                var hit=e.level().clip(new ClipContext(centre.add(0,.55,0),centre.add(0,-.55,0),
                    ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,e));
                state.heights[i]=hit.getType()==HitResult.Type.MISS||!e.onGround()?0:Math.clamp(hit.getLocation().y-centre.y,0,length*.7);
            }
            double offset=state.offsets[i].sample(state.heights[i],time,.85);
            var leg=PatDynamics.leg(PatTransform.Vec3.ZERO,new PatTransform.Vec3(0,-length+offset,0),DOWN,length*.5,length*.5);
            String key=i==0?"left_":"right_";
            v.set(key+"hip",leg.upperPitch()).set(key+"knee",leg.lowerPitch());
            if(i==Math.floorMod(step,2)&&state.step!=Long.MIN_VALUE&&step==state.step+1&&e.onGround()&&v.value("walk_speed",0)>.15){
                if(footstep!=null)PatAmbience.play(footstep,e.getUUID(),centre,SoundSource.NEUTRAL);
                if(dust!=null)PatParticles.emit(e.level(),dust,centre.x,centre.y+.04,centre.z,0,.03,0);
            }
        }
        state.step=step;state.last=tick;
    }
    private PatGait(){}
}
