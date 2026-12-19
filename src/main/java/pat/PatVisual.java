package pat;

import pat.PatTransform.Affine;
import pat.PatTransform.Vec3;

import java.util.*;

/** Scene inputs by default. PatApi.visual creates a persistent PATRIG player instead. */
public final class PatVisual {
    private Map<String,PatFinish> finishes;
    public PatVisual finish(String bone,PatFinish value){
        if(finishes==null)finishes=new HashMap<>();
        finishes.put(bone,value);return this;
    }
    public PatFinish finish(String bone){return finishes==null?null:finishes.get(bone);}
    private final Map<String, Double> values = new HashMap<>();
    private final Map<String, Object> items = new HashMap<>(), fluids = new HashMap<>();
    private final Map<String, String> labels = new HashMap<>();

    public PatVisual set(String key, double value) {
        PatTransform.requireFinite(value);
        if (animation != null) animation.set(key, value);
        else values.put(key, value);
        return this;
    }

    public PatVisual set(String key, boolean value) {
        return set(key, value ? 1 : 0);
    }

    public PatVisual set(String key, Vec3 v) {
        return set(key + ".x", v.x()).set(key + ".y", v.y()).set(key + ".z", v.z());
    }

    public PatVisual set(String key, Enum<?> value) {
        labels.put(key, value.name().toLowerCase(Locale.ROOT));
        return set(key, value.ordinal());
    }

    public PatVisual color(String key, int argb) {
        return set(key, animation == null ? Integer.toUnsignedLong(argb) : argb & 0xffffff);
    }

    public PatVisual item(String key, Object stack) {
        items.put(key, stack);
        return this;
    }

    public PatVisual fluid(String key, Object stack) {
        fluids.put(key, stack);
        return this;
    }

    public Object item(String key) {
        return items.get(key);
    }

    public Object fluid(String key) {
        return fluids.get(key);
    }

    public void forEachFluid(java.util.function.BiConsumer<String, Object> action) {
        fluids.forEach(action);
    }

    public PatVisual connections(int mask) {
        if ((mask & ~63) != 0) throw new IllegalArgumentException("Expected 6 connection bits");
        for (var d : PatTransform.Direction.values())
            set("connected." + d.name().toLowerCase(Locale.ROOT), (mask & (1 << d.ordinal())) != 0);
        labels.put("node", PatConnections.classify(mask).name().toLowerCase(Locale.ROOT));
        return set("connections", mask)
                .set("sides", Integer.bitCount(mask))
                .set("straight", mask == 3 || mask == 12 || mask == 48);
    }

    public double value(String name, double fallback) {
        Double n = values.get(name);
        if (n != null) return n;
        int dot = name.indexOf('.');
        if (dot > 0 && labels.containsKey(name.substring(0, dot)))
            return name.substring(dot + 1).equals(labels.get(name.substring(0, dot))) ? 1 : 0;
        return fallback;
    }

    private PatStructure.Layout layout;

    public PatVisual structure(PatStructure.Layout layout) {
        this.layout = Objects.requireNonNull(layout);
        return this;
    }

    PatStructure.Layout layout() {
        return layout;
    }

    public void clear() {
        layout = null;
        if (animation != null) {
            rig().inputs().keySet().forEach(animation::resetInput);
            resetIntegrals();
        }
        values.clear();
        items.clear();
        fluids.clear();
        labels.clear();
    }

    public PatVisual() {
        animation = null;
    }

    public record Part(Affine transform, PatRig.Layer layer, int rgb, int emission) {}

    /** Drawable parts only, in parent-first order. Values include named formulas and time. */
    public record Frame(Map<String, Part> parts, Map<String, Double> values) {
        public Frame {
            parts = Collections.unmodifiableMap(new LinkedHashMap<>(parts));
            values = Map.copyOf(values);
        }
    }

    private record Integral(double phase, double rate) {}

    private final PatAnimation animation;
    private Map<String, Integral> history = Map.of();
    private double lastTime, lastSample;

    PatVisual(PatRig rig) {
        animation = PatApi.animation(rig);
    }

    public PatAnimation animation() {
        if (animation == null)
            throw new IllegalStateException("Create a rig player with PatApi.visual(rig)");
        return animation;
    }

    public PatRig rig() {
        return animation().rig();
    }

    public PatVisual vector(String key, Vec3 v) {
        for (String suffix : new String[] {"_x", "_y", "_z"})
            if (!rig().inputs().containsKey(key + suffix))
                throw new IllegalArgumentException("Missing input " + key + suffix);
        return set(key + "_x", v.x()).set(key + "_y", v.y()).set(key + "_z", v.z());
    }

    /** Explicit visual code, independent of enum declaration order. */
    public <E extends Enum<E>> PatVisual set(
            String key, E state, java.util.function.ToIntFunction<E> code) {
        return set(key, code.applyAsInt(Objects.requireNonNull(state)));
    }

    public void resetIntegrals() {
        history = Map.of();
    }

    public Frame frame(Affine root, double now) {
        var rig = rig();
        double time = animation.time(now);
        var values = new HashMap<String, Double>();
        values.put("time", time);
        for (String input : rig.inputs().keySet()) values.put(input, animation.input(input, now));
        var pending = new HashMap<String, Integral>();
        for (var c : rig.calculations) {
            try {
                double n = c.formula().value(values);
                if (c.integral()) {
                    // Hold the previous sample until the change. Rendering twice never advances
                    // twice.
                    var old = now < lastSample ? null : history.get(c.name());
                    double phase = old == null ? 0 : old.phase + (time - lastTime) * old.rate;
                    PatTransform.requireFinite(phase);
                    pending.put(c.name(), new Integral(phase, n));
                    n = phase;
                }
                values.put(c.name(), n);
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException(
                        "PATRIG line " + c.line() + " (" + c.name() + "): " + ex.getMessage(), ex);
            }
        }
        var matrices = rig.transforms(root, time, values);
        var draw = new LinkedHashMap<String, Part>();
        for (var part : rig.rig().parts()) {
            if (part.parent() != null && !draw.containsKey(part.parent())) continue;
            var style = rig.styles.get(part.name());
            if (style != null && style.visible().value(values) == 0) continue;
            var layer = style == null ? PatRig.Layer.SOLID : style.layer();
            int rgb =
                    style == null
                            ? 0xffffff
                            : (int) Math.clamp(style.tint().value(values), 0, 0xffffff);
            int emission =
                    style == null
                            ? 0
                            : (int) Math.round(Math.clamp(style.emission().value(values), 0, 15));
            draw.put(part.name(), new Part(matrices.get(part.name()), layer, rgb, emission));
        }
        var frame = new Frame(draw, values);
        history = pending;
        lastTime = time;
        lastSample = now;
        return frame;
    }
}
