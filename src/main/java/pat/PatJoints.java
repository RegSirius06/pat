package pat;

import static java.lang.Math.*;

import pat.PatTransform.*;

/** Relative to vanilla limb pivots. +Y points down and -Z is forward. All dimensions in pixels. */
public final class PatJoints {
    private PatJoints() {}

    private static Affine down(double y) {
        return Affine.translation(new Vec3(0, y, 0));
    }

    private static Affine pitch(double angle) {
        return Affine.rotation(Direction.EAST.vector(), angle);
    }

    public static Affine local(String anchor, PatVisual v) {
        return local(anchor, v::value);
    }

    interface Input {
        double value(String key, double fallback);
    }

    static Affine local(String anchor, Input v) {
        if (anchor.equals("back")) return Affine.translation(new Vec3(0, 0, 2));
        if (anchor.equals("belt")) return down(12);
        boolean left = anchor.startsWith("left_");
        if (!left && !anchor.startsWith("right_")) return Affine.IDENTITY;
        String side = left ? "left_" : "right_";
        String kind = anchor.substring(side.length());
        boolean arm =
                kind.equals("forearm")
                        || kind.equals("hand")
                        || kind.equals("elbow")
                        || kind.equals("wrist");
        boolean leg =
                kind.equals("shin")
                        || kind.equals("foot")
                        || kind.equals("knee")
                        || kind.equals("ankle");
        if (!arm && !leg) return Affine.IDENTITY;
        double swing = 0;
        if (v.value("auto_joints", 0) > 0) {
            double gait =
                    cos(v.value("walk_phase", 0) * .6662 + (left ? PI : 0))
                            * clamp(v.value("walk_speed", 0), 0, 1);
            if (arm) {
                boolean main = left == (v.value("left_handed", 0) != 0);
                swing = 10 + 25 * max(0, gait);
                if (main) swing += 55 * sin(PI * clamp(v.value("attack_progress", 0), 0, 1));
                if (v.value("using", 0) > 0 && left == (v.value("using_left", 0) != 0)) swing += 42;
            } else swing = 38 * max(0, -gait) + 35 * clamp(v.value("sneaking", 0), 0, 1);
        }
        double bend = clamp(v.value(side + (arm ? "elbow" : "knee"), swing), 0, 150);
        var segment = down(6).multiply(pitch(arm ? -bend : bend));
        if (kind.equals("hand")
                || kind.equals("foot")
                || kind.equals("wrist")
                || kind.equals("ankle")) {
            double angle = clamp(v.value(side + (arm ? "wrist" : "ankle"), 0), -90, 90);
            segment = segment.multiply(down(arm ? 4 : 6)).multiply(pitch(angle));
        }
        return segment;
    }

    /** A neutral, upright reference pose for standalone previews. */
    static Affine mannequin(String name, boolean slim) {
        double sign = name.startsWith("left_") ? 1 : name.startsWith("right_") ? -1 : 0;
        boolean leg =
                name.endsWith("_leg")
                        || name.endsWith("_thigh")
                        || name.endsWith("_shin")
                        || name.endsWith("_foot")
                        || name.endsWith("_knee")
                        || name.endsWith("_ankle");
        var offset =
                sign == 0
                        ? Vec3.ZERO
                        : new Vec3(sign * (leg ? 1.9 : 5), leg ? 12 : slim ? 2.5 : 2, 0);
        return Affine.translation(new Vec3(8, 24, 8))
                .multiply(Affine.rotation(Direction.EAST.vector(), 180))
                .multiply(Affine.translation(offset));
    }
}
