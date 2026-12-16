package pat;

import java.util.Map;
import java.util.Set;
import java.util.function.DoubleBinaryOperator;
import java.util.function.DoubleUnaryOperator;

/** Compiled numeric expressions for visual state. No scripting engine or world access. */
@FunctionalInterface
interface PatRigFormula {
    double value(Map<String, Double> values);

    static PatRigFormula compile(String source, Set<String> names) {
        if (source.length() > 512)
            throw new IllegalArgumentException("Formula exceeds 512 characters");
        var parser = new Parser(source, names);
        var result = parser.compare();
        if (parser.more()) throw parser.error("Unexpected token");
        return result;
    }

    final class Parser {
        private final String s;
        private final Set<String> names;
        private int i, depth, nodes;

        Parser(String s, Set<String> names) {
            this.s = s;
            this.names = names;
        }

        private IllegalArgumentException error(String detail) {
            return new IllegalArgumentException(detail + " at formula column " + (i + 1));
        }

        private boolean more() {
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
            return i < s.length();
        }

        private boolean take(String token) {
            if (!more() || !s.startsWith(token, i)) return false;
            i += token.length();
            return true;
        }

        private void require(String token) {
            if (!take(token)) throw error("Expected '" + token + "'");
        }

        private PatRigFormula compare() {
            var a = sum();
            for (String op : new String[] {"<=", ">=", "==", "!=", "<", ">"}) {
                if (!take(op)) continue;
                var b = sum();
                return v -> {
                    double x = a.value(v), y = b.value(v);
                    boolean ok =
                            switch (op) {
                                case "<=" -> x <= y;
                                case ">=" -> x >= y;
                                case "<" -> x < y;
                                case ">" -> x > y;
                                case "==" -> x == y;
                                default -> x != y;
                            };
                    return ok ? 1 : 0;
                };
            }
            return a;
        }

        private static double finite(double d) {
            if (!Double.isFinite(d))
                throw new IllegalArgumentException("Non-finite visual formula result");
            return d;
        }

        private static PatRigFormula binary(
                PatRigFormula a, PatRigFormula b, DoubleBinaryOperator op) {
            return v -> finite(op.applyAsDouble(a.value(v), b.value(v)));
        }

        private PatRigFormula sum() {
            var a = product();
            while (true) {
                if (take("+")) a = binary(a, product(), (x, y) -> x + y);
                else if (take("-")) a = binary(a, product(), (x, y) -> x - y);
                else return a;
            }
        }

        private PatRigFormula product() {
            var a = atom();
            while (true) {
                if (take("*")) a = binary(a, atom(), (x, y) -> x * y);
                else if (take("/")) a = binary(a, atom(), (x, y) -> x / y);
                else if (take("%")) a = binary(a, atom(), (x, y) -> x % y);
                else return a;
            }
        }

        private PatRigFormula atom() {
            if (++depth > 32 || ++nodes > 128) throw error("Formula complexity limit");
            try {
                if (take("-")) {
                    var a = atom();
                    return v -> -a.value(v);
                }
                if (take("+")) return atom();
                if (take("(")) {
                    var a = compare();
                    require(")");
                    return a;
                }
                if (!more()) throw error("Missing operand");
                int start = i;
                if (take("#")) {
                    if (i + 6 > s.length() || !s.substring(i, i + 6).matches("[a-fA-F0-9]{6}"))
                        throw error("Use #RRGGBB");
                    int color = Integer.parseInt(s.substring(i, i + 6), 16);
                    i += 6;
                    return v -> color;
                }
                if (Character.isDigit(s.charAt(i)) || s.charAt(i) == '.') {
                    while (i < s.length() && (Character.isDigit(s.charAt(i)) || s.charAt(i) == '.'))
                        i++;
                    double x = finite(Double.parseDouble(s.substring(start, i)));
                    return v -> x;
                }
                while (i < s.length()
                        && (Character.isLetterOrDigit(s.charAt(i)) || s.charAt(i) == '_')) i++;
                if (i == start) throw error("Expected number or variable");
                var name = s.substring(start, i);
                if (take("(")) return function(name);
                if (!names.contains(name))
                    throw error("Unknown or forward reference '" + name + "'");
                return v -> v.get(name);
            } finally {
                depth--;
            }
        }

        private PatRigFormula function(String name) {
            var a = compare();
            if (take(")")) {
                DoubleUnaryOperator op =
                        switch (name) {
                            case "sin" -> Math::sin;
                            case "cos" -> Math::cos;
                            case "sqrt" -> Math::sqrt;
                            case "floor" -> Math::floor;
                            case "ceil" -> Math::ceil;
                            case "abs" -> Math::abs;
                            default -> throw error("Unknown unary function " + name);
                        };
                return v -> finite(op.applyAsDouble(a.value(v)));
            }
            require(",");
            var b = compare();
            if (take(")"))
                return binary(
                        a,
                        b,
                        switch (name) {
                            case "min" -> Math::min;
                            case "max" -> Math::max;
                            case "pow" -> Math::pow;
                            case "mod" -> (x, y) -> x - y * Math.floor(x / y);
                            default -> throw error("Unknown binary function " + name);
                        });
            require(",");
            var c = compare();
            require(")");
            return switch (name) {
                case "if" -> v -> a.value(v) != 0 ? b.value(v) : c.value(v);
                case "clamp" -> v -> Math.clamp(a.value(v), b.value(v), c.value(v));
                case "lerp" ->
                        v -> {
                            double t = c.value(v);
                            return finite((1 - t) * a.value(v) + t * b.value(v));
                        };
                case "smoothstep" ->
                        v -> {
                            double lo = a.value(v), hi = b.value(v);
                            if (hi <= lo)
                                throw new IllegalArgumentException(
                                        "smoothstep needs increasing edges");
                            double t = Math.clamp(finite((c.value(v) - lo) / (hi - lo)), 0, 1);
                            return t * t * (3 - 2 * t);
                        };
                default -> throw error("Unknown ternary function " + name);
            };
        }
    }
}
