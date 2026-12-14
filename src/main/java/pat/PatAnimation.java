package pat;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import pat.PatMotion.Interpolation;
import pat.PatTransform.Affine;

/** Per-instance animation player. No thread, scheduler, game tick, world or networking access.
 * All clock arguments use the same caller-owned clock, in ticks (fractional ticks allowed).
 * Use on a single owning thread; an immutable PatRig can be shared by any number of players.
 */
public final class PatAnimation {
    private final PatRig rig;
    private final Map<String, Input> inputs = new HashMap<>();
    private double anchorClock, anchorPhase, speed=1;
    private boolean playing=true;

    private record Input(double from,double target,double start,double duration,Interpolation easing) {
        double at(double now) {
            if(duration==0 || now>=start+duration)return target;
            if(now<=start || easing==Interpolation.STEP)return from;
            double f=(now-start)/duration;
            if(easing==Interpolation.SMOOTH)f=f*f*(3-2*f);
            return from*(1-f)+target*f;
        }
    }

    PatAnimation(PatRig rig) { this.rig=Objects.requireNonNull(rig); }
    public PatRig rig() { return rig; }
    public boolean isPlaying() { return playing; }
    public double speed() { return speed; }

    /** Initial phase equals the caller's clock. Use seek(0, now) for a newly started local timeline. */
    public double time(double now) {
        PatTransform.requireFinite(now);
        double result=playing?anchorPhase+(now-anchorClock)*speed:anchorPhase;
        PatTransform.requireFinite(result);
        return result;
    }
    public PatAnimation seek(double phase,double now) {
        PatTransform.requireFinite(phase,now); anchorPhase=phase;anchorClock=now;return this;
    }
    public PatAnimation speed(double multiplier,double now) {
        PatTransform.requireFinite(multiplier);
        seek(time(now),now);speed=multiplier;return this;
    }
    public PatAnimation pause(double now) {
        seek(time(now),now);playing=false;return this;
    }
    public PatAnimation play(double now) {
        seek(time(now),now);playing=true;return this;
    }
    private void checkInput(String name) {
        if(!rig.inputs().containsKey(name))throw new IllegalArgumentException("Unknown animation input '"+name+"'. Declare it in the PATRIG file.");
    }
    public double input(String name,double now) {
        PatTransform.requireFinite(now);checkInput(name);
        Input value=inputs.get(name);
        return value==null?rig.inputs().get(name):value.at(now);
    }
    /** Assign an input immediately. Does not change the time clock. */
    public PatAnimation set(String name,double value) {
        checkInput(name);PatTransform.requireFinite(value);
        inputs.put(name,new Input(value,value,0,0,Interpolation.STEP));return this;
    }
    /** Interpolate from the current input (even if it was already moving). Input transitions use the external clock,
     * independently of the time channel's pause/speed. This lets machine-state updates finish while idle.
     */
    public PatAnimation transition(String name,double target,double duration,double now,Interpolation easing) {
        PatTransform.requireFinite(target,duration,now,now+duration);
        if(duration<0 || (duration>0 && now+duration<=now))throw new IllegalArgumentException("Transition duration must be nonnegative and representable on the clock");
        Objects.requireNonNull(easing,"easing");
        double current=input(name,now);
        inputs.put(name,new Input(current,target,now,duration,easing));return this;
    }
    public PatAnimation resetInput(String name) {checkInput(name);inputs.remove(name);return this;}

    public Map<String,Affine> pose(Affine root,double now) {
        double phase=time(now);
        var values=new HashMap<String,Double>();
        inputs.forEach((name,value)->values.put(name,value.at(now)));
        return PatApi.pose(rig,root,phase,values);
    }
    public Map<String,Affine> pose(PatTransform.Mount mount,double now) {
        return pose(mount.modelTransform(),now);
    }
}
