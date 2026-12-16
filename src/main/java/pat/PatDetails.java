package pat;

import pat.PatTransform.*;

import java.util.*;

/** Optional non-mesh payloads. Compiled with the scene, shared between instances. */
public sealed interface PatDetails {
    record Tank(
            PatMesh volume,
            Direction fill,
            boolean surface,
            boolean animated,
            PatFormula amount,
            PatFormula capacity,
            double smoothing)
            implements PatDetails {}

    record Element(
            String type,
            int page,
            int x,
            int y,
            int width,
            int height,
            String label,
            PatFormula value,
            PatFormula max) {}

    record Panel(
            double width,
            double height,
            int pixelsX,
            int pixelsY,
            int background,
            List<Element> elements)
            implements PatDetails {}

    record Lod(double near, double far, PatMesh medium, PatMesh low) implements PatDetails {}

    record Link(List<PatMesh> variants) implements PatDetails {}

    record Trace(String kind, Vec3 target, double radius, int segments, double spread, int life)
            implements PatDetails {}

    record Emitter(
            String particle,
            double rate,
            int lifetime,
            Vec3 velocity,
            double spread,
            double start,
            double end)
            implements PatDetails {}

    static PatDetails compile(PatScene.Kind kind, List<String> lines, String input) {
        Vec3 min = Vec3.ZERO, max = new Vec3(16, 16, 16), velocity = Vec3.ZERO;
        double width = 16, height = 8, spread = 0, start = 1, end = 1, rate = 4, smoothing = .12;
        int rx = 128, ry = 64, background = 0xff101820, page = 0, lifetime = 20;
        var elements = new ArrayList<Element>();
        Vec3 target = null;
        int segments = 16;
        double radius = .15;
        String particle = "smoke";
        boolean surface = true, animated = true;
        Direction fill = Direction.UP;
        PatFormula amount = null, capacity = null;
        for (String line : lines) {
            String[] a = line.split(" ");
            String op = a[0];
            try {
                switch (kind) {
                    case FLUID -> {
                        switch (op) {
                            case "amount" -> amount = new PatFormula(line.substring(7));
                            case "capacity" -> capacity = new PatFormula(line.substring(9));
                            case "bounds" -> {
                                min = vec(a, 1);
                                max = vec(a, 4);
                            }
                            case "surface" -> surface = Boolean.parseBoolean(a[1]);
                            case "animated" -> animated = Boolean.parseBoolean(a[1]);
                            case "fill_direction" ->
                                    fill = Direction.valueOf(a[1].toUpperCase(Locale.ROOT));
                            case "smoothing" -> smoothing = num(a[1]);
                            default -> throw new IllegalArgumentException();
                        }
                    }
                    case DISPLAY -> {
                        int argc =
                                switch (op) {
                                    case "size", "resolution" -> 3;
                                    case "indicator", "value" -> 4;
                                    case "page", "background" -> 2;
                                    case "image", "item" -> 6;
                                    case "bar", "gauge", "graph" -> 7;
                                    case "text" -> a.length >= 4 ? a.length : -1;
                                    default -> -1;
                                };
                        if (a.length != argc) throw new IllegalArgumentException("display arity");
                        switch (op) {
                            case "size" -> {
                                width = num(a[1]);
                                height = num(a[2]);
                            }
                            case "resolution" -> {
                                rx = i(a, 1);
                                ry = i(a, 2);
                            }
                            case "background" -> {
                                if (!a[1].matches("#[0-9a-fA-F]{6}"))
                                    throw new IllegalArgumentException();
                                background = 0xff000000 | Integer.parseInt(a[1].substring(1), 16);
                            }
                            case "page" -> page = i(a, 1);
                            case "text",
                                    "value",
                                    "indicator",
                                    "image",
                                    "item",
                                    "bar",
                                    "gauge",
                                    "graph" -> {
                                boolean area =
                                        Set.of("bar", "gauge", "graph", "image", "item")
                                                .contains(op);
                                boolean label = Set.of("text", "image", "item").contains(op);
                                int j = area ? 5 : 3;
                                String text =
                                        label
                                                ? String.join(
                                                                " ",
                                                                Arrays.copyOfRange(a, j, a.length))
                                                        .replace("\"", "")
                                                : "";
                                if (page < 0 || area && (i(a, 3) <= 0 || i(a, 4) <= 0))
                                    throw new IllegalArgumentException("invalid display geometry");
                                if (op.equals("image")) PatSceneParser.id(text);
                                elements.add(
                                        new Element(
                                                op,
                                                page,
                                                i(a, 1),
                                                i(a, 2),
                                                area ? i(a, 3) : 0,
                                                area ? i(a, 4) : 0,
                                                text,
                                                label ? null : new PatFormula(a[j]),
                                                area && !label ? new PatFormula(a[j + 1]) : null));
                            }
                            default -> throw new IllegalArgumentException();
                        }
                    }
                    case EFFECT -> {
                        if (a.length != ((op.equals("velocity") || op.equals("target")) ? 4 : 2))
                            throw new IllegalArgumentException("particle arity");
                        switch (op) {
                            case "target" -> target = vec(a, 1);
                            case "radius" -> radius = num(a[1]);
                            case "segments" -> segments = i(a, 1);
                            case "particle" -> particle = a[1];
                            case "rate" -> rate = num(a[1]);
                            case "lifetime" -> lifetime = i(a, 1);
                            case "spread" -> spread = num(a[1]);
                            case "velocity" -> velocity = vec(a, 1);
                            case "size_start" -> start = num(a[1]);
                            case "size_end" -> end = num(a[1]);
                            default -> throw new IllegalArgumentException();
                        }
                    }
                    default -> throw new IllegalArgumentException();
                }
            } catch (RuntimeException e) {
                throw new IllegalArgumentException("invalid " + kind + " command " + line, e);
            }
        }
        if (kind == PatScene.Kind.FLUID) {
            if (capacity == null || smoothing < 0)
                throw new IllegalArgumentException(
                        "fluid requires capacity and nonnegative smoothing");
            if (amount == null) amount = new PatFormula(input + ".amount");
            if (!animated) smoothing = 0;
            return new Tank(
                    PatMesh.box(min, max.subtract(min)),
                    fill,
                    surface,
                    animated,
                    amount,
                    capacity,
                    smoothing);
        }
        if (kind == PatScene.Kind.EFFECT) {
            if (rate < 0
                    || rate > 256
                    || lifetime < 1
                    || lifetime > 1200
                    || spread < 0
                    || start < 0
                    || end < 0) throw new IllegalArgumentException("invalid particle settings");
            if (Set.of("beam", "arc", "trail").contains(particle)) {
                if (target == null) target = new Vec3(0, 16, 0);
                if (target.dot(target) < 1e-12
                        || radius <= 0
                        || radius > 128
                        || segments < 2
                        || segments > 128
                        || spread > 1024)
                    throw new IllegalArgumentException("invalid trace settings");
                return new Trace(particle, target, radius, segments, spread, lifetime);
            }
            if (target != null) throw new IllegalArgumentException("target needs beam or arc");
            return new Emitter(particle, rate, lifetime, velocity, spread, start, end);
        }
        if (kind == PatScene.Kind.DISPLAY) {
            if (rx < 1
                    || ry < 1
                    || rx > 4096
                    || ry > 4096
                    || width <= 0
                    || height <= 0
                    || elements.size() > 256)
                throw new IllegalArgumentException("invalid display settings");
            return new Panel(width, height, rx, ry, background, List.copyOf(elements));
        }
        return null;
    }

    private static Vec3 vec(String[] a, int i) {
        return new Vec3(num(a[i]), num(a[i + 1]), num(a[i + 2]));
    }

    private static int i(String[] a, int i) {
        return Integer.parseInt(a[i]);
    }

    private static double num(String s) {
        double n = Double.parseDouble(s);
        if (!Double.isFinite(n)) throw new IllegalArgumentException();
        return n;
    }
}
