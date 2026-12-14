package pat;

import java.util.*;
import java.util.function.BiConsumer;
import pat.PatTransform.Affine;
import pat.PatTransform.Vec3;

/**
 * Per-instance presentation of a consumer-owned multiblock. T is an immutable
 * model key, block state or other render snapshot. This class never queries a world.
 */
public final class PatAssembly<T> {
    public record Position(int x, int y, int z) {
        public Affine transform() { return Affine.translation(new Vec3(16.0*x,16.0*y,16.0*z)); }
    }

    /** Relative position in blocks. Local pose and pivot use model units. */
    public record Cell<T>(Position position, T visual, Affine local) {
        public Cell {
            Objects.requireNonNull(position);
            Objects.requireNonNull(visual);
            Objects.requireNonNull(local);
        }
        public Cell(int x, int y, int z, T visual) {
            this(new Position(x,y,z),visual,Affine.IDENTITY);
        }
    }

    /** Empty replacement list deliberately preserves the exact original parts. */
    public record Plan<T>(List<Cell<T>> originals, List<Cell<T>> replacement, Vec3 pivot) {
        public Plan {
            originals = checked(originals);
            replacement = checked(replacement);
            if (originals.isEmpty()) throw new IllegalArgumentException("Assembly needs at least one original cell");
            Objects.requireNonNull(pivot);
        }
        private static <T> List<Cell<T>> checked(List<Cell<T>> cells) {
            var positions = new HashSet<Position>();
            for (var c : cells) if (!positions.add(c.position))
                throw new IllegalArgumentException("Two cells occupy " + c.position);
            return List.copyOf(cells);
        }
        public static <T> Plan<T> preserve(List<Cell<T>> cells) {
            return new Plan<>(cells,List.of(),Vec3.ZERO);
        }
        public boolean preservesOriginals() { return replacement.isEmpty(); }
    }

    public enum Phase { DETACHED, ASSEMBLING, ASSEMBLED, DISASSEMBLING }

    /** progress is continuous and eased. Use it for clamps, overlays or custom motion.
     * With a replacement, both sets meet at the seam without drawing overlapping skins.
     */
    public record Frame<T>(Phase phase, double progress, List<Cell<T>> cells, Affine transform) {
        public Frame { cells = List.copyOf(cells); }
        public void draw(BiConsumer<T,Affine> sink) { drawAt(transform,sink); }

        /** Supply an alternate transition, for example IDENTITY behind a closing shutter. */
        public void drawAt(Affine root, BiConsumer<T,Affine> sink) {
            for (Cell<T> cell : cells) sink.accept(cell.visual,
                    root.multiply(cell.position.transform()).multiply(cell.local));
        }
    }

    private final Plan<T> plan;
    private final double duration;
    private double anchor, start;
    private boolean target;

    public PatAssembly(Plan<T> plan, double durationTicks, boolean assembled) {
        this.plan = Objects.requireNonNull(plan);
        PatTransform.requireFinite(durationTicks);
        if (durationTicks <= 0) throw new IllegalArgumentException("Assembly duration must be positive");
        duration = durationTicks;
        reset(assembled);
    }

    public Plan<T> plan() { return plan; }
    public boolean target() { return target; }

    /** Synchronize a loaded instance or cancel immediately if a cell disappears. */
    public void reset(boolean assembled) {
        target = assembled;
        anchor = assembled ? 1 : 0;
        start = 0;
    }

    /** Idempotent. A reversal retraces the current animation at the same speed. */
    public void setAssembled(boolean assembled, double now) {
        PatTransform.requireFinite(now);
        if (assembled == target) return;
        if (!Double.isFinite(now+duration) || now+duration <= now)
            throw new IllegalArgumentException("Assembly duration is not representable on this clock");
        anchor = fraction(now);
        start = now;
        target = assembled;
    }

    private double fraction(double now) {
        double advance = Math.max(0,now-start)/duration;
        return Math.clamp(anchor + (target ? advance : -advance),0,1);
    }

    public Frame<T> frame(double now) {
        PatTransform.requireFinite(now);
        double t = fraction(now);
        Phase phase = target ? (t == 1 ? Phase.ASSEMBLED : Phase.ASSEMBLING)
                             : (t == 0 ? Phase.DETACHED : Phase.DISASSEMBLING);
        double progress = t*t*(3-2*t);
        if (plan.preservesOriginals()) return new Frame<>(phase,progress,plan.originals,Affine.IDENTITY);
        // Keep the pivot stationary. A thin nonzero seam keeps the normal matrix invertible.
        double s = Math.abs(2*t-1);
        double height = 0.02 + 0.98*s*s*(3-2*s);
        Affine fold = Affine.scale(new Vec3(1,height,1)).around(plan.pivot);
        return new Frame<>(phase,progress,t < 0.5 ? plan.originals : plan.replacement,fold);
    }
}
