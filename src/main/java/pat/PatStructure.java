package pat;

import pat.PatAssembly.Position;
import pat.PatAssets.Key;
import pat.PatTransform.*;

import java.util.*;

/** Precompute once when a consumer reports a changed assembly. All positions are relative. */
public final class PatStructure {
    public record Cell(
            Position position,
            String role,
            String material,
            int outside,
            int seams,
            Set<String> adjacent,
            int exposedAxes) {
        public boolean exterior() {
            return outside != 0;
        }

        public boolean corner() {
            return exposedAxes == 3;
        }

        public boolean edge() {
            return exposedAxes >= 2;
        }

        public boolean exposed(Direction face) {
            return (outside & (1 << face.ordinal())) != 0;
        }
    }

    public record Bounds(Position min, Position maxExclusive) {}

    public record Decoration(Key model, Affine matrix, int order) {}

    public record Rule(String condition, String argument, Key model) {
        boolean matches(Cell c) {
            return switch (condition) {
                case "exterior" -> c.exterior();
                case "interior" -> !c.exterior();
                case "edge" -> c.edge();
                case "corner" -> c.corner();
                case "seam" -> c.seams != 0;
                case "role" -> c.role.equals(argument);
                case "material" -> c.material.equals(argument);
                case "adjacent" -> c.adjacent.contains(argument);
                case "face" -> c.exposed(Direction.valueOf(argument.toUpperCase(Locale.ROOT)));
                default -> throw new IllegalArgumentException("unknown selector " + condition);
            };
        }
    }

    public record Layout(List<Cell> cells, Bounds bounds) {
        private static final Vec3 CENTER = new Vec3(8, 8, 8);

        private static void add(List<Decoration> out, Rule rule, Cell c, Affine rotation) {
            if (out.size() >= PatMotion.MAX_PARTS)
                throw new IllegalArgumentException("more than 4096 decorations");
            out.add(
                    new Decoration(
                            rule.model,
                            c.position.transform().multiply(rotation.around(CENTER)),
                            out.size()));
        }

        public List<Decoration> decorate(List<Rule> rules) {
            List<Decoration> result = new ArrayList<>();
            boolean outer =
                    rules.stream()
                            .anyMatch(
                                    r ->
                                            Set.of("skin", "rim", "vertex", "lining")
                                                    .contains(r.condition));
            var air = outer ? openAir() : Set.<Position>of();
            for (var c : cells) {
                var faces = new ArrayList<Direction>();
                var inner = new ArrayList<Direction>();
                if (outer)
                    for (var d : Direction.values())
                        if (c.exposed(d))
                            (air.contains(step(c.position, d)) ? faces : inner).add(d);
                for (var rule : rules) {
                    switch (rule.condition) {
                        case "skin", "lining" -> {
                            for (var d : rule.condition.equals("skin") ? faces : inner)
                                add(result, rule, c, new Mount(d.opposite(), 0).rotation());
                        }
                        case "joint" -> {
                            for (var d : Direction.values())
                                if (d.ordinal() % 2 == 1 && (c.seams & 1 << d.ordinal()) != 0)
                                    add(result, rule, c, new Mount(d.opposite(), 0).rotation());
                        }
                        case "rim", "vertex" -> {
                            for (int i = 0; i < faces.size(); i++)
                                for (int j = i + 1; j < faces.size(); j++) {
                                    Vec3 x = faces.get(i).vector(), y = faces.get(j).vector();
                                    if (x.dot(y) != 0) continue;
                                    if (rule.condition.equals("rim"))
                                        add(result, rule, c, Affine.basis(x, y, x.cross(y)));
                                    else
                                        for (int k = j + 1; k < faces.size(); k++) {
                                            var z = faces.get(k).vector();
                                            if (x.dot(z) != 0 || y.dot(z) != 0) continue;
                                            add(
                                                    result,
                                                    rule,
                                                    c,
                                                    x.cross(y).dot(z) > 0
                                                            ? Affine.basis(x, y, z)
                                                            : Affine.basis(y, x, z));
                                        }
                                }
                        }
                        default -> {
                            if (rule.matches(c))
                                add(
                                        result,
                                        rule,
                                        c,
                                        rule.condition.equals("face")
                                                ? new Mount(
                                                                Direction.valueOf(
                                                                                rule.argument
                                                                                        .toUpperCase(
                                                                                                Locale
                                                                                                        .ROOT))
                                                                        .opposite(),
                                                                0)
                                                        .rotation()
                                                : Affine.IDENTITY);
                        }
                    }
                }
            }
            return List.copyOf(result);
        }

        private static Position step(Position p, Direction d) {
            var v = d.vector();
            return new Position(p.x() + (int) v.x(), p.y() + (int) v.y(), p.z() + (int) v.z());
        }

        private Set<Position> openAir() {
            var lo = bounds.min;
            var hi = bounds.maxExclusive;
            long dx = hi.x() - lo.x() + 2L, dy = hi.y() - lo.y() + 2L, dz = hi.z() - lo.z() + 2L;
            if (dx > 262144 || dy > 262144 || dz > 262144 || dx * dy * dz > 262144)
                throw new IllegalArgumentException("outside scan exceeds 262144 cells");
            var occupied = new HashSet<Position>();
            for (var c : cells) occupied.add(c.position);
            var air = new HashSet<Position>();
            var queue = new ArrayDeque<Position>();
            var start = new Position(lo.x() - 1, lo.y() - 1, lo.z() - 1);
            queue.add(start);
            air.add(start);
            while (!queue.isEmpty()) {
                var p = queue.remove();
                for (var d : Direction.values()) {
                    var q = step(p, d);
                    if (q.x() < start.x()
                            || q.y() < start.y()
                            || q.z() < start.z()
                            || q.x() > hi.x()
                            || q.y() > hi.y()
                            || q.z() > hi.z()) continue;
                    if (!occupied.contains(q) && air.add(q)) queue.add(q);
                }
            }
            return air;
        }
    }

    public static List<Rule> rules(String text) {
        PatLimits.checkSource(text);
        List<Rule> result = new ArrayList<>();
        var lines =
                text.lines()
                        .map(s -> s.split("//", 2)[0].strip())
                        .filter(s -> !s.isEmpty())
                        .toList();
        if (lines.size() % 3 != 0 || lines.size() > 1536)
            throw new IllegalArgumentException("expected when ... / model ... / end");
        for (int i = 0; i < lines.size(); i += 3) {
            String[] test = lines.get(i).split("\\s+"), model = lines.get(i + 1).split("\\s+");
            if (test.length < 2
                    || !test[0].equals("when")
                    || model.length != 2
                    || !model[0].equals("model")
                    || !lines.get(i + 2).equals("end"))
                throw new IllegalArgumentException("invalid decoration rule");
            int args =
                    switch (test[1]) {
                        case "interior",
                                        "exterior",
                                        "corner",
                                        "edge",
                                        "seam",
                                        "skin",
                                        "rim",
                                        "vertex",
                                        "lining",
                                        "joint" ->
                                2;
                        case "face", "adjacent", "role", "material" -> 3;
                        default ->
                                throw new IllegalArgumentException("unknown selector " + test[1]);
                    };
            if (test.length != args) throw new IllegalArgumentException("wrong selector arity");
            if (test[1].equals("face")) Direction.valueOf(test[2].toUpperCase(Locale.ROOT));
            result.add(new Rule(test[1], args == 3 ? test[2] : "", PatSceneParser.id(model[1])));
        }
        return List.copyOf(result);
    }

    private final Map<Position, String> grid = new LinkedHashMap<>();
    private final Map<String, String> materials = new HashMap<>();

    public PatStructure setMaterial(String role, String material) {
        materials.put(role, material);
        return this;
    }

    public PatStructure add(int x, int y, int z, String role) {
        if (Math.max(Math.abs((long) x), Math.max(Math.abs((long) y), Math.abs((long) z)))
                        > 30000000
                || grid.putIfAbsent(new Position(x, y, z), Objects.requireNonNull(role)) != null)
            throw new IllegalArgumentException("invalid or duplicate assembly position");
        return this;
    }

    public Layout build() {
        if (grid.isEmpty()) throw new IllegalArgumentException("empty assembly");
        List<Cell> cells = new ArrayList<>();
        int x0 = Integer.MAX_VALUE, y0 = x0, z0 = x0, x1 = Integer.MIN_VALUE, y1 = x1, z1 = x1;
        for (var e : grid.entrySet()) {
            Position p = e.getKey();
            String role = e.getValue(), material = materials.getOrDefault(role, role);
            x0 = Math.min(x0, p.x());
            y0 = Math.min(y0, p.y());
            z0 = Math.min(z0, p.z());
            x1 = Math.max(x1, p.x() + 1);
            y1 = Math.max(y1, p.y() + 1);
            z1 = Math.max(z1, p.z() + 1);
            int outside = 0, seams = 0, axes = 0;
            var adjacent = new HashSet<String>();
            for (Direction d : Direction.values()) {
                var v = d.vector();
                String other =
                        grid.get(
                                new Position(
                                        p.x() + (int) v.x(),
                                        p.y() + (int) v.y(),
                                        p.z() + (int) v.z()));
                if (other == null) {
                    outside |= 1 << d.ordinal();
                    axes |= 1 << (d.ordinal() / 2);
                } else {
                    adjacent.add(other);
                    if (!material.equals(materials.getOrDefault(other, other)))
                        seams |= 1 << d.ordinal();
                }
            }
            cells.add(
                    new Cell(
                            p,
                            role,
                            material,
                            outside,
                            seams,
                            Set.copyOf(adjacent),
                            Integer.bitCount(axes)));
        }
        return new Layout(
                List.copyOf(cells), new Bounds(new Position(x0, y0, z0), new Position(x1, y1, z1)));
    }
}
