package pat;

import java.util.SplittableRandom;
import pat.PatTransform.Vec3;

/** Continuous channels sampled from absolute time. Units are game ticks, blocks and degrees. */
public final class PatDynamics {
    private PatDynamics(){}
    public record Drive(double distance,double radius,double door,double supports,double throttle,double steering){
        public Drive{
            if(!Double.isFinite(distance+radius+door+supports+throttle+steering)||radius<=0)throw new IllegalArgumentException("Invalid drive");
        }
        public PatVisual apply(PatVisual v){
            double spin=distance/radius;
            return v.set("wheel",Math.toDegrees(spin)%360).set("tread",distance-Math.floor(distance))
                .set("door",ease(door)).set("supports",ease(supports))
                .set("throttle",PatLayout.fraction(throttle)).set("steering",Math.clamp(steering,-1d,1d));
        }
    }
    public static double ease(double u){u=PatLayout.fraction(u);return u*u*(3-2*u);}
    public static double wave(double time,double frequency,int index,double lag,double amplitude){
        return amplitude*Math.sin(time*frequency-index*lag);
    }
    public static double variant(long seed,long cycle,int choices){
        if(choices<1)throw new IllegalArgumentException("No variants");
        return new SplittableRandom(seed^(cycle*0x9E3779B97F4A7C15L)).nextInt(choices);
    }
    public static final class Spring {
        private double value,velocity,previous=Double.NaN;
        public double sample(double target,double tick,double rate){
            if(!Double.isFinite(target+tick+rate)||rate<=0)throw new IllegalArgumentException("Invalid spring");
            double dt=tick-previous;
            previous=tick;
            if(!(dt>=0&&dt<=40)){value=target;velocity=0;return value;}
            double d=value-target,k=velocity+rate*d,falloff=Math.exp(-rate*dt);
            value=target+(d+k*dt)*falloff;
            velocity=(velocity-rate*k*dt)*falloff;
            return value;
        }
    }
    /** Foot target from a sampled floor, with a knee pole and reach limit. */
    public record Leg(Vec3 knee,Vec3 foot,double upperPitch,double lowerPitch){}
    public static Leg leg(Vec3 hip,Vec3 desired,Vec3 pole,double thigh,double shin){
        var delta=desired.subtract(hip);
        double length=Math.sqrt(delta.dot(delta));
        var n=length<1e-10?new Vec3(0,-1,0):delta.times(1/length);
        var foot=hip.add(n.times(Math.clamp(length,Math.max(1e-10,Math.abs(thigh-shin)),thigh+shin)));
        var knee=PatTracks.joint(hip,foot,pole,thigh,shin);
        var a=knee.subtract(hip);var b=foot.subtract(knee);
        double upper=Math.toDegrees(Math.atan2(-a.z(),-a.y()));
        return new Leg(knee,foot,upper,Math.toDegrees(Math.atan2(-b.z(),-b.y()))-upper);
    }
}
