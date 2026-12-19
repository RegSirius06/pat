package pat.neoforge;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.level.Level;
import pat.PatProfile;

/** Shared allowance for client animation ticks and procedural emitters. No client class in the public signature. */
public final class PatParticles {
    private PatParticles(){}
    private static long tick;
    private static int used;
    static boolean take(Level world){
        if(!world.isClientSide||patgui.PatControls.disabled("particles.off"))return false;
        if(tick!=world.getGameTime()){used=0;tick=world.getGameTime();}
        if(used>=PatProfile.quality.particles)return false;
        used++;
        return true;
    }
    public static void emit(Level world,ParticleOptions type,double x,double y,double z,double vx,double vy,double vz){
        if(take(world))world.addParticle(type,x,y,z,vx,vy,vz);
    }
}
