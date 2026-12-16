package pat;

import pat.PatAssets.Key;
import pat.PatScene.Surface;
import pat.PatTransform.*;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Shared file resolver for the software renderer and glTF exporter. */
final class PatStudio {
    record Piece(String name, PatMesh mesh, Surface surface) {}

    record Frame(Map<String, Affine> transforms, List<Piece> pieces) {}

    private final Map<Key, List<Piece>> models = new HashMap<>();
    final Map<Key, PatTexture> textures = new HashMap<>();
    final List<PatCollision.Box> collision = new ArrayList<>();
    final Map<String, Double> defaults;
    final PatMotion.Rig bones;
    final Path file;
    private final Path assets;
    private PatScene scene;
    private final PatPanelPreview panels = new PatPanelPreview();
    private PatRig rig;
    private PatVisual rigPlayer;
    private PatScene.Player player;
    private List<Piece> fixed;
    private final Map<Path, Long> times = new HashMap<>();

    PatStudio(Path input) throws IOException {
        this(input, Map.of());
    }

    PatStudio(Path input, Map<String, Double> initial) throws IOException {
        file = input.toAbsolutePath().normalize();
        Path ns = PatSource.defaultRoot(file);
        assets =
                ns.getParent() != null && ns.getParent().endsWith("assets") ? ns.getParent() : null;
        watch(file);
        if (file.toString().endsWith(".patm")) {
            fixed = geometry(file, true);
            defaults = Map.of();
            bones =
                    new PatMotion.Rig(
                            List.of(new PatMotion.Part("model", null, Affine.IDENTITY, Vec3.ZERO)));
        } else if (file.toString().endsWith(".patrig")) {
            try (var in = Files.newInputStream(file)) {
                rig = PatRig.read(in);
            }
            for (Key k : rig.models().values()) load(k);
            rigPlayer = PatApi.visual(rig);
            defaults = rig.inputs();
            bones = rig.rig();
        } else {
            try (var in = Files.newInputStream(file)) {
                scene = PatScene.read(in);
            }
            player = scene.player();
            for (Key k : scene.models()) load(k);
            defaults = scene.inputs();
            bones = scene.rig();
            collision.addAll(scene.collision());
        }
        frame(0, initial);
    }

    private void watch(Path p) throws IOException {
        times.put(p, Files.getLastModifiedTime(p).toMillis());
    }

    boolean changed() throws IOException {
        for (var e : times.entrySet())
            if (Files.getLastModifiedTime(e.getKey()).toMillis() != e.getValue()) return true;
        return false;
    }

    private Path resource(Key key, String folder, String extension) throws IOException {
        if (assets == null) return null;
        Path p = assets.resolve(key.namespace()).resolve(folder).resolve(key.path() + extension);
        for (Path c = p; !c.equals(assets); c = c.getParent())
            if (Files.isSymbolicLink(c)) throw new IOException("linked resource " + c);
        return Files.isRegularFile(p) ? p : null;
    }

    private void load(Key id) throws IOException {
        if (models.containsKey(id)) return;
        Path p = resource(id, "models", ".patm");
        if (p == null)
            throw new IOException(
                    "Preview requires assets/" + id.namespace() + "/models/" + id.path() + ".patm");
        models.put(id, geometry(p, false));
    }

    private void texture(Key id) throws IOException {
        if (id == null || textures.containsKey(id)) return;
        Path png = resource(id, "textures", ".png"), pat = resource(id, "textures", ".pat");
        if (pat == null) pat = resource(id, "pat", ".pat");
        if (png != null) {
            watch(png);
            textures.put(id, PatTexture.still(PatPng.read(png)));
        } else if (pat != null) {
            var expanded = PatSource.readMapped(pat, PatSource.defaultRoot(pat));
            for (Path p : expanded.dependencies()) watch(p);
            textures.put(id, PatCompiler.compileTexture(expanded.text()));
        } else {
            System.err.println("Unavailable texture " + id + " (using checkerboard)");
            textures.put(
                    id,
                    PatTexture.still(
                            new PatImage(
                                    2,
                                    2,
                                    new int[] {0xffff33cc, 0xff381335, 0xff381335, 0xffff33cc})));
        }
    }

    private static Vec3 vector(String[] a, int i) {
        return new Vec3(
                Double.parseDouble(a[i]),
                Double.parseDouble(a[i + 1]),
                Double.parseDouble(a[i + 2]));
    }

    private List<Piece> geometry(Path p, boolean collidable) throws IOException {
        var expanded = PatSource.readMapped(p, PatSource.defaultRoot(p));
        for (Path path : expanded.dependencies()) watch(path);
        String src = expanded.text();
        if (collidable) collision.addAll(PatCollision.compile(src).boxes());
        var lines = PatModel.lines(src);
        lines.getFirst().count(2);
        if (lines.getFirst().a()[1].equals("2")) lines = PatGeometry.flatten(lines);
        else PatModel.compileFlat(lines, null);
        Map<String, String> aliases = new HashMap<>();
        for (var l : lines) if (l.a()[0].equals("texture")) aliases.put("#" + l.a()[1], l.a()[2]);
        var groups = new LinkedHashMap<Surface, List<PatMesh.Face>>();
        PatMesh box = null;
        Affine transform = Affine.IDENTITY;
        Map<Direction, PatModel.Line> faces = new EnumMap<>(Direction.class);
        Map<Direction, Integer> glow = new EnumMap<>(Direction.class);
        int emission = 0;
        for (var l : lines) {
            String[] a = l.a();
            switch (a[0]) {
                case "element" -> {
                    Vec3 min = vector(a, 1);
                    box = PatMesh.box(min, vector(a, 4).subtract(min));
                    transform = Affine.IDENTITY;
                    faces.clear();
                    glow.clear();
                    emission = 0;
                }
                case "rotation" -> {
                    var axis =
                            switch (a[4]) {
                                case "x" -> Direction.EAST;
                                case "y" -> Direction.UP;
                                default -> Direction.SOUTH;
                            };
                    double angle = Double.parseDouble(a[5]);
                    transform = Affine.rotation(axis.vector(), angle);
                    if (Boolean.parseBoolean(a[6])) {
                        double factor = 1 / Math.cos(Math.toRadians(angle));
                        transform =
                                transform.multiply(
                                        Affine.scale(
                                                Vec3.ONE
                                                        .times(factor)
                                                        .add(axis.vector().times(1 - factor))));
                    }
                    transform = transform.around(vector(a, 1));
                }
                case "faces" -> {
                    for (Direction d : Direction.values()) faces.put(d, l);
                }
                case "face" -> faces.put(Direction.valueOf(a[1].toUpperCase(Locale.ROOT)), l);
                case "face_light", "face_emissive" ->
                        glow.put(
                                Direction.valueOf(a[1].toUpperCase(Locale.ROOT)),
                                a.length == 2 ? 15 : Integer.parseInt(a[2]));
                case "light", "emissive" -> emission = a.length == 1 ? 15 : Integer.parseInt(a[1]);
                case "end" -> {
                    for (var entry : faces.entrySet()) {
                        var dir = entry.getKey();
                        var f = box.faces().get(dir.ordinal()).transform(transform);
                        Vec3 min = box.faces().get(0).b(), max = box.faces().get(1).c();
                        double[] uv =
                                switch (dir) {
                                    case DOWN ->
                                            new double[] {
                                                min.x(), 16 - max.z(), max.x(), 16 - min.z()
                                            };
                                    case UP -> new double[] {min.x(), min.z(), max.x(), max.z()};
                                    case NORTH ->
                                            new double[] {
                                                16 - max.x(),
                                                16 - max.y(),
                                                16 - min.x(),
                                                16 - min.y()
                                            };
                                    case SOUTH ->
                                            new double[] {
                                                min.x(), 16 - max.y(), max.x(), 16 - min.y()
                                            };
                                    case WEST ->
                                            new double[] {
                                                min.z(), 16 - max.y(), max.z(), 16 - min.y()
                                            };
                                    case EAST ->
                                            new double[] {
                                                16 - max.z(),
                                                16 - max.y(),
                                                16 - min.z(),
                                                16 - min.y()
                                            };
                                };
                        f =
                                new PatMesh.Face(
                                        f.a(),
                                        f.b(),
                                        f.c(),
                                        f.d(),
                                        uv[0] / 16,
                                        uv[1] / 16,
                                        uv[2] / 16,
                                        uv[3] / 16,
                                        0);
                        String[] args = entry.getValue().a();
                        int j = args[0].equals("face") ? 3 : 2;
                        String id = args[j - 1];
                        Set<String> seen = new HashSet<>();
                        while (id != null && id.startsWith("#") && seen.add(id))
                            id = aliases.get(id);
                        if (id == null || id.startsWith("#"))
                            throw l.error("unresolved preview texture alias");
                        Key key = PatSceneParser.id(id);
                        texture(key);
                        if (args.length >= j + 4)
                            f =
                                    new PatMesh.Face(
                                            f.a(),
                                            f.b(),
                                            f.c(),
                                            f.d(),
                                            Double.parseDouble(args[j]) / 16,
                                            Double.parseDouble(args[j + 1]) / 16,
                                            Double.parseDouble(args[j + 2]) / 16,
                                            Double.parseDouble(args[j + 3]) / 16,
                                            args.length == j + 5
                                                    ? Integer.parseInt(args[j + 4]) / 90
                                                    : 0);
                        var mat = new Surface(key, -1, glow.getOrDefault(dir, emission), 0, 0, 0);
                        groups.computeIfAbsent(mat, k -> new ArrayList<>()).add(f);
                    }
                }
            }
        }
        if (groups.isEmpty()) throw new IOException("No local PATM elements in " + p);
        return groups.entrySet().stream()
                .map(e -> new Piece("model", new PatMesh(e.getValue()), e.getKey()))
                .toList();
    }

    Frame frame(double tick, Map<String, Double> inputs) throws IOException {
        if (fixed != null) return new Frame(Map.of("model", Affine.IDENTITY), fixed);
        var pieces = new ArrayList<Piece>();
        if (rig != null) {
            for (var key : inputs.keySet())
                if (!defaults.containsKey(key))
                    throw new IllegalArgumentException("Unknown rig input: " + key);
            defaults.forEach((k, v) -> rigPlayer.set(k, inputs.getOrDefault(k, v)));
            var result = rigPlayer.frame(Affine.IDENTITY, tick);
            var transforms = new LinkedHashMap<String, Affine>();
            for (var part : bones.parts()) {
                String name = part.name();
                var style = result.parts().get(name);
                transforms.put(name, style == null ? Affine.IDENTITY : style.transform());
                if (style == null || rig.slots().containsKey(name)) continue;
                for (var piece : models.get(rig.models().get(name))) {
                    var m = piece.surface();
                    pieces.add(
                            new Piece(
                                    name,
                                    piece.mesh(),
                                    new Surface(
                                            m.texture(),
                                            0xff000000 | style.rgb(),
                                            Math.max(m.emission(), style.emission()),
                                            0,
                                            0,
                                            0)));
                }
            }
            return new Frame(transforms, pieces);
        }
        var v = new PatVisual();
        inputs.forEach(v::set);
        if (defaults.containsKey("connections")) {
            double bits = inputs.getOrDefault("connections", defaults.get("connections"));
            if (bits != Math.rint(bits))
                throw new IllegalArgumentException("connections must be an integer");
            v.connections((int) bits);
        }

        var frame = player.sample(v, tick);
        long panelBudget = 4194304;
        int particleBudget = 128;
        for (var draw : frame.draws()) {
            var s = draw.surface();
            texture(s.texture());
            if (draw.data() instanceof PatDetails.Panel panel) {
                panelBudget -=
                        (long) Math.min(512, panel.pixelsX()) * Math.min(512, panel.pixelsY());
                if (panelBudget < 0) throw new IOException("preview panel pixel limit");
                for (var e : panel.elements())
                    if (e.type().equals("image")) texture(PatSceneParser.id(e.label()));
                String key = draw.bone() + ".page";
                pieces.add(
                        panels.draw(
                                draw,
                                panel,
                                inputs.getOrDefault(key, defaults.getOrDefault(key, 0.)).intValue(),
                                tick,
                                textures));
            }
            if (draw.data() instanceof PatDetails.Emitter fx && fx.rate() > 0) {
                double interval = 20 / fx.rate();
                long index = (long) Math.floor(tick / interval);
                for (int i = 0; particleBudget > 0 && index - i >= 0; i++) {
                    double age = tick - (index - i) * interval;
                    if (age >= fx.lifetime()) break;
                    var rng = new SplittableRandom((index - i) * 31 + draw.bone().hashCode());
                    Vec3 jitter =
                            new Vec3(rng.nextGaussian(), rng.nextGaussian(), rng.nextGaussian())
                                    .times(fx.spread());
                    var size =
                            Vec3.ONE.times(
                                    Math.max(
                                            .01,
                                            fx.start()
                                                    + (fx.end() - fx.start())
                                                            * age
                                                            / fx.lifetime()));
                    var p = fx.velocity().add(jitter).times(16 * age).subtract(size.times(.5));
                    pieces.add(new Piece(draw.bone(), PatMesh.box(p, size), s));
                    particleBudget--;
                }
            }
            if (draw.mesh() != null) pieces.add(new Piece(draw.bone(), draw.mesh(), s));
            if (draw.model() != null)
                for (var p : models.get(draw.model()))
                    pieces.add(
                            new Piece(
                                    draw.bone(),
                                    p.mesh,
                                    new Surface(
                                            p.surface.texture(),
                                            s.argb(),
                                            Math.max(s.emission(), p.surface.emission()),
                                            s.u(),
                                            s.v(),
                                            s.angle())));
            if (draw.data() instanceof PatDetails.Tank t) {
                var min = t.volume().faces().get(0).b();
                var max = t.volume().faces().get(1).c();
                var dir = t.fill().vector();
                var delta = max.subtract(min).times(1 - draw.fill());
                var diff = new Vec3(delta.x() * dir.x(), delta.y() * dir.y(), delta.z() * dir.z());
                if (dir.x() + dir.y() + dir.z() > 0) max = max.subtract(diff);
                else min = min.subtract(diff);
                pieces.add(new Piece(draw.bone(), PatMesh.box(min, max.subtract(min)), s));
            }
        }
        if (scene.equipment()) {
            var pose = new LinkedHashMap<String, Affine>();
            frame.bones()
                    .forEach(
                            (key, m) ->
                                    pose.put(
                                            key,
                                            PatJoints.mannequin(
                                                            scene.anchor(key),
                                                            v.value(
                                                                            "slim",
                                                                            defaults.getOrDefault(
                                                                                    "slim", 0.))
                                                                    != 0)
                                                    .multiply(m)));
            return new Frame(pose, pieces);
        }
        return new Frame(frame.bones(), pieces);
    }
}
