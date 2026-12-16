package pat;

import java.util.Map;
import java.util.Objects;
import pat.PatTransform.Affine;
import pat.PatTransform.Vec3;

/** Public entry point for reusable PAT animation operations (no Minecraft dependency). */
public final class PatApi {
    private PatApi() {}
    public static PatVisual visual(PatRig rig) { return new PatVisual(rig); }
    public static <T> PatAssembly<T> assembly(PatAssembly.Plan<T> plan, double ticks, boolean assembled) {
        return new PatAssembly<>(plan,ticks,assembled);
    }

    /** One mutable player per animated instance. The caller supplies a common clock in ticks. */
    public static PatAnimation animation(PatRig rig) {
        return new PatAnimation(Objects.requireNonNull(rig));
    }

    /** Define reusable named machine states (idle, running, overloaded, cooling, etc.). */
    public static PatStateController.Builder states(PatAnimation animation) {
        return PatStateController.builder(Objects.requireNonNull(animation));
    }

    /** A reusable one-part rotor; angle advances 360 degrees per period in ticks. */
    public static PatRig spin(PatAssets.Key model,Vec3 axis,Vec3 pivot,double periodTicks) {
        return PatRig.spin(model,axis,pivot,periodTicks);
    }

    /** A reusable one-part linear actuator. Named input progress is clamped to 0..1. */
    public static PatRig slide(PatAssets.Key model,Vec3 direction,double distanceModelUnits) {
        return PatRig.slide(model,direction,distanceModelUnits);
    }

    /** Stateless shortcut for machines already providing their own time and input values. */
    public static Map<String, Affine> pose(PatRig rig, Affine root, double time, Map<String, Double> inputs) {
        return rig.evaluate(root,time,inputs);
    }
}
