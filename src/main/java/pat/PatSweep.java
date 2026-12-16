package pat;

import static java.lang.Math.*;

import pat.PatMesh.Face;
import pat.PatTransform.*;

import java.util.*;

/** A tube with shared rings. The initial cross section and all junctions use cardinal axes. */
final class PatSweep {
    private PatSweep() {}

    static Vec3 perpendicular(Vec3 n) {
        return n.cross(abs(n.y()) < .95 ? Direction.UP.vector() : Direction.EAST.vector())
                .normalized();
    }

    static Vec3 radial(Vec3 x, Vec3 y, int i, int sides, double r) {
        double t = 2 * PI * i / sides;
        return x.times(r * cos(t)).add(y.times(r * sin(t)));
    }

    static void strip(List<Face> faces, Vec3[] a, Vec3[] b, double v0, double v1) {
        int n = a.length;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            faces.add(new Face(a[i], a[j], b[j], b[i], v0, i / (double) n, v1, (i + 1.) / n, 0));
        }
    }

    static PatMesh tube(List<Vec3> points, double r, int sides) {
        var faces = new ArrayList<Face>();
        Vec3[] previous = null;
        Vec3 x = null;
        for (int k = 0; k < points.size(); k++) {
            var p = points.get(k);
            Vec3 tangent =
                    points.get(min(k + 1, points.size() - 1)).subtract(points.get(max(k - 1, 0)));
            if (tangent.dot(tangent) < 1e-16) tangent = p.subtract(points.get(max(k - 1, 0)));
            if (tangent.dot(tangent) < 1e-16) continue;
            tangent = tangent.normalized();
            if (x != null) x = x.subtract(tangent.times(x.dot(tangent)));
            x = x == null || x.dot(x) < 1e-12 ? perpendicular(tangent) : x.normalized();
            Vec3 y = tangent.cross(x);
            var ring = new Vec3[sides];
            for (int i = 0; i < sides; i++) ring[i] = p.add(radial(x, y, i, sides, r));
            if (previous != null)
                strip(
                        faces,
                        previous,
                        ring,
                        (k - 1.) / (points.size() - 1),
                        k / (points.size() - 1.));
            previous = ring;
        }
        return new PatMesh(faces);
    }

    static PatMesh connector(int mask, double r, int sides) {
        var center = new Vec3(8, 8, 8);
        List<Vec3> dirs =
                Arrays.stream(Direction.values())
                        .filter(d -> (mask & (1 << d.ordinal())) != 0)
                        .map(Direction::vector)
                        .toList();
        if (dirs.isEmpty())
            return PatMesh.primitive(
                    "sphere",
                    center,
                    Direction.UP.vector(),
                    r,
                    1,
                    0,
                    sides,
                    360,
                    List.of(),
                    List.of(),
                    true);
        var a = dirs.getFirst();
        if (dirs.size() == 2) {
            var b = dirs.getLast();
            if (a.dot(b) < 0)
                return tube(List.of(center.add(a.times(8)), center.add(b.times(8))), r, sides);
            // Quarter circle tangent to both face normals, with explicit endpoint rings.
            var faces = new ArrayList<Face>();
            Vec3[] previous = null;
            var origin = center.add(a.add(b).times(8));
            for (int k = 0; k <= sides; k++) {
                double t = PI * .5 * k / sides;
                var radial = a.times(-sin(t)).add(b.times(-cos(t)));
                var axis = a.times(-cos(t)).add(b.times(sin(t)));
                var ring = new Vec3[sides];
                for (int i = 0; i < sides; i++)
                    ring[i] =
                            origin.add(radial.times(8))
                                    .add(radial(radial, axis.cross(radial), i, sides, r));
                if (previous != null)
                    strip(faces, previous, ring, (k - 1.) / sides, k / (double) sides);
                previous = ring;
            }
            return new PatMesh(faces);
        }
        var faces = new ArrayList<Face>();
        // Intersect the cylinders on pairwise bisector planes. Opposite arms meet at zero.
        for (var d : dirs) {
            var x = perpendicular(d);
            var y = d.cross(x);
            Vec3[] inner = new Vec3[sides], outer = new Vec3[sides];
            for (int i = 0; i < sides; i++) {
                var offset = radial(x, y, i, sides, r);
                double start = -r;
                for (var other : dirs) if (other != d) start = max(start, offset.dot(other));
                inner[i] = center.add(offset).add(d.times(start));
                outer[i] = center.add(offset).add(d.times(8));
            }
            strip(faces, inner, outer, 0, 1);
            if (dirs.size() == 1)
                for (int i = 0; i < sides; i++) {
                    var p = center.subtract(d.times(r));
                    faces.add(new Face(inner[(i + 1) % sides], inner[i], p, p));
                }
        }
        return new PatMesh(faces);
    }
}
