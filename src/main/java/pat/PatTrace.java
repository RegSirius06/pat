package pat;

import static java.lang.Math.*;

import pat.PatTransform.*;

import java.util.*;

/** Per-player history, in the coordinate space of the owner. */
final class PatTrace {
    private record Point(double time, Vec3 pos) {}

    private final ArrayDeque<Point> points = new ArrayDeque<>();

    PatMesh sample(PatDetails.Trace trace, Affine world, double tick, double seed) {
        var path = new ArrayList<Vec3>();
        if (trace.kind().equals("trail")) {
            Vec3 center = world.point(Vec3.ZERO);
            if (!points.isEmpty()
                    && (tick < points.getLast().time || tick - points.getLast().time > 2))
                points.clear();
            while (!points.isEmpty() && tick - points.getFirst().time > trace.life())
                points.removeFirst();
            if (!points.isEmpty() && floor(points.getLast().time) == floor(tick))
                points.removeLast();
            points.add(new Point(tick, center));
            while (points.size() > trace.segments() + 1) points.removeFirst();
            if (points.size() < 2) return null;
            Affine inv;
            try {
                inv = world.inverse();
            } catch (IllegalArgumentException e) {
                return null;
            }
            for (var q : points) {
                Vec3 v = inv.point(q.pos);
                if (!path.isEmpty()) {
                    Vec3 delta = v.subtract(path.getLast());
                    if (delta.dot(delta) < 1e-14) continue;
                }
                path.add(v);
            }
            if (path.size() < 2) return null;
        } else {
            var end = trace.target();
            var normal = end.normalized();
            var x = PatSweep.perpendicular(normal);
            var y = normal.cross(x);
            var random =
                    new SplittableRandom(
                            Double.doubleToLongBits(seed)
                                    ^ ((long) floor(tick / 2) * 0x9e3779b97f4a7c15L));
            int count = trace.kind().equals("arc") ? trace.segments() : 1;
            for (int i = 0; i <= count; i++) {
                var p = end.times(i / (double) count);
                if (i != 0 && i != count)
                    p =
                            p.add(x.times((random.nextDouble() * 2 - 1) * trace.spread()))
                                    .add(y.times((random.nextDouble() * 2 - 1) * trace.spread()));
                path.add(p);
            }
        }
        return PatSweep.tube(path, trace.radius(), 6);
    }
}
