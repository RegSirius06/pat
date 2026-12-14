package pat;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import pat.PatMotion.Interpolation;
import pat.PatMotion.Key;
import pat.PatMotion.Part;
import pat.PatMotion.Playback;
import pat.PatMotion.Pose;
import pat.PatMotion.Rig;
import pat.PatMotion.Rotation;
import pat.PatMotion.Track;
import pat.PatTransform.Affine;
import pat.PatTransform.BaseVariant;
import pat.PatTransform.Contact;
import pat.PatTransform.Direction;
import pat.PatTransform.Mount;
import pat.PatTransform.Vec3;

public final class PatMotionTests {
    private static int assertions;
    private static final Vec3 X = new Vec3(1, 0, 0), Y = new Vec3(0, 1, 0), Z = new Vec3(0, 0, 1);

    public static void main(String[] args) {
        mounts();
        motion();
        tracks();
        invalid();
        System.out.println("PASS: " + assertions + " motion assertions (24 mounts, nested transforms, tracks, contact, invalid rigs)");
    }

    private static void mounts() {
        Set<String> orientations = new HashSet<>();
        for (Direction support : Direction.values()) {
            for (int roll = 0; roll < 4; roll++) {
                Mount mount = new Mount(support, roll);
                equal(mount.toWorld(Direction.DOWN), support);
                equal(mount.toWorld(Direction.UP), support.opposite());
                check(orientations.add(mount.toWorld(Direction.NORTH) + "/" + support), "duplicate orientation");
                Affine rot = mount.rotation(), m = mount.modelTransform();
                near(rot.vector(X).cross(rot.vector(Y)), rot.vector(Z));
                near(m.point(new Vec3(8, 8, 8)), new Vec3(8, 8, 8));
                // The base always lies exactly on the plane toward the supporting block.
                near(m.point(new Vec3(8, 0, 8)), new Vec3(8, 8, 8).add(support.vector().times(8)));
                near(mount.modelTransform(8).point(new Vec3(8, 0, 8)), new Vec3(8, 8, 8).add(support.vector().times(16)));
                near(mount.modelTransform(-2).point(new Vec3(8, 0, 8)), new Vec3(8, 8, 8).add(support.vector().times(6)));
                for (Direction d : Direction.values()) {
                    equal(mount.toLocal(mount.toWorld(d)), d);
                    equal(mount.toWorld(mount.toLocal(d)), d);
                }
                for (int x : new int[]{0, 16}) for (int y : new int[]{0, 16}) for (int z : new int[]{0, 16}) {
                    Vec3 corner = m.point(new Vec3(x, y, z));
                    check(isBoundary(corner.x()) && isBoundary(corner.y()) && isBoundary(corner.z()), "corner left block");
                }
            }
        }
        equal(orientations.size(), 24);
        near(new Mount(Direction.DOWN, 0).modelTransform().point(new Vec3(1, 2, 3)), new Vec3(1, 2, 3));
        equal(new Mount(Direction.DOWN, 1).toWorld(Direction.NORTH), Direction.WEST);
        equal(new Mount(Direction.UP, 0).toWorld(Direction.NORTH), Direction.NORTH);
        equal(new Mount(Direction.WEST, 0).toWorld(Direction.NORTH), Direction.UP);
        equal(new Contact(false, false, false).baseVariant(), BaseVariant.EXPOSED);
        equal(new Contact(true, false, false).baseVariant(), BaseVariant.FLUSH);
        equal(new Contact(true, true, false).baseVariant(), BaseVariant.JOINED);
        check(!new Contact(true, true, false).mayCullBase(), "partial support must not cull");
        check(new Contact(true, false, true).mayCullBase(), "fully opaque support may cull");
    }

    private static void motion() {
        near(Affine.rotation(Z, 90).point(X), Y);
        near(Affine.rotation(new Vec3(1, 1, 1), 120).point(X), Y);
        near(Affine.rotation(new Vec3(0, 0, Double.MAX_VALUE), 90).point(X), Y);
        near(Affine.rotation(new Vec3(0, 0, Double.MIN_VALUE), 90).point(X), Y);
        near(Affine.rotation(Y, 360 * 10 + 90).point(X), new Vec3(0, 0, -1));
        Vec3 pivot = new Vec3(40, 0, 0);
        Affine orbit = Affine.rotation(Z, 90).around(pivot);
        near(orbit.point(pivot), pivot);
        near(orbit.point(new Vec3(42, 0, 0)), new Vec3(40, 2, 0));
        Pose combined = new Pose(new Vec3(3, 4, 5), List.of(new Rotation(Z, 90)), new Vec3(2, 3, 4));
        near(combined.transform(pivot).point(new Vec3(41, 0, 0)), new Vec3(43, 6, 5));
        Pose ordered = new Pose(Vec3.ZERO, List.of(new Rotation(Z, 90), new Rotation(X, 90)), Vec3.ONE);
        near(ordered.transform(Vec3.ZERO).point(X), Z);
        List<Part> definitions = new ArrayList<>(List.of(
                new Part("grip", "arm", Affine.translation(new Vec3(5, 0, 0)), Vec3.ZERO),
                new Part("arm", "base", Affine.translation(new Vec3(10, 0, 0)), Vec3.ZERO),
                new Part("base", null, Affine.IDENTITY, Vec3.ZERO),
                new Part("stationary", null, Affine.IDENTITY, Vec3.ZERO)));
        Rig rig = new Rig(definitions);
        definitions.clear();
        equal(rig.parts().size(), 4);
        Map<String, Pose> poses = Map.of("base", rotate(Z, 90), "arm", rotate(Z, -90),
                "grip", new Pose(new Vec3(2, 0, 0), List.of(), Vec3.ONE));
        Map<String, Affine> result = rig.evaluate(Affine.IDENTITY, poses);
        near(result.get("base").point(X), Y);
        near(result.get("arm").point(Vec3.ZERO), new Vec3(0, 10, 0));
        near(result.get("grip").point(Vec3.ZERO), new Vec3(7, 10, 0));
        near(result.get("stationary").point(X), X);
        near(rig.evaluate(Affine.IDENTITY, Map.of()).get("grip").point(Vec3.ZERO), new Vec3(15, 0, 0));
        // Every mounting orientation applies to all descendants, not just the root mesh.
        for (Direction d : Direction.values()) for (int roll = 0; roll < 4; roll++) {
            Affine mount = new Mount(d, roll).modelTransform();
            Map<String, Affine> mounted = rig.evaluate(mount, poses);
            near(mounted.get("grip").point(Vec3.ZERO), mount.point(new Vec3(7, 10, 0)));
        }
        Rig restRig = new Rig(List.of(new Part("slide", null, Affine.rotation(Z, 90), Vec3.ZERO)));
        near(restRig.evaluate(Affine.IDENTITY, Map.of("slide", new Pose(X, List.of(), Vec3.ONE)))
                .get("slide").point(Vec3.ZERO), Y);
        expectUnsupported(() -> result.clear());
        // A large legal hierarchy does not need recursive graph traversal.
        List<Part> chain = new ArrayList<>();
        for (int i = 0; i < PatMotion.MAX_PARTS; i++) {
            chain.add(new Part("p" + i, i == 0 ? null : "p" + (i - 1), Affine.translation(X), Vec3.ZERO));
        }
        near(new Rig(chain).evaluate(Affine.IDENTITY, Map.of()).get("p4095").point(Vec3.ZERO), new Vec3(4096, 0, 0));
    }

    private static void tracks() {
        List<Key> keys = List.of(key(0, 0, Interpolation.LINEAR), key(10, 100, Interpolation.STEP),
                key(20, 200, Interpolation.LINEAR));
        Track clamp = new Track(keys, Playback.CLAMP), loop = new Track(keys, Playback.LOOP),
                ping = new Track(keys, Playback.PING_PONG);
        near(clamp.duration(), 20);
        near(clamp.sample(-1), 0);
        near(clamp.sample(2.5), 25);
        near(clamp.sample(10), 100);
        near(clamp.sample(19.99), 100);
        near(clamp.sample(20), 200);
        near(clamp.sample(40), 200);
        near(loop.sample(25), 50);
        near(loop.sample(20), 0);
        near(loop.sample(-5), 100);
        near(ping.sample(20), 200);
        near(ping.sample(35), 50);
        near(ping.sample(-5), 50);
        near(ping.sample(45), 50);
        Track smooth = new Track(List.of(key(0, 0, Interpolation.SMOOTH), key(4, 64, Interpolation.LINEAR)), Playback.CLAMP);
        near(smooth.sample(1), 10);
        near(smooth.sample(2), 32);
        near(smooth.sample(3), 54);
        Track angle = new Track(List.of(key(0, 0, Interpolation.LINEAR), key(20, 720, Interpolation.LINEAR)), Playback.LOOP);
        near(angle.sample(10), 360);
        near(angle.sample(5), 180);
        near(angle.sample(15), 540);
        near(new Track(List.of(key(0, 42, Interpolation.STEP)), Playback.LOOP).sample(-100), 42);
    }

    private static void invalid() {
        reject(() -> new Vec3(Double.NaN, 0, 0));
        reject(() -> Affine.rotation(Vec3.ZERO, 90));
        reject(() -> Affine.rotation(X, Double.POSITIVE_INFINITY));
        reject(() -> new Pose(Vec3.ZERO, List.of(), Vec3.ZERO));
        reject(() -> new Mount(Direction.DOWN, 4));
        reject(() -> new Mount(Direction.DOWN, 0).modelTransform(Double.NaN));
        reject(() -> new Contact(false, true, false));
        reject(() -> new Contact(false, false, true));
        reject(() -> Direction.fromCardinal(new Vec3(1, 1, 0)));
        reject(() -> new Rig(List.of()));
        reject(() -> new Rig(List.of(part("a", "a"))));
        reject(() -> new Rig(List.of(part("a", "b"), part("b", "a"))));
        reject(() -> new Rig(List.of(part("root", null), part("a", "b"), part("b", "a"))));
        reject(() -> new Rig(List.of(part("a", "missing"))));
        reject(() -> new Rig(List.of(part("a", null), part("a", null))));
        reject(() -> new Rig(List.of(part("a", null))).evaluate(Affine.IDENTITY, Map.of("b", Pose.IDENTITY)));
        reject(() -> new Track(List.of(), Playback.CLAMP));
        reject(() -> new Track(List.of(key(1, 0, Interpolation.LINEAR)), Playback.CLAMP));
        reject(() -> new Track(List.of(key(0, 0, Interpolation.LINEAR), key(0, 1, Interpolation.LINEAR)), Playback.CLAMP));
        reject(() -> new Track(List.of(key(0, 0, Interpolation.LINEAR), key(2, 1, Interpolation.LINEAR), key(1, 2, Interpolation.LINEAR)), Playback.CLAMP));
        reject(() -> new Track(List.of(key(0, 0, Interpolation.LINEAR), key(Double.MAX_VALUE, 1, Interpolation.LINEAR)), Playback.PING_PONG));
        reject(() -> new Track(List.of(key(0, 0, Interpolation.LINEAR)), Playback.CLAMP).sample(Double.NaN));
    }

    private static Part part(String name, String parent) { return new Part(name, parent, Affine.IDENTITY, Vec3.ZERO); }
    private static Key key(double t, double value, Interpolation i) { return new Key(t, value, i); }
    private static Pose rotate(Vec3 axis, double degrees) { return new Pose(Vec3.ZERO, List.of(new Rotation(axis, degrees)), Vec3.ONE); }
    private static boolean isBoundary(double v) { return v == 0 || v == 16; }
    private static void check(boolean condition, String message) { assertions++; if (!condition) throw new AssertionError(message); }
    private static void equal(Object actual, Object expected) { check(actual.equals(expected), "expected " + expected + ", got " + actual); }
    private static void near(double actual, double expected) { check(Math.abs(actual - expected) < 1e-8, "expected " + expected + ", got " + actual); }
    private static void near(Vec3 actual, Vec3 expected) { near(actual.x(), expected.x()); near(actual.y(), expected.y()); near(actual.z(), expected.z()); }
    private static void reject(Runnable work) {
        try { work.run(); } catch (IllegalArgumentException expected) { assertions++; return; }
        throw new AssertionError("expected validation failure");
    }
    private static void expectUnsupported(Runnable work) {
        try { work.run(); } catch (UnsupportedOperationException expected) { assertions++; return; }
        throw new AssertionError("expected immutable result");
    }
}
