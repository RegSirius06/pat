package pat;

import java.util.Objects;

/** Minecraft-independent model-space transforms. Model units: 16 per block. */
public final class PatTransform {
    private PatTransform() {}

    public record Vec3(double x, double y, double z) {
        public static final Vec3 ZERO = new Vec3(0, 0, 0);
        public static final Vec3 ONE = new Vec3(1, 1, 1);

        public Vec3 {
            requireFinite(x, y, z);
        }

        public Vec3 add(Vec3 v) { return new Vec3(x + v.x, y + v.y, z + v.z); }
        public Vec3 subtract(Vec3 v) { return new Vec3(x - v.x, y - v.y, z - v.z); }
        public Vec3 times(double k) { return new Vec3(x * k, y * k, z * k); }
        public double dot(Vec3 v) { return x * v.x + y * v.y + z * v.z; }
        public Vec3 cross(Vec3 v) {
            return new Vec3(y * v.z - z * v.y, z * v.x - x * v.z, x * v.y - y * v.x);
        }
        public Vec3 normalized() {
            // Scale first to avoid overflow/underflow for otherwise finite axes.
            double m = Math.max(Math.abs(x), Math.max(Math.abs(y), Math.abs(z)));
            if (m == 0) throw new IllegalArgumentException("Zero-length rotation axis");
            double a = x / m, b = y / m, c = z / m;
            double length = Math.sqrt(a * a + b * b + c * c);
            return new Vec3(a / length, b / length, c / length);
        }
    }

    public enum Direction {
        DOWN(0, -1, 0), UP(0, 1, 0), NORTH(0, 0, -1), SOUTH(0, 0, 1),
        WEST(-1, 0, 0), EAST(1, 0, 0);

        private final Vec3 vector;
        Direction(int x, int y, int z) { vector = new Vec3(x, y, z); }
        public Vec3 vector() { return vector; }
        public Direction opposite() { return fromCardinal(vector.times(-1)); }

        public static Direction fromCardinal(Vec3 v) {
            for (Direction d : values()) {
                if (Math.abs(v.x - d.vector.x) < 1e-9
                        && Math.abs(v.y - d.vector.y) < 1e-9
                        && Math.abs(v.z - d.vector.z) < 1e-9) return d;
            }
            throw new IllegalArgumentException("Not a cardinal unit vector: " + v);
        }
    }

    /** Immutable affine matrix. Column vectors; a.multiply(b) applies b, then a. */
    public record Affine(double m00, double m01, double m02, double m03,
                         double m10, double m11, double m12, double m13,
                         double m20, double m21, double m22, double m23) {
        public static final Affine IDENTITY = new Affine(1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0);

        public Affine {
            if (!Double.isFinite(m00) || !Double.isFinite(m01) || !Double.isFinite(m02)
                    || !Double.isFinite(m03) || !Double.isFinite(m10) || !Double.isFinite(m11)
                    || !Double.isFinite(m12) || !Double.isFinite(m13) || !Double.isFinite(m20)
                    || !Double.isFinite(m21) || !Double.isFinite(m22) || !Double.isFinite(m23))
                throw new IllegalArgumentException("Non-finite transform value");
        }

        public static Affine translation(Vec3 v) {
            if (v.equals(Vec3.ZERO)) return IDENTITY;
            return new Affine(1, 0, 0, v.x, 0, 1, 0, v.y, 0, 0, 1, v.z);
        }

        public static Affine scale(Vec3 s) {
            if (s.equals(Vec3.ONE)) return IDENTITY;
            if (s.x <= 0 || s.y <= 0 || s.z <= 0) {
                throw new IllegalArgumentException("Motion scales must be strictly positive");
            }
            return new Affine(s.x, 0, 0, 0, 0, s.y, 0, 0, 0, 0, s.z, 0);
        }

        public static Affine rotation(Vec3 axis, double degrees) {
            requireFinite(degrees);
            Vec3 n = axis == Direction.UP.vector() || axis == Direction.EAST.vector() || axis == Direction.SOUTH.vector()
                    ? axis : axis.normalized();
            if (degrees == 0) return IDENTITY;
            double a = Math.toRadians(degrees % 360), c = Math.cos(a), s = Math.sin(a), t = 1 - c;
            double x = n.x, y = n.y, z = n.z;
            return new Affine(t*x*x+c, t*x*y-s*z, t*x*z+s*y, 0,
                    t*x*y+s*z, t*y*y+c, t*y*z-s*x, 0,
                    t*x*z-s*y, t*y*z+s*x, t*z*z+c, 0);
        }

        public static Affine basis(Vec3 x, Vec3 y, Vec3 z) {
            return new Affine(x.x, y.x, z.x, 0, x.y, y.y, z.y, 0, x.z, y.z, z.z, 0);
        }

        public Affine inverse() {
            Vec3 x = this.vector(Direction.EAST.vector()),
                    y = this.vector(Direction.UP.vector()),
                    z = this.vector(Direction.SOUTH.vector());
            double det = x.dot(y.cross(z));
            if (Math.abs(det) < 1e-15) throw new IllegalArgumentException("singular parent");
            Vec3 a = y.cross(z).times(1 / det),
                    b = z.cross(x).times(1 / det),
                    c = x.cross(y).times(1 / det);
            Vec3 p = this.point(Vec3.ZERO);
            return new Affine(
                    a.x(), a.y(), a.z(), -a.dot(p), b.x(), b.y(), b.z(), -b.dot(p), c.x(), c.y(),
                    c.z(), -c.dot(p));
        }
        public Affine multiply(Affine b) {
            if (b == IDENTITY) return this;
            if (this == IDENTITY) return java.util.Objects.requireNonNull(b);
            return new Affine(
                    m00*b.m00+m01*b.m10+m02*b.m20, m00*b.m01+m01*b.m11+m02*b.m21,
                    m00*b.m02+m01*b.m12+m02*b.m22, m00*b.m03+m01*b.m13+m02*b.m23+m03,
                    m10*b.m00+m11*b.m10+m12*b.m20, m10*b.m01+m11*b.m11+m12*b.m21,
                    m10*b.m02+m11*b.m12+m12*b.m22, m10*b.m03+m11*b.m13+m12*b.m23+m13,
                    m20*b.m00+m21*b.m10+m22*b.m20, m20*b.m01+m21*b.m11+m22*b.m21,
                    m20*b.m02+m21*b.m12+m22*b.m22, m20*b.m03+m21*b.m13+m22*b.m23+m23);
        }

        public Vec3 vector(Vec3 v) {
            return new Vec3(m00*v.x+m01*v.y+m02*v.z,
                    m10*v.x+m11*v.y+m12*v.z, m20*v.x+m21*v.y+m22*v.z);
        }

        public Vec3 point(Vec3 p) { return vector(p).add(new Vec3(m03, m13, m23)); }

        /** Apply this transform about a pivot (which can be outside the block). */
        public Affine around(Vec3 pivot) {
            if (this == IDENTITY || pivot.equals(Vec3.ZERO)) return this;
            double x=pivot.x, y=pivot.y, z=pivot.z;
            return new Affine(m00,m01,m02,(-m00*x-m01*y-m02*z)+(m03+x),
                              m10,m11,m12,(-m10*x-m11*y-m12*z)+(m13+y),
                              m20,m21,m22,(-m20*x-m21*y-m22*z)+(m23+z));
        }
    }

    /** The support direction points from the mounted block toward its support.
     * Local DOWN is always the base. Roll is a right-handed quarter turn about local UP.
     */
    public record Mount(Direction support, int roll) {
        private static final Vec3 CENTER = new Vec3(8, 8, 8);

        public Mount {
            Objects.requireNonNull(support, "support");
            if (roll < 0 || roll > 3) throw new IllegalArgumentException("Mount roll must be 0..3");
        }

        public Affine rotation() {
            Vec3 up = support.opposite().vector();
            Vec3 forward = (support == Direction.UP || support == Direction.DOWN)
                    ? Direction.NORTH.vector() : Direction.UP.vector();
            Vec3 back = forward.times(-1);
            Vec3 right = up.cross(back);
            // Use exact cardinal axes rather than trigonometry for block orientation.
            return switch (roll) {
                case 0 -> Affine.basis(right, up, back);
                case 1 -> Affine.basis(back.times(-1), up, right);
                case 2 -> Affine.basis(right.times(-1), up, back.times(-1));
                case 3 -> Affine.basis(back, up, right.times(-1));
                default -> throw new AssertionError();
            };
        }

        public Affine modelTransform() { return modelTransform(0); }

        /** Signed distance toward the support from the nominal cube face, in model units.
         * The consumer must supply a matching placement, support and collision shape.
         */
        public Affine modelTransform(double towardSupport) {
            requireFinite(towardSupport);
            return Affine.translation(support.vector().times(towardSupport)).multiply(rotation().around(CENTER));
        }

        public Direction toWorld(Direction local) {
            return Direction.fromCardinal(rotation().vector(local.vector()));
        }

        public Direction toLocal(Direction world) {
            for (Direction d : Direction.values()) if (toWorld(d) == world) return d;
            throw new AssertionError("Invalid orientation");
        }
    }

    public enum BaseVariant { EXPOSED, FLUSH, JOINED }

    /** Consumer-supplied contact information, not a world or collision query. */
    public record Contact(boolean touchesSupport, boolean joinsVisualGroup, boolean fullyOpaqueCovered) {
        public Contact {
            if (!touchesSupport && (joinsVisualGroup || fullyOpaqueCovered)) {
                throw new IllegalArgumentException("Joining or coverage requires actual contact");
            }
        }
        public BaseVariant baseVariant() {
            return !touchesSupport ? BaseVariant.EXPOSED : joinsVisualGroup ? BaseVariant.JOINED : BaseVariant.FLUSH;
        }
        /** Only the mounting face can use this culling decision. Partial coverage stays visible. */
        public boolean mayCullBase() { return touchesSupport && fullyOpaqueCovered; }
    }

    static void requireFinite(double... values) {
        for (double value : values) {
            if (!Double.isFinite(value))
                throw new IllegalArgumentException("Non-finite transform value");
        }
    }
}
