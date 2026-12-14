package pat;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import pat.PatMotion.Interpolation;

/** Named, reusable visual states layered over one per-instance PatAnimation player. */
public final class PatStateController {
    private final PatAnimation animation;
    private final Map<String,Map<String,Double>> states;
    private String currentState;

    private PatStateController(PatAnimation animation,Map<String,Map<String,Double>> states,String initial) {
        this.animation=animation;this.states=states;setState(initial);
    }

    public static Builder builder(PatAnimation animation) { return new Builder(animation); }
    public PatAnimation animation() { return animation; }
    /** Name of the current target state. During a transition, inputs may still be moving. */
    public String state() { return currentState; }
    public double input(String name,double now) { return animation.input(name,now); }

    /** Instantly apply a named state. Inputs omitted from its declaration use rig defaults. */
    public PatStateController setState(String name) {
        Map<String,Double> values=state(name);
        values.forEach(animation::set);
        currentState=name;
        return this;
    }

    /** Smoothly move every declared rig input to the selected state's values. */
    public PatStateController transitionTo(String name,double duration,double now,Interpolation easing) {
        PatTransform.requireFinite(duration,now,now+duration);
        if(duration<0||(duration>0&&now+duration<=now))
            throw new IllegalArgumentException("State transition duration must be nonnegative and representable on the clock");
        Objects.requireNonNull(easing,"easing");
        Map<String,Double> values=state(name);
        values.forEach((key,value)->animation.transition(key,value,duration,now,easing));
        currentState=name;
        return this;
    }

    private Map<String,Double> state(String name) {
        Map<String,Double> result=states.get(name);
        if(result==null)throw new IllegalArgumentException("Unknown PAT visual state '"+name+"'. Available states: "+String.join(", ",states.keySet()));
        return result;
    }

    public static final class Builder {
        private final PatAnimation animation;
        private final Map<String,Map<String,Double>> states=new LinkedHashMap<>();
        private Builder(PatAnimation animation) { this.animation=Objects.requireNonNull(animation); }

        /** Define a named state. Unspecified inputs retain the defaults declared by the rig. */
        public Builder state(String name,Map<String,Double> values) {
            if(name==null||!name.matches("[A-Za-z_][A-Za-z0-9_]{0,63}"))
                throw new IllegalArgumentException("PAT visual state names must start with a letter or underscore and contain at most 64 letters, digits or underscores");
            if(states.size()>=128)throw new IllegalArgumentException("PAT visual state limit is 128");
            if(states.containsKey(name))throw new IllegalArgumentException("Duplicate PAT visual state '"+name+"'");
            Objects.requireNonNull(values,"values");
            var complete=new LinkedHashMap<String,Double>(animation.rig().inputs());
            for(var entry:values.entrySet()) {
                if(!complete.containsKey(entry.getKey()))throw new IllegalArgumentException("Unknown input '"+entry.getKey()+"' in visual state '"+name+"'");
                if(entry.getValue()==null||!Double.isFinite(entry.getValue()))throw new IllegalArgumentException("Visual state input must be finite: "+entry.getKey());
                complete.put(entry.getKey(),entry.getValue());
            }
            states.put(name,Collections.unmodifiableMap(complete));
            return this;
        }

        public PatStateController build(String initialState) {
            if(states.isEmpty())throw new IllegalStateException("Declare at least one PAT visual state before build()");
            if(!states.containsKey(initialState))throw new IllegalArgumentException("Initial PAT visual state is not declared: "+initialState);
            return new PatStateController(animation,Collections.unmodifiableMap(new LinkedHashMap<>(states)),initialState);
        }
    }
}
