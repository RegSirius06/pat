package pat;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import pat.PatTransform.Affine;
import pat.PatTransform.Vec3;

/** Deterministic, Minecraft-independent animation math. Times are in game ticks. */
public final class PatMotion {
    public static final int MAX_PARTS = 4096;
    public static final int MAX_ROTATIONS = 16;
    public static final int MAX_KEYS = 4096;

    private PatMotion() {}

    public record Rotation(Vec3 axis, double degrees) {
        public Rotation {
            axis = axis.normalized();
            PatTransform.requireFinite(degrees);
        }
    }

    /** Rotations are applied in listed order; translation is in the part's rest-local axes
     * before the part's rest transform. Scale/rotation are about the part pivot.
     */
    public record Pose(Vec3 translation, List<Rotation> rotations, Vec3 scale) {
        public static final Pose IDENTITY = new Pose(Vec3.ZERO, List.of(), Vec3.ONE);
        public Pose {
            Objects.requireNonNull(translation, "translation");
            Objects.requireNonNull(scale, "scale");
            rotations = List.copyOf(rotations);
            if (rotations.size() > MAX_ROTATIONS) throw new IllegalArgumentException("Too many rotations");
            if (scale.x() <= 0 || scale.y() <= 0 || scale.z() <= 0) {
                throw new IllegalArgumentException("Motion scales must be strictly positive");
            }
        }

        public Affine transform(Vec3 pivot) {
            Affine r = Affine.IDENTITY;
            for (Rotation rotation : rotations) r = Affine.rotation(rotation.axis, rotation.degrees).multiply(r);
            return Affine.translation(translation).multiply(r.multiply(Affine.scale(scale)).around(pivot));
        }
    }

    /** Rest maps part-local coordinates to parent coordinates; parent=null is a root.
     * The pivot is expressed in part-local model units, with no block-size restriction.
     */
    public record Part(String name, String parent, Affine rest, Vec3 pivot) {
        public Part {
            if (name == null || name.isBlank()) throw new IllegalArgumentException("Empty part name");
            if (parent != null && parent.isBlank()) throw new IllegalArgumentException("Empty parent name");
            Objects.requireNonNull(rest, "rest");
            Objects.requireNonNull(pivot, "pivot");
        }
    }

    /** Immutable validated hierarchy. Parts are sorted once, not during animation. */
    public static final class Rig {
        private final List<Part> ordered;
        private final Map<String, Part> parts;

        public Rig(List<Part> definitions) {
            if (definitions.isEmpty() || definitions.size() > MAX_PARTS) {
                throw new IllegalArgumentException("Part count must be 1.." + MAX_PARTS);
            }
            Map<String, Part> byName = new LinkedHashMap<>();
            Map<String, List<Part>> children = new LinkedHashMap<>();
            ArrayDeque<Part> ready = new ArrayDeque<>();
            for (Part p : definitions) {
                if (byName.putIfAbsent(p.name, p) != null) {
                    throw new IllegalArgumentException("Duplicate part: " + p.name);
                }
            }
            for (Part p : definitions) {
                if (p.parent == null) ready.addLast(p);
                else {
                    if (!byName.containsKey(p.parent)) throw new IllegalArgumentException("Unknown parent: " + p.parent);
                    children.computeIfAbsent(p.parent, ignored -> new ArrayList<>()).add(p);
                }
            }
            List<Part> sorted = new ArrayList<>();
            while (!ready.isEmpty()) {
                Part p = ready.removeFirst();
                sorted.add(p);
                ready.addAll(children.getOrDefault(p.name, List.of()));
            }
            if (sorted.size() != definitions.size()) throw new IllegalArgumentException("Cyclic part hierarchy");
            ordered = List.copyOf(sorted);
            parts = Collections.unmodifiableMap(byName);
        }

        public List<Part> parts() { return ordered; }

        /** One parent-first pass. Returns transforms in the caller's root coordinate system. */
        public Map<String, Affine> evaluate(Affine root, Map<String, Pose> poses) {
            Objects.requireNonNull(root, "root");
            for (var entry : poses.entrySet()) {
                if (!parts.containsKey(entry.getKey())) throw new IllegalArgumentException("Unknown part: " + entry.getKey());
                Objects.requireNonNull(entry.getValue(), "pose");
            }
            Map<String, Affine> result = new LinkedHashMap<>();
            for (Part p : ordered) {
                Affine parent = p.parent == null ? root : result.get(p.parent);
                Pose pose = poses.getOrDefault(p.name, Pose.IDENTITY);
                result.put(p.name, parent.multiply(p.rest).multiply(pose.transform(p.pivot)));
            }
            return Collections.unmodifiableMap(result);
        }
    }

    public enum Interpolation { STEP, LINEAR, SMOOTH }
    public enum Playback { CLAMP, LOOP, PING_PONG }

    /** Interpolation describes the outgoing segment, not the incoming one. */
    public record Key(double tick, double value, Interpolation interpolation) {
        public Key {
            PatTransform.requireFinite(tick, value);
            if (tick < 0) throw new IllegalArgumentException("Negative key time");
            Objects.requireNonNull(interpolation, "interpolation");
        }
    }

    /** Scalar keyframe curve for translations, angle channels and scale channels.
     * Angles are unwrapped numbers: 0 -> 720 means two complete turns.
     */
    public static final class Track {
        private final List<Key> keys;
        private final Playback playback;
        private final double duration;

        public Track(List<Key> keys, Playback playback) {
            this.keys = List.copyOf(keys);
            this.playback = Objects.requireNonNull(playback, "playback");
            if (keys.isEmpty() || keys.size() > MAX_KEYS || this.keys.getFirst().tick != 0) {
                throw new IllegalArgumentException("Tracks require 1.." + MAX_KEYS + " keys, starting at tick 0");
            }
            double previous = -1;
            for (Key key : this.keys) {
                if (key.tick <= previous) throw new IllegalArgumentException("Key times must increase strictly");
                previous = key.tick;
            }
            duration = previous;
            if (playback == Playback.PING_PONG && duration > Double.MAX_VALUE / 2) {
                throw new IllegalArgumentException("Ping-pong duration too large");
            }
        }

        public double duration() { return duration; }

        public double sample(double tick) {
            PatTransform.requireFinite(tick);
            if (duration == 0) return keys.getFirst().value;
            double t = switch (playback) {
                case CLAMP -> Math.max(0, Math.min(tick, duration));
                case LOOP -> positiveModulo(tick, duration);
                case PING_PONG -> {
                    double p = positiveModulo(tick, 2 * duration);
                    yield p <= duration ? p : 2 * duration - p;
                }
            };
            if (t >= duration) return keys.getLast().value;
            int low = 0, high = keys.size() - 1;
            while (high - low > 1) {
                int mid = (low + high) >>> 1;
                if (keys.get(mid).tick <= t) low = mid; else high = mid;
            }
            Key a = keys.get(low), b = keys.get(high);
            if (t == a.tick || a.interpolation == Interpolation.STEP) return a.value;
            double f = (t - a.tick) / (b.tick - a.tick);
            if (a.interpolation == Interpolation.SMOOTH) f = f * f * (3 - 2 * f);
            return a.value * (1 - f) + b.value * f;
        }

        private static double positiveModulo(double value, double period) {
            double r = value % period;
            if (r < 0) r += period;
            return r >= period ? 0 : r;
        }
    }
}
