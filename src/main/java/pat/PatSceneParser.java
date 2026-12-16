package pat;

import pat.PatAssets.Key;
import pat.PatMotion.*;
import pat.PatScene.*;
import pat.PatTransform.*;

import java.util.*;

/** Strict, line-oriented loader. No file or class lookups during evaluation. */
final class PatSceneParser {
    static final PatFormula ONE = new PatFormula("1"), ZERO = new PatFormula("0");
    static final Set<String> PRIMITIVES =
            Set.of(
                    "box",
                    "plane",
                    "cylinder",
                    "tube",
                    "cone",
                    "frustum",
                    "sphere",
                    "ring",
                    "torus",
                    "arc",
                    "prism",
                    "mesh",
                    "extrude",
                    "lathe");
    private static final Set<String> ANCHORS =
            Set.of(
                    "head",
                    "hat",
                    "body",
                    "back",
                    "belt",
                    "left_arm",
                    "right_arm",
                    "left_shoulder",
                    "right_shoulder",
                    "left_elbow",
                    "right_elbow",
                    "left_knee",
                    "right_knee",
                    "left_wrist",
                    "right_wrist",
                    "left_ankle",
                    "right_ankle",
                    "left_forearm",
                    "right_forearm",
                    "left_hand",
                    "right_hand",
                    "left_leg",
                    "right_leg",
                    "left_thigh",
                    "right_thigh",
                    "left_shin",
                    "right_shin",
                    "left_foot",
                    "right_foot");

    private record Line(int number, String[] words) {
        String get(int i) {
            if (i >= words.length) throw error("missing argument");
            return words[i];
        }

        String op() {
            return words[0];
        }

        String tail(int i) {
            get(i);
            return String.join(" ", Arrays.copyOfRange(words, i, words.length));
        }

        void count(int n) {
            if (words.length != n) throw error("expected " + (n - 1) + " arguments");
        }

        double num(int i) {
            double v = Double.parseDouble(get(i));
            if (!Double.isFinite(v) || Math.abs(v) > 1e8) throw error("number out of range");
            return v;
        }

        boolean flag() {
            count(2);
            if (!Set.of("true", "false").contains(get(1))) throw error("expected boolean");
            return Boolean.parseBoolean(get(1));
        }

        Vec3 vec(int i) {
            return new Vec3(num(i), num(i + 1), num(i + 2));
        }

        IllegalArgumentException error(String message) {
            return new IllegalArgumentException(
                    "PATE line " + number + " (" + op() + "): " + message);
        }
    }

    private final Deque<Line> lines = new ArrayDeque<>();
    private final Map<String, Key> textures = new HashMap<>();
    private final Map<String, Material> materials = new HashMap<>();
    private final Map<String, Node> nodes = new LinkedHashMap<>();
    private final Map<String, PatFormula> defs = new LinkedHashMap<>();
    private final Map<String, Double> inputs = new LinkedHashMap<>();
    private final Map<String, Clip> clips = new HashMap<>();
    private final List<Layer> layers = new ArrayList<>();
    private final List<PatCollision.Box> collision = new ArrayList<>();
    private final Set<String> hide = new HashSet<>();
    private Line line;
    private double near = 0, far = 0;
    private int generated;
    private int remaining = 131072, channels = 0;

    private Line next() {
        if (lines.isEmpty()) throw line.error("missing end");
        return line = lines.removeFirst();
    }

    private boolean more() {
        if (!next().op().equals("end")) return true;
        line.count(1);
        return false;
    }

    private static <T> void put(Map<String, T> map, String key, T value) {
        if (!key.matches("[A-Za-z_][A-Za-z_0-9.]{0,95}") || map.putIfAbsent(key, value) != null)
            throw new IllegalArgumentException("invalid or duplicate name " + key);
    }

    static Key id(String s) {
        String[] parts = s.split(":", 2);
        if (parts.length != 2) throw new IllegalArgumentException("expected namespace:path");
        return new Key(parts[0], parts[1]);
    }

    PatScene parse(String source) {
        PatLimits.checkSource(source);
        int n = 0;
        for (var raw : source.split("\\R")) {
            if (++n > PatLimits.MAX_LINES) throw new IllegalArgumentException("PATE line limit");
            String s = raw.split("//", 2)[0].strip();
            if (!s.isEmpty()) lines.add(new Line(n, s.split("\\s+")));
        }
        if (lines.isEmpty()) throw new IllegalArgumentException("empty scene");
        Line header = next();
        header.count(2);
        if (header.op().equals("structure") && header.get(1).equals("1"))
            return PatSkin.parse(lines.stream().map(Line::words).toList());
        if (header.op().equals("connected") && header.get(1).equals("2")) {
            int segments = 16;
            double radius = 2;
            var paint = new Paint();
            while (!lines.isEmpty()) {
                var l = next();
                switch (l.op()) {
                    case "segments" -> {
                        l.count(2);
                        segments = Integer.parseInt(l.get(1));
                    }
                    case "radius" -> {
                        l.count(2);
                        radius = l.num(1);
                    }
                    default -> {
                        if (!paint.accept(l)) throw l.error("unknown connector property");
                    }
                }
            }
            if (segments < 8 || segments > 32 || segments % 8 != 0 || radius <= 0 || radius >= 8)
                throw line.error("segments must be 8, 16, 24 or 32 and radius in (0,8)");
            var list = new ArrayList<PatMesh>();
            for (int mask = 0; mask < 64; mask++)
                list.add(PatSweep.connector(mask, radius, segments));
            var shape =
                    new Shape(
                            Kind.MESH,
                            null,
                            null,
                            null,
                            "",
                            paint.build(),
                            ONE,
                            new PatDetails.Link(List.copyOf(list)));
            var root =
                    new Node(
                            new Part("joint", null, Affine.IDENTITY, Vec3.ZERO),
                            "",
                            Map.of(),
                            Direction.UP.vector(),
                            ONE,
                            List.of(shape));
            return new PatScene(
                    Map.of("joint", root),
                    Map.of(),
                    List.of(),
                    Map.of("connections", 0.),
                    Set.of(),
                    List.of());
        }
        if (header.op().equals("connected") && header.get(1).equals("1"))
            return PatConnections.parse(lines.stream().map(Line::words).toList());
        if (!Set.of("pate", "armor", "patfx").contains(header.op()) || !header.get(1).equals("1"))
            throw header.error("expected pate 1, armor 1 or patfx 1");
        Map<String, Map<String, Node>> bases = new HashMap<>();
        try {
            while (!lines.isEmpty()) {
                Line l = next();
                switch (l.op()) {
                    case "texture" -> {
                        l.count(3);
                        put(textures, l.get(1), id(l.get(2)));
                    }
                    case "input" -> {
                        l.count(3);
                        put(inputs, l.get(1), l.num(2));
                    }
                    case "let" -> put(defs, l.get(1), new PatFormula(l.tail(2)));
                    case "hide" -> {
                        l.count(2);
                        String target = l.get(1);
                        if (!target.equals("armor")
                                && !target.matches(
                                        "(armor|player)\\.(head|hat|body|left_arm|right_arm|left_leg|right_leg)"))
                            throw l.error("unknown hide target " + target);
                        hide.add(target);
                    }
                    case "collision" -> {
                        l.count(7);
                        collision.add(new PatCollision.Box(l.vec(1), l.vec(4)));
                    }
                    case "material" -> {
                        l.count(2);
                        var m = new Paint();
                        while (more())
                            if (!m.accept(line)) throw line.error("unknown material property");
                        put(materials, l.get(1), m.build());
                    }
                    case "template" -> {
                        l.count(2);
                        if (bases.size() >= 64) throw l.error("template limit");
                        put(bases, l.get(1), Map.copyOf(nodes));
                        nodes.clear();
                    }
                    case "extends" -> {
                        l.count(2);
                        if (!nodes.isEmpty() || !bases.containsKey(l.get(1)))
                            throw l.error("expected previous template before nodes");
                        nodes.putAll(bases.get(l.get(1)));
                    }
                    case "remove" -> {
                        l.count(2);
                        if (nodes.remove(l.get(1)) == null) throw l.error("unknown node");
                    }
                    case "lod" -> {
                        l.count(3);
                        if (!nodes.isEmpty() || near != 0 || !(l.num(1) > 0 && l.num(2) > l.num(1)))
                            throw l.error("declare lod NEAR FAR before parts, 0 < NEAR < FAR");
                        near = l.num(1);
                        far = l.num(2);
                        inputs.putIfAbsent("distance", 0.);
                    }
                    case "plant", "fracture" -> {
                        boolean plant = l.op().equals("plant");
                        l.count(plant ? 11 : 10);
                        var m = materials.get(l.get(plant ? 9 : 8));
                        var leaf = plant ? materials.get(l.get(10)) : null;
                        if (m == null || plant && leaf == null) throw l.error("unknown material");
                        var parts =
                                plant
                                        ? PatProcedural.plant(
                                                l.get(1),
                                                l.vec(2),
                                                Integer.parseInt(l.get(5)),
                                                Integer.parseInt(l.get(6)),
                                                l.num(7),
                                                l.num(8),
                                                m,
                                                leaf)
                                        : PatProcedural.fracture(
                                                l.get(1),
                                                l.vec(2),
                                                l.vec(5),
                                                Integer.parseInt(l.get(9)),
                                                m);
                        generated += parts.size();
                        if (generated > 4096) throw l.error("generated part limit exceeded");
                        for (var node : parts) {
                            if ((remaining -= node.shapes().getFirst().mesh().faces().size()) < 0)
                                throw l.error("face limit exceeded");
                            put(nodes, node.part().name(), node);
                        }
                        inputs.putIfAbsent("seed", 0.);
                        inputs.putIfAbsent(plant ? "growth" : "damage", plant ? 1. : 0.);
                        if (plant) inputs.putIfAbsent("wind", 0.);
                    }
                    case "animation" -> animation(l);
                    case "layer" -> layer(l);
                    default -> node(l);
                }
            }
            for (var layer : layers)
                for (var c : layer.channels())
                    if (!nodes.containsKey(c.bone()))
                        throw line.error("unknown layer bone " + c.bone());
            return new PatScene(nodes, defs, layers, inputs, hide, collision);
        } catch (IllegalArgumentException ex) {
            if (ex.getMessage() != null && ex.getMessage().startsWith("PATE line")) throw ex;
            throw line.error(ex.getMessage());
        }
    }

    private final class Paint {
        Key texture, alternate;
        PatFormula scaleU = ONE, scaleV = ONE, wave = ZERO, phase = ZERO, condition = ZERO;
        PatFormula tint = new PatFormula("#ffffff"),
                alpha = ONE,
                light = ZERO,
                u = ZERO,
                v = ZERO,
                angle = ZERO,
                visible = ONE;

        boolean accept(Line l) {
            switch (l.op()) {
                case "material" -> {
                    l.count(2);
                    var m = materials.get(l.get(1));
                    if (m == null) throw l.error("unknown material");
                    texture = m.texture();
                    tint = m.tint();
                    alpha = m.alpha();
                    light = m.light();
                    u = m.u();
                    v = m.v();
                    angle = m.angle();
                    scaleU = m.scaleU();
                    scaleV = m.scaleV();
                    wave = m.wave();
                    phase = m.phase();
                    alternate = m.alternate();
                    condition = m.condition();
                    visible = m.visible();
                }
                case "texture" -> {
                    l.count(2);
                    String key = l.get(1);
                    texture = key.contains(":") ? id(key) : textures.get(key);
                    if (texture == null) throw l.error("unknown texture " + key);
                }
                case "color", "tint" -> tint = new PatFormula(l.tail(1));
                case "alpha" -> alpha = new PatFormula(l.tail(1));
                case "emission" -> light = new PatFormula(l.tail(1));
                case "uv_u" -> u = new PatFormula(l.tail(1));
                case "uv_v" -> v = new PatFormula(l.tail(1));
                case "uv_scale_u" -> scaleU = new PatFormula(l.tail(1));
                case "uv_scale_v" -> scaleV = new PatFormula(l.tail(1));
                case "uv_wave" -> wave = new PatFormula(l.tail(1));
                case "uv_phase" -> phase = new PatFormula(l.tail(1));
                case "texture_if" -> {
                    String key = l.get(1);
                    alternate = key.contains(":") ? id(key) : textures.get(key);
                    if (alternate == null) throw l.error("unknown alternate texture " + key);
                    condition = new PatFormula(l.tail(2));
                }
                case "uv_rotate" -> angle = new PatFormula(l.tail(1));
                case "visible" -> visible = new PatFormula(l.tail(1));
                default -> {
                    return false;
                }
            }
            return true;
        }

        Material build() {
            return new Material(
                    texture, tint, alpha, light, u, v, angle, visible, scaleU, scaleV, wave, phase,
                    alternate, condition);
        }
    }

    static Vec3 axis(Line l) {
        if (l.words.length == 4) return l.vec(1).normalized();
        l.count(2);
        return switch (l.get(1)) {
            case "x" -> Direction.EAST.vector();
            case "y" -> Direction.UP.vector();
            case "z" -> Direction.SOUTH.vector();
            default -> throw l.error("expected x, y, z or vector");
        };
    }

    private static String channel(Line l) {
        String axis = l.get(1);
        if (!Set.of("rotate", "translate", "scale").contains(l.op())
                || !(Set.of("x", "y", "z").contains(axis)
                        || l.op().equals("rotate") && axis.equals("axis")))
            throw l.error("invalid channel");
        return l.op() + "." + axis;
    }

    private void node(Line start) {
        String type = start.op(), name = start.get(1);
        if (PRIMITIVES.contains(type)) {
            start.count(2);
            put(
                    nodes,
                    name,
                    new Node(
                            new Part(name, null, Affine.IDENTITY, Vec3.ZERO),
                            "",
                            Map.of(),
                            Direction.UP.vector(),
                            ONE,
                            List.of(shape(start))));
            return;
        }
        Kind kind =
                switch (type) {
                    case "part", "bone", "attach" -> Kind.MODEL;
                    case "item_slot" -> Kind.ITEM;
                    case "fluid_volume" -> Kind.FLUID;
                    case "display" -> Kind.DISPLAY;
                    case "emitter" -> Kind.EFFECT;
                    default -> throw start.error("unknown node");
                };
        if (start.words.length > 3) throw start.error("expected name [parent]");
        boolean attach = type.equals("attach");
        if (attach && !ANCHORS.contains(start.get(2)))
            throw start.error("unknown equipment anchor");
        String parent = !attach && start.words.length == 3 ? start.get(2) : null;
        String context = attach ? "attach." + start.get(2) : kind == Kind.ITEM ? "fixed" : "";
        Vec3 origin = Vec3.ZERO, pivot = Vec3.ZERO, axis = Direction.UP.vector();
        Key model = null;
        String input = null;
        var data = new ArrayList<String>();
        var moves = new LinkedHashMap<String, PatFormula>();
        var shapes = new ArrayList<Shape>();
        var paint = new Paint();
        PatFormula visible = ONE;
        while (more()) {
            Line l = line;
            switch (l.op()) {
                case "pivot" -> {
                    l.count(4);
                    pivot = l.vec(1);
                }
                case "offset", "position" -> {
                    l.count(4);
                    origin = l.vec(1);
                }
                case "axis" -> axis = axis(l);
                case "parent" -> {
                    l.count(2);
                    parent = l.get(1);
                }
                case "visible", "enabled" -> visible = new PatFormula(l.tail(1));
                case "model" -> {
                    l.count(2);
                    model = id(l.get(1));
                }
                case "input" -> {
                    l.count(2);
                    input = l.get(1);
                }
                case "context" -> {
                    l.count(2);
                    context = l.get(1);
                }
                case "rotate", "scale", "translate" -> {
                    if (l.op().equals("scale") && l.words.length == 2) {
                        PatFormula f = new PatFormula(l.get(1));
                        for (String a : List.of("x", "y", "z")) put(moves, "scale." + a, f);
                    } else put(moves, channel(l), new PatFormula(l.tail(2)));
                }
                case "amount", "capacity", "smoothing" -> {
                    if (kind != Kind.FLUID) throw l.error("expected fluid_volume");
                    data.add(l.tail(0));
                }
                case "bounds" -> {
                    l.count(7);
                    l.vec(1);
                    l.vec(4);
                    data.add(l.tail(0));
                }
                case "surface", "animated" -> {
                    l.flag();
                    data.add(l.tail(0));
                }
                case "fill_direction" -> {
                    l.count(2);
                    Direction.valueOf(l.get(1).toUpperCase(Locale.ROOT));
                    data.add(l.tail(0));
                }
                case "target", "radius", "segments" -> {
                    if (kind != Kind.EFFECT) throw l.error("expected emitter");
                    l.count(l.op().equals("target") ? 4 : 2);
                    data.add(l.tail(0));
                }
                case "size",
                        "resolution",
                        "text",
                        "value",
                        "bar",
                        "background",
                        "gauge",
                        "indicator",
                        "page",
                        "image",
                        "item",
                        "graph",
                        "particle",
                        "rate",
                        "lifetime",
                        "spread",
                        "velocity",
                        "size_start",
                        "size_end" -> {
                    if (kind != Kind.EFFECT && kind != Kind.DISPLAY)
                        throw l.error("expected display or emitter");
                    data.add(l.tail(0));
                }
                default -> {
                    if (PRIMITIVES.contains(l.op())) shapes.add(shape(l));
                    else if (!paint.accept(l)) throw l.error("unknown property");
                }
            }
        }
        if (kind == Kind.ITEM || kind == Kind.FLUID) {
            if (input == null) throw start.error("missing input");
            if (kind == Kind.ITEM
                    && !Set.of(
                                    "none",
                                    "fixed",
                                    "ground",
                                    "gui",
                                    "head",
                                    "first_person_left_hand",
                                    "first_person_right_hand",
                                    "third_person_left_hand",
                                    "third_person_right_hand")
                            .contains(context)) throw start.error("invalid item context");
        }
        if (kind != Kind.MODEL && model != null) throw start.error("unexpected model");
        if (kind != Kind.MODEL || model != null)
            shapes.add(
                    new Shape(
                            kind,
                            null,
                            model,
                            input,
                            context,
                            paint.build(),
                            ONE,
                            PatDetails.compile(kind, data, input)));
        for (var sh : shapes)
            if (sh.data() instanceof PatDetails.Trace trace)
                if ((remaining -= trace.segments() * 6) < 0)
                    throw start.error("trace face budget exceeded");
        if (type.equals("bone")) {
            origin = origin.add(pivot);
            pivot = Vec3.ZERO;
        }
        put(
                nodes,
                name,
                new Node(
                        new Part(
                                name,
                                "root".equals(parent) ? null : parent,
                                Affine.translation(origin),
                                pivot),
                        attach ? start.get(2) : "",
                        Map.copyOf(moves),
                        axis,
                        visible,
                        List.copyOf(shapes)));
    }

    private Shape shape(Line start) {
        String op = start.op();
        Vec3 p = Vec3.ZERO, axis = Direction.UP.vector(), to = null, sz = null;
        if (start.words.length == 7) {
            p = start.vec(1);
            sz = start.vec(4);
        } else if (start.words.length > 2) throw start.error("invalid primitive arguments");
        double r = 1, h = 1, s = .5, degrees = 360;
        int n = 12;
        boolean caps = true;
        String mirror = "";
        List<Vec3> points = new ArrayList<>();
        List<int[]> polygons = new ArrayList<>();
        var paint = new Paint();
        PatFormula visible = ONE;
        while (more()) {
            Line l = line;
            switch (l.op()) {
                case "center", "from" -> {
                    l.count(4);
                    p = l.vec(1);
                }
                case "to" -> {
                    l.count(4);
                    to = l.vec(1);
                }
                case "size" -> {
                    l.count(4);
                    sz = l.vec(1);
                }
                case "axis" -> axis = axis(l);
                case "height" -> {
                    l.count(2);
                    h = l.num(1);
                }
                case "radius" -> {
                    l.count(2);
                    r = l.num(1);
                }
                case "thickness", "top_radius", "minor_radius" -> {
                    l.count(2);
                    s = l.num(1);
                }
                case "sweep" -> {
                    l.count(2);
                    degrees = l.num(1);
                }
                case "segments" -> {
                    l.count(2);
                    n = Integer.parseInt(l.get(1));
                }
                case "caps" -> caps = l.flag();
                case "mirror" -> {
                    l.count(2);
                    mirror = l.get(1);
                    if (!mirror.matches("[xyz]")) throw l.error("expected x, y or z");
                }
                case "point" -> {
                    l.count(3);
                    points.add(new Vec3(l.num(1), l.num(2), 0));
                }
                case "vertex" -> {
                    l.count(4);
                    points.add(l.vec(1));
                }
                case "face" -> {
                    if (l.words.length != 4 && l.words.length != 5)
                        throw l.error("expected 3 or 4 indices");
                    polygons.add(
                            Arrays.stream(l.words, 1, l.words.length)
                                    .mapToInt(Integer::parseInt)
                                    .toArray());
                }
                case "visible" -> visible = new PatFormula(l.tail(1));
                default -> {
                    if (!paint.accept(l)) throw l.error("unknown primitive property");
                }
            }
        }
        PatMesh mesh;
        if (op.equals("box") || op.equals("plane")) {
            if (to != null) sz = to.subtract(p);
            if (sz == null) throw start.error("missing dimensions");
            mesh = PatMesh.box(p, sz);
            if (op.equals("plane")) {
                int i = sz.y() == 0 ? 1 : sz.z() == 0 ? 3 : sz.x() == 0 ? 5 : -1;
                if (i < 0) throw start.error("plane requires a zero dimension");
                mesh = new PatMesh(List.of(mesh.faces().get(i)));
            }
        } else {
            if (to != null) {
                axis = to.subtract(p);
                h = Math.sqrt(axis.dot(axis));
            }
            if (n < 3 || n > 256 || r <= 0 || h <= 0)
                throw start.error("invalid primitive dimensions");
            mesh = PatMesh.primitive(op, p, axis, r, h, s, n, degrees, points, polygons, caps);
        }
        if ((remaining -= mesh.faces().size()) < 0) throw start.error("scene face budget exceeded");
        if (!mirror.isEmpty()) mesh = mirror(mesh, mirror);
        PatDetails detail = null;
        if (near > 0 && n > 6 && !Set.of("box", "plane", "mesh", "extrude").contains(op)) {
            var levels = new ArrayList<PatMesh>();
            for (int count : new int[] {Math.max(6, n / 2), Math.max(4, n / 4)}) {
                var low =
                        PatMesh.primitive(
                                op, p, axis, r, h, s, count, degrees, points, polygons, caps);
                if (!mirror.isEmpty()) low = mirror(low, mirror);
                levels.add(low);
            }
            detail = new PatDetails.Lod(near, far, levels.getFirst(), levels.getLast());
        }
        return new Shape(Kind.MESH, mesh, null, null, "", paint.build(), visible, detail);
    }

    private static PatMesh mirror(PatMesh mesh, String mirror) {
        var reflect =
                Affine.basis(
                        new Vec3(mirror.equals("x") ? -1 : 1, 0, 0),
                        new Vec3(0, mirror.equals("y") ? -1 : 1, 0),
                        new Vec3(0, 0, mirror.equals("z") ? -1 : 1));
        return new PatMesh(mesh.faces().stream().map(f -> f.transform(reflect)).toList());
    }

    private record Clip(List<Channel> list, double duration, boolean loop) {}

    private void animation(Line start) {
        start.count(2);
        double duration = 0, longest = 0;
        boolean loop = false;
        var list = new ArrayList<Channel>();
        while (more()) {
            Line l = line;
            switch (l.op()) {
                case "duration" -> {
                    l.count(2);
                    duration = l.num(1);
                }
                case "loop" -> loop = l.flag();
                case "bone" -> {
                    l.count(2);
                    String bone = l.get(1);
                    next().count(2);
                    String target = channel(line);
                    var keys = new ArrayList<PatMotion.Key>();
                    while (more()) {
                        line.count(4);
                        if (!line.op().equals("key")) throw line.error("expected key");
                        keys.add(
                                new PatMotion.Key(
                                        line.num(1),
                                        line.num(2),
                                        Interpolation.valueOf(
                                                line.get(3).toUpperCase(Locale.ROOT))));
                    }
                    Track track = new Track(keys, Playback.CLAMP);
                    longest = Math.max(longest, track.duration());
                    list.add(new Channel(bone, target, track, null));
                }
                default -> throw l.error("invalid animation property");
            }
        }
        if (duration < longest || duration <= 0 || list.isEmpty())
            throw start.error("invalid clip duration or no channels");
        put(clips, start.get(1), new Clip(List.copyOf(list), duration, loop));
    }

    private void layer(Line start) {
        start.count(2);
        var list = new ArrayList<Channel>();
        Set<String> mask = Set.of();
        String bone = null;
        double fade = 0, duration = 0;
        int priority = 0;
        PatFormula weight = ONE, time = new PatFormula("tick");
        boolean additive = false, loop = false;
        while (more()) {
            Line l = line;
            switch (l.op()) {
                case "animation" -> {
                    l.count(2);
                    Clip clip = clips.get(l.get(1));
                    if (clip == null || duration != 0) throw l.error("expected one declared clip");
                    duration = clip.duration;
                    loop = clip.loop;
                    list.addAll(clip.list);
                }
                case "weight" -> weight = new PatFormula(l.tail(1));
                case "clock" -> time = new PatFormula(l.tail(1));
                case "fade" -> {
                    l.count(2);
                    fade = l.num(1);
                    if (fade < 0) throw l.error("negative fade");
                }
                case "priority" -> {
                    l.count(2);
                    priority = Integer.parseInt(l.get(1));
                }
                case "mask" -> mask = Set.of(Arrays.copyOfRange(l.words, 1, l.words.length));
                case "mode" -> {
                    l.count(2);
                    if (!Set.of("additive", "override").contains(l.get(1)))
                        throw l.error("layer mode");
                    additive = l.get(1).equals("additive");
                }
                case "bone" -> {
                    l.count(2);
                    bone = l.get(1);
                }
                default -> {
                    if (bone == null) throw l.error("declare bone first");
                    list.add(new Channel(bone, channel(l), null, new PatFormula(l.tail(2))));
                }
            }
        }
        if ((channels += list.size()) > 16384) throw start.error("layer channel budget");
        var selected = mask;
        if (!mask.isEmpty()) list.removeIf(c -> !selected.contains(c.bone()));
        if (list.isEmpty()) throw start.error("empty layer");
        layers.add(
                new Layer(
                        List.copyOf(list), weight, time, duration, loop, additive, fade, priority));
    }
}
