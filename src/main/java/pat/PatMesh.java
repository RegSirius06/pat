package pat;

import static java.lang.Math.*;

import pat.PatTransform.*;

import java.util.*;

/** Local geometry. Faces are quads, with a repeated final corner for triangles. */
public final class PatMesh {
    private final List<Face> faces;
    private final Vec3[] normals;

    public PatMesh(List<Face> faces) {
        this.faces = List.copyOf(faces);
        normals = new Vec3[faces.size()];
        for (int i = 0; i < faces.size(); i++) {
            var f = faces.get(i);
            Vec3 n = f.c.subtract(f.a).cross(f.d.subtract(f.b));
            normals[i] = n.dot(n) < 1e-22 ? Vec3.ZERO : n.normalized();
        }
    }

    public List<Face> faces() {
        return faces;
    }

    public Vec3 normal(int index) {
        return normals[index];
    }

    public record Face(
            Vec3 a, Vec3 b, Vec3 c, Vec3 d, double u0, double v0, double u1, double v1, int turn) {
        public Face(Vec3 a, Vec3 b, Vec3 c, Vec3 d) {
            this(a, b, c, d, 0, 0, 1, 1, 0);
        }

        public Vec3 point(int i) {
            return switch (i) {
                case 0 -> a;
                case 1 -> b;
                case 2 -> c;
                default -> d;
            };
        }

        public double u(int i) {
            return ((i + turn) & 3) < 2 ? u0 : u1;
        }

        public double v(int i) {
            return switch ((i + turn) & 3) {
                case 0, 3 -> v0;
                default -> v1;
            };
        }

        public Face transform(Affine m) {
            return new Face(m.point(a), m.point(b), m.point(c), m.point(d), u0, v0, u1, v1, turn);
        }
    }

    public static PatMesh box(Vec3 p, Vec3 size) {
        if (size.x() < 0 || size.y() < 0 || size.z() < 0)
            throw new IllegalArgumentException("negative size");
        Vec3 x = new Vec3(size.x(), 0, 0),
                y = new Vec3(0, size.y(), 0),
                z = new Vec3(0, 0, size.z());
        Vec3 a = p.add(x),
                b = p.add(y),
                c = p.add(z),
                ab = a.add(y),
                ac = a.add(z),
                bc = b.add(z),
                abc = p.add(size);
        // DOWN UP NORTH SOUTH WEST EAST
        return new PatMesh(
                List.of(
                        new Face(c, p, a, ac),
                        new Face(b, bc, abc, ab),
                        new Face(ab, a, p, b),
                        new Face(bc, c, ac, abc),
                        new Face(b, p, c, bc),
                        new Face(abc, ac, a, ab)));
    }

    /** Profile points are (radius, axial distance, 0). An open profile leaves the ends exposed. */
    public static PatMesh lathe(
            Vec3 origin, Vec3 axis, List<Vec3> profile, int segments, double degrees) {
        if (segments < 3
                || segments > 256
                || profile.size() < 2
                || profile.size() > 257
                || degrees <= 0
                || degrees > 360) throw new IllegalArgumentException("invalid lathe dimensions");
        Vec3 y = axis.normalized(),
                x =
                        (abs(y.z()) < .99 ? new Vec3(0, 0, -1) : new Vec3(0, 1, 0))
                                .cross(y)
                                .normalized();
        Vec3 z = x.cross(y);
        var faces = new ArrayList<Face>();
        Vec3[] prev = new Vec3[profile.size()];
        for (int i = 0; i <= segments; i++) {
            double u = (double) i / segments, t = toRadians(degrees) * u;
            Vec3 dir = x.times(cos(t)).add(z.times(sin(t)));
            Vec3[] curr = new Vec3[prev.length];
            for (int j = 0; j < prev.length; j++) {
                Vec3 p = profile.get(j);
                if (p.x() < 0) throw new IllegalArgumentException("negative radius");
                curr[j] = origin.add(dir.times(p.x())).add(y.times(p.y()));
                if (i == 0 || j == 0) continue;
                double v = 1 - (double) j / (prev.length - 1);
                faces.add(
                        new Face(
                                prev[j],
                                curr[j],
                                curr[j - 1],
                                prev[j - 1],
                                u - 1.0 / segments,
                                v + 1.0 / (prev.length - 1),
                                u,
                                v,
                                1));
            }
            prev = curr;
        }
        return new PatMesh(faces);
    }

    static PatMesh primitive(
            String type,
            Vec3 p,
            Vec3 axis,
            double r,
            double h,
            double secondary,
            int n,
            double sweep,
            List<Vec3> points,
            List<int[]> polygons,
            boolean caps) {
        if (type.equals("mesh")) {
            var out = new ArrayList<Face>();
            for (int[] f : polygons) {
                for (int index : f)
                    if (index < 0 || index >= points.size())
                        throw new IllegalArgumentException("mesh index");
                out.add(
                        new Face(
                                points.get(f[0]),
                                points.get(f[1]),
                                points.get(f[2]),
                                points.get(f[f.length - 1])));
            }
            if (out.isEmpty()) throw new IllegalArgumentException("empty mesh");
            return new PatMesh(out);
        }
        if (type.equals("extrude")) {
            if (points.size() < 3)
                throw new IllegalArgumentException("extrude needs a convex contour");
            Vec3 delta = axis.normalized().times(h);
            var out = new ArrayList<Face>();
            for (int i = 0; i < points.size(); i++) {
                Vec3 a = points.get(i), b = points.get((i + 1) % points.size());
                out.add(new Face(a, b, b.add(delta), a.add(delta)));
                if (i > 0 && i < points.size() - 1) {
                    Vec3 c = points.getFirst();
                    out.add(new Face(c, b, a, a));
                    out.add(new Face(c.add(delta), a.add(delta), b.add(delta), b.add(delta)));
                }
            }
            return new PatMesh(out);
        }
        var profile = new ArrayList<Vec3>();
        switch (type) {
            case "lathe" -> profile.addAll(points);
            case "torus", "arc", "sphere" -> {
                int count = max(4, n / 2);
                for (int i = 0; i <= count; i++) {
                    if (type.equals("sphere")) {
                        double t = PI * i / count;
                        profile.add(new Vec3(r * sin(t), -r * cos(t), 0));
                    } else {
                        double t = 2 * PI * i / count;
                        profile.add(new Vec3(r + secondary * cos(t), secondary * sin(t), 0));
                    }
                }
            }
            case "prism", "cylinder", "cone", "tube", "ring", "frustum" -> {
                boolean hollow = type.equals("tube") || type.equals("ring");
                double inner = hollow ? r - secondary : 0;
                if (hollow && (inner <= 0 || secondary <= 0))
                    throw new IllegalArgumentException("invalid wall thickness");
                double top = type.equals("cone") ? 0 : type.equals("frustum") ? secondary : r;
                if (caps) profile.add(new Vec3(inner, 0, 0));
                profile.add(new Vec3(r, 0, 0));
                profile.add(new Vec3(top, h, 0));
                if (caps && (top != 0 || hollow)) profile.add(new Vec3(inner, h, 0));
                if (hollow && caps) profile.add(new Vec3(inner, 0, 0));
                if (hollow && !caps) {
                    var outer = lathe(p, axis, profile, n, sweep);
                    var both = new ArrayList<>(outer.faces);
                    both.addAll(
                            lathe(
                                            p,
                                            axis,
                                            List.of(new Vec3(inner, h, 0), new Vec3(inner, 0, 0)),
                                            n,
                                            sweep)
                                    .faces);
                    return new PatMesh(both);
                }
            }
            default -> throw new IllegalArgumentException("unknown primitive " + type);
        }
        return lathe(p, axis, profile, n, sweep);
    }
}
