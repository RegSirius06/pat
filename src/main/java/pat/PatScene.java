package pat;

import static pat.PatFormula.unit;

import pat.PatAssets.Key;
import pat.PatMotion.*;
import pat.PatTransform.*;

import java.io.*;
import java.util.*;

/** Shared immutable PATE definition. Animation memory lives in Player only. */
public final class PatScene {
    public enum Kind {
        MESH,
        MODEL,
        ITEM,
        FLUID,
        DISPLAY,
        EFFECT
    }

    public record Surface(
            Key texture,
            int argb,
            int emission,
            double u,
            double v,
            double angle,
            double scaleU,
            double scaleV,
            double wave,
            double phase) {
        public Surface(Key texture, int argb, int emission, double u, double v, double angle) {
            this(texture, argb, emission, u, v, angle, 1, 1, 0, 0);
        }

        /** UV transformed about the texture centre. Angles in degrees, wave phase in radians. */
        public record UV(double u, double v) {}

        public UV map(double x, double y, double cos, double sin) {
            double dx = (x - .5) * scaleU, dy = (y - .5) * scaleV;
            if (wave != 0) dx += wave * Math.sin(2 * Math.PI * y + phase);
            return new UV(dx * cos - dy * sin + .5 + u, dx * sin + dy * cos + .5 + v);
        }
    }

    public record Draw(
            String bone,
            String anchor,
            Kind kind,
            PatMesh mesh,
            Key model,
            String input,
            String context,
            Affine matrix,
            Surface surface,
            PatDetails data,
            double fill,
            List<Double> readings) {}

    public record Bounds(Vec3 min, Vec3 max) {}

    public record Frame(Map<String, Affine> bones, List<Draw> draws) {
        /**
         * Exact mesh bounds at this pose. Opaque external models and items require caller bounds.
         */
        public Optional<Bounds> meshBounds() {
            double x = Double.POSITIVE_INFINITY, y = x, z = x, u = -x, v = -x, w = -x;
            for (var d : draws)
                if (d.mesh != null)
                    for (var face : d.mesh.faces())
                        for (int i = 0; i < 4; i++) {
                            Vec3 p = d.matrix.point(face.point(i));
                            x = Math.min(x, p.x());
                            y = Math.min(y, p.y());
                            z = Math.min(z, p.z());
                            u = Math.max(u, p.x());
                            v = Math.max(v, p.y());
                            w = Math.max(w, p.z());
                        }
            return x > u
                    ? Optional.empty()
                    : Optional.of(new Bounds(new Vec3(x, y, z), new Vec3(u, v, w)));
        }
    }

    record Material(
            Key texture,
            PatFormula tint,
            PatFormula alpha,
            PatFormula light,
            PatFormula u,
            PatFormula v,
            PatFormula angle,
            PatFormula visible,
            PatFormula scaleU,
            PatFormula scaleV,
            PatFormula wave,
            PatFormula phase,
            Key alternate,
            PatFormula condition) {
        Surface sample(PatFormula.Clock clock) {
            int color = (int) (long) tint.evaluate(clock);
            int opacity = (int) Math.round((color >>> 24) * unit(alpha.evaluate(clock)));
            return new Surface(
                    alternate != null && condition.evaluate(clock) != 0 ? alternate : texture,
                    (color & 0xffffff) | (opacity << 24),
                    (int) Math.round(15 * unit(light.evaluate(clock) / 15)),
                    u.evaluate(clock),
                    v.evaluate(clock),
                    angle.evaluate(clock),
                    scaleU.evaluate(clock),
                    scaleV.evaluate(clock),
                    wave.evaluate(clock),
                    phase.evaluate(clock));
        }
    }

    record Shape(
            Kind kind,
            PatMesh mesh,
            Key model,
            String input,
            String context,
            Material material,
            PatFormula visible,
            PatDetails data) {}

    record Node(
            Part part,
            String anchor,
            Map<String, PatFormula> channels,
            Vec3 axis,
            PatFormula visible,
            List<Shape> shapes) {}

    record Channel(String bone, String name, Track track, PatFormula expression) {}

    record Layer(
            List<Channel> channels,
            PatFormula weight,
            PatFormula clock,
            double duration,
            boolean loop,
            boolean additive,
            double fade,
            int priority) {}

    private final PatSkin skin;
    private final Rig rig;
    private final Map<String, Node> nodes;
    private final Map<String, PatFormula> definitions;
    private final List<Layer> layers;
    private final Map<String, Double> defaults;
    private final Map<String, String> anchors = new HashMap<>();
    private final Set<String> hide;
    private final List<PatCollision.Box> collision;

    PatScene(
            Map<String, Node> nodes,
            Map<String, PatFormula> definitions,
            List<Layer> layers,
            Map<String, Double> defaults,
            Set<String> hide,
            List<PatCollision.Box> collision) {
        this(nodes, definitions, layers, defaults, hide, collision, null);
    }

    PatScene(
            Map<String, Node> nodes,
            Map<String, PatFormula> definitions,
            List<Layer> layers,
            Map<String, Double> defaults,
            Set<String> hide,
            List<PatCollision.Box> collision,
            PatSkin skin) {
        this.skin = skin;
        rig = new Rig(nodes.values().stream().map(Node::part).toList());
        this.nodes = Map.copyOf(nodes);
        for (var p : rig.parts()) {
            String own = nodes.get(p.name()).anchor;
            anchors.put(p.name(), own.isEmpty() ? anchors.getOrDefault(p.parent(), "body") : own);
        }
        this.definitions = Collections.unmodifiableMap(new LinkedHashMap<>(definitions));
        this.layers = layers.stream().sorted(Comparator.comparingInt(Layer::priority)).toList();
        this.defaults = Collections.unmodifiableMap(new LinkedHashMap<>(defaults));
        this.hide = Set.copyOf(hide);
        this.collision = List.copyOf(collision);
    }

    boolean equipment() {
        return nodes.values().stream().anyMatch(n -> !n.anchor.isEmpty());
    }

    String anchor(String bone) {
        return anchors.get(bone);
    }

    public Set<String> hidden() {
        return hide;
    }

    public List<PatCollision.Box> collision() {
        return collision;
    }

    public Rig rig() {
        return rig;
    }

    public Map<String, Double> inputs() {
        return defaults;
    }

    public Set<Key> models() {
        var out = new LinkedHashSet<Key>();
        if (skin != null) for (var rule : skin.rules()) out.add(rule.model());
        for (var node : nodes.values())
            for (var s : node.shapes) if (s.model != null) out.add(s.model);
        return Set.copyOf(out);
    }

    public static PatScene parse(String source) {
        return new PatSceneParser().parse(source);
    }

    public static PatScene read(InputStream stream) throws IOException {
        var bytes = stream.readNBytes(PatLimits.SOURCE_BYTES + 1);
        if (bytes.length > PatLimits.SOURCE_BYTES) throw new IOException("PATE exceeds 2 MiB");
        return parse(
                java.nio.charset.StandardCharsets.UTF_8
                        .newDecoder()
                        .decode(java.nio.ByteBuffer.wrap(bytes))
                        .toString());
    }

    public Player player() {
        return new Player();
    }

    public final class Player {
        private final PatFormula.Clock clock = new PatFormula.Clock();
        private final Map<String, Map<String, Double>> values = new HashMap<>();

        private final Map<Shape, PatTrace> traces = new IdentityHashMap<>();

        private final PatJoints.Input jointInputs =
                (key, fallback) -> clock.input(key, defaults.getOrDefault(key, fallback));
        private PatStructure.Layout current;
        private Player replacement;

        private Player() {
            nodes.keySet().forEach(k -> values.put(k, new HashMap<>()));
        }

        public Frame sample(PatVisual inputs, double tick) {
            return sample(inputs, tick, Affine.IDENTITY);
        }

        public Frame sample(PatVisual inputs, double tick, Affine root) {
            if (skin != null && inputs.layout() != null) {
                if (current != inputs.layout()) {
                    replacement = skin.scene(inputs.layout(), false).player();
                    current = inputs.layout();
                }
                return replacement.sample(inputs, tick, root);
            }
            clock.begin(inputs, tick);
            try {
                defaults.forEach((name, v) -> clock.bind(name, inputs.value(name, v)));
                definitions.forEach((name, f) -> clock.bind(name, f.evaluate(clock)));
                for (var entry : nodes.entrySet()) {
                    var v = values.get(entry.getKey());
                    v.clear();
                    entry.getValue().channels.forEach((name, f) -> v.put(name, f.evaluate(clock)));
                }
                for (Layer l : layers) {
                    double w = unit(l.weight.evaluate(clock));
                    if (l.fade > 0) w = clock.history(l, w, l.fade);
                    double t = l.clock.evaluate(clock);
                    if (l.loop) t = ((t % l.duration) + l.duration) % l.duration;
                    for (var channel : l.channels) {
                        var v = values.get(channel.bone);
                        double x =
                                channel.track == null
                                        ? channel.expression.evaluate(clock)
                                        : channel.track.sample(t);
                        double base = channel.name.startsWith("scale") ? 1 : 0;
                        double before = v.getOrDefault(channel.name, base);
                        v.put(channel.name, before + w * (x - (l.additive ? base : before)));
                    }
                }
                Map<String, Affine> matrices = new LinkedHashMap<>();
                List<Draw> draws = new ArrayList<>();
                Set<String> hidden = new HashSet<>();
                Map<Material, Surface> materials = new IdentityHashMap<>();
                for (var part : rig.parts()) {
                    String k = part.name();
                    Node n = nodes.get(k);
                    var v = values.get(k);
                    Vec3 scale = vector(v, "scale", 1);
                    boolean skip =
                            hidden.contains(part.parent())
                                    || n.visible.evaluate(clock) == 0
                                    || Math.min(scale.x(), Math.min(scale.y(), scale.z())) <= 0;
                    if (skip) hidden.add(k);
                    Affine local = part.rest();
                    if (!v.isEmpty() && !skip) {
                        Affine motion = Affine.scale(scale);
                        for (String key :
                                List.of("rotate.x", "rotate.y", "rotate.z", "rotate.axis")) {
                            Double angle = v.get(key);
                            if (angle != null)
                                motion =
                                        Affine.rotation(
                                                        switch (key) {
                                                            case "rotate.x" ->
                                                                    Direction.EAST.vector();
                                                            case "rotate.y" ->
                                                                    Direction.UP.vector();
                                                            case "rotate.z" ->
                                                                    Direction.SOUTH.vector();
                                                            default -> n.axis;
                                                        },
                                                        angle)
                                                .multiply(motion);
                        }
                        local =
                                local.multiply(Affine.translation(vector(v, "translate", 0)))
                                        .multiply(motion.around(part.pivot()));
                    }
                    if (!n.anchor.isEmpty())
                        local = PatJoints.local(n.anchor, jointInputs).multiply(local);
                    Affine world =
                            (part.parent() == null ? root : matrices.get(part.parent()))
                                    .multiply(local);
                    matrices.put(k, world);
                    if (skip) continue;
                    for (var s : n.shapes) {
                        if (s.visible.evaluate(clock) == 0
                                || s.material.visible.evaluate(clock) == 0) continue;
                        Surface mat = materials.computeIfAbsent(s.material, m -> m.sample(clock));
                        if ((mat.argb >>> 24) == 0) continue;
                        PatMesh mesh = s.mesh;
                        Kind kind = s.kind;
                        if (s.data instanceof PatDetails.Lod lod) {
                            double distance = clock.value("distance");
                            if (distance >= lod.far()) mesh = lod.low();
                            else if (distance >= lod.near()) mesh = lod.medium();
                        }
                        if (s.data instanceof PatDetails.Link link) {
                            double mask = clock.value("connections");
                            if (mask != Math.rint(mask) || mask < 0 || mask > 63)
                                throw new IllegalArgumentException("invalid connection mask");
                            mesh = link.variants().get((int) mask);
                        }
                        if (s.data instanceof PatDetails.Trace trace) {
                            kind = Kind.MESH;
                            mesh =
                                    traces.computeIfAbsent(s, ignored -> new PatTrace())
                                            .sample(trace, world, tick, clock.value("seed"));
                            if (mesh == null) continue;
                        }
                        double fill = 1;
                        List<Double> readings = List.of();
                        if (s.data instanceof PatDetails.Tank t) {
                            double cap = t.capacity().evaluate(clock);
                            fill =
                                    clock.history(
                                            t,
                                            cap > 0 ? unit(t.amount().evaluate(clock) / cap) : 0,
                                            t.smoothing());
                            if (fill <= 0) continue;
                        } else if (s.data instanceof PatDetails.Panel panel) {
                            var nums = new ArrayList<Double>();
                            for (var element : panel.elements()) {
                                double x =
                                        element.value() == null
                                                ? 0
                                                : element.value().evaluate(clock);
                                if (element.max() != null) {
                                    double max = element.max().evaluate(clock);
                                    x = max <= 0 ? 0 : unit(x / max);
                                }
                                nums.add(x);
                            }
                            readings = List.copyOf(nums);
                        }
                        draws.add(
                                new Draw(
                                        k,
                                        anchors.get(k),
                                        kind,
                                        mesh,
                                        s.model,
                                        s.input,
                                        s.context,
                                        world,
                                        mat,
                                        s.data,
                                        fill,
                                        readings));
                    }
                }
                return new Frame(Collections.unmodifiableMap(matrices), List.copyOf(draws));
            } finally {
                clock.release();
            }
        }

        private Vec3 vector(Map<String, Double> v, String prefix, double base) {
            return new Vec3(
                    v.getOrDefault(prefix + ".x", base),
                    v.getOrDefault(prefix + ".y", base),
                    v.getOrDefault(prefix + ".z", base));
        }
    }
}
