package pat;

import static java.lang.Math.*;

import java.util.*;

/** Floating point runtime expressions, independent of the integer PAT texture compiler. */
public final class PatFormula {
    @FunctionalInterface
    interface Expr {
        double read(Clock c);
    }

    private final String source;
    private final Set<String> names = new LinkedHashSet<>();
    private int pos, depth, nodes;
    private final Expr root;

    public PatFormula(String text) {
        source = text;
        if (text.length() > 1024) throw error("expression too long");
        root = parse(0);
        if (pos != text.length()) throw error("unexpected token");
    }

    public Set<String> inputs() {
        return Collections.unmodifiableSet(names);
    }

    public double evaluate(Clock c) {
        return safe(root.read(c));
    }

    /** One clock per instance, shared across channels. Time is in game ticks. */
    public static final class Clock {
        private record Sample(double tick, double rate, double result) {}

        private final Map<Object, Sample> samples = new IdentityHashMap<>();
        private final Map<String, Double> locals = new HashMap<>();
        private PatVisual inputs;
        private double tick = Double.NEGATIVE_INFINITY;

        public void begin(PatVisual visual, double time) {
            PatTransform.requireFinite(time);
            if (time < tick) samples.clear();
            inputs = Objects.requireNonNull(visual);
            locals.clear();
            tick = time;
        }

        void bind(String name, double v) {
            locals.put(name, v);
        }

        void release() {
            inputs = null;
        }

        double input(String key, double fallback) {
            return inputs.value(key, fallback);
        }

        double value(String name) {
            return switch (name) {
                case "time" -> tick / 20;
                case "tick" -> tick;
                case "pi" -> PI;
                case "true" -> 1;
                case "false" -> 0;
                default -> locals.containsKey(name) ? locals.get(name) : inputs.value(name, 0);
            };
        }

        double history(Object id, double target, double seconds) {
            target = safe(target);
            Sample s = samples.get(id);
            if (s != null && s.tick == tick) return s.result;
            double v;
            if (seconds < 0)
                v = s == null ? 0 : s.result + (tick - s.tick) * (target + s.rate) / 40;
            else
                v =
                        s == null || seconds == 0
                                ? target
                                : target
                                        + (s.result - target)
                                                * exp(-(tick - s.tick) / (20 * seconds));
            samples.put(id, new Sample(tick, target, safe(v)));
            return safe(v);
        }
    }

    private static double safe(double v) {
        return Double.isFinite(v) ? v : 0;
    }

    private IllegalArgumentException error(String msg) {
        return new IllegalArgumentException(msg + " at " + pos + " in " + source);
    }

    private void ws() {
        while (pos < source.length() && Character.isWhitespace(source.charAt(pos))) pos++;
    }

    private boolean take(String s) {
        ws();
        if (!source.startsWith(s, pos)) return false;
        pos += s.length();
        return true;
    }

    private static final String[][] OPS = {
        {"||"}, {"&&"}, {"==", "!="}, {"<=", ">=", "<", ">"}, {"+", "-"}, {"*", "/", "%"}
    };

    private Expr parse(int min) {
        if (++depth > 32 || ++nodes > 192) throw error("expression complexity limit");
        Expr result = atom();
        outer:
        while (true) {
            ws();
            for (int i = min; i < OPS.length; i++)
                for (String op : OPS[i])
                    if (take(op)) {
                        Expr a = result, b = parse(i + 1);
                        result = c -> binary(op, a.read(c), b.read(c));
                        continue outer;
                    }
            depth--;
            return result;
        }
    }

    private static double binary(String op, double a, double b) {
        return switch (op) {
            case "+" -> safe(a + b);
            case "-" -> safe(a - b);
            case "*" -> safe(a * b);
            case "/" -> safe(a / b);
            case "%" -> safe(a % b);
            case "==" -> a == b ? 1 : 0;
            case "!=" -> a != b ? 1 : 0;
            case "<" -> a < b ? 1 : 0;
            case "<=" -> a <= b ? 1 : 0;
            case ">" -> a > b ? 1 : 0;
            case ">=" -> a >= b ? 1 : 0;
            case "&&" -> a != 0 && b != 0 ? 1 : 0;
            case "||" -> a != 0 || b != 0 ? 1 : 0;
            default -> throw new AssertionError(op);
        };
    }

    private Expr atom() {
        if (take("-")) {
            Expr a = parse(6);
            return c -> -a.read(c);
        }
        if (take("!")) {
            Expr a = parse(6);
            return c -> a.read(c) == 0 ? 1 : 0;
        }
        if (take("+")) return parse(6);
        if (take("(")) {
            Expr e = parse(0);
            if (!take(")")) throw error("missing )");
            return e;
        }
        if (take("#")) {
            int start = pos;
            while (pos < source.length() && Character.digit(source.charAt(pos), 16) >= 0) pos++;
            String s = source.substring(start, pos);
            if (s.length() != 6 && s.length() != 8) throw error("expected RRGGBB or RRGGBBAA");
            long v =
                    Long.parseLong(
                            s.length() == 6 ? "ff" + s : s.substring(6) + s.substring(0, 6), 16);
            return c -> v;
        }
        int start = pos;
        while (pos < source.length()
                && (Character.isLetterOrDigit(source.charAt(pos))
                        || "_.".indexOf(source.charAt(pos)) >= 0)) pos++;
        if (start == pos) throw error("expected value");
        String id = source.substring(start, pos);
        if (Character.isDigit(id.charAt(0)) || id.startsWith(".")) {
            double v = Double.parseDouble(id);
            PatTransform.requireFinite(v);
            return c -> v;
        }
        if (!take("(")) {
            names.add(id);
            return c -> c.value(id);
        }
        Expr a = parse(0),
                b = take(",") ? parse(0) : null,
                d = b != null && take(",") ? parse(0) : null;
        if (!take(")")) throw error("missing )");
        Object key = new Object();
        return switch (id + (d != null ? 3 : b != null ? 2 : 1)) {
            case "sin1" -> c -> sin(a.read(c));
            case "cos1" -> c -> cos(a.read(c));
            case "abs1" -> c -> abs(a.read(c));
            case "sqrt1" -> c -> sqrt(max(0, a.read(c)));
            case "ceil1" -> c -> ceil(a.read(c));
            case "floor1" -> c -> floor(a.read(c));
            case "min2" -> c -> min(a.read(c), b.read(c));
            case "max2" -> c -> max(a.read(c), b.read(c));
            case "pow2" -> c -> safe(pow(a.read(c), b.read(c)));
            case "mod2" ->
                    c -> {
                        double x = a.read(c), y = b.read(c);
                        return safe(x - floor(x / y) * y);
                    };
            case "random2" -> {
                int salt = pos * 31 + source.hashCode();
                yield c -> {
                    double x = a.read(c);
                    return x + (b.read(c) - x) * (.5 + .5 * noise(c.value("seed"), salt));
                };
            }
            case "noise1", "noise2" -> c -> noise(a.read(c), b == null ? 0 : b.read(c));
            case "clamp3" -> c -> max(b.read(c), min(a.read(c), d.read(c)));
            case "lerp3" ->
                    c -> {
                        double x = a.read(c);
                        return x + (b.read(c) - x) * d.read(c);
                    };
            case "smoothstep3" ->
                    c -> {
                        double x = a.read(c), t = unit(safe((d.read(c) - x) / (b.read(c) - x)));
                        return t * t * (3 - 2 * t);
                    };
            case "if3" -> c -> a.read(c) != 0 ? b.read(c) : d.read(c);
            case "mix3" -> c -> mix((long) a.read(c), (long) b.read(c), unit(d.read(c)));
            case "integral1" -> c -> c.history(key, a.read(c), -1);
            case "smooth2" -> c -> c.history(key, a.read(c), max(0, b.read(c)));
            default -> throw error("unknown function or arity: " + id);
        };
    }

    static double unit(double v) {
        return max(0, min(1, v));
    }

    private static long mix(long a, long b, double t) {
        long color = 0;
        for (int i = 0; i < 32; i += 8)
            color |= round(((a >> i) & 255) * (1 - t) + ((b >> i) & 255) * t) << i;
        return color;
    }

    private static double noise(double x, double seed) {
        double i = floor(x), t = x - i;
        double a = sin(i * 127.1 + seed * 311.7) * 43758.5453,
                b = sin((i + 1) * 127.1 + seed * 311.7) * 43758.5453;
        return 2 * ((a - floor(a)) * (1 - t) + (b - floor(b)) * t) - 1;
    }
}
