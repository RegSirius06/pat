package pat;

import pat.PatTransform.*;

import java.nio.file.*;
import java.util.*;

public final class PatIntegrationTests {
    private static int tests;

    private static void check(boolean condition, String msg) {
        if (!condition) throw new AssertionError(msg);
        tests++;
    }

    private static String point(Vec3 p) {
        return Math.round(p.x() * 1e6)
                + ","
                + Math.round(p.y() * 1e6)
                + ","
                + Math.round(p.z() * 1e6);
    }

    private static void connectors() {
        for (int n : new int[] {8, 16, 24, 32}) {
            var scene = PatScene.parse("connected 2\nsegments " + n + "\nradius 1.5").player();
            for (int mask = 0; mask < 64; mask++) {
                var frame = scene.sample(new PatVisual().connections(mask), mask);
                var mesh = frame.draws().getFirst().mesh();
                var edges = new HashMap<String, Integer>();
                var ports = new EnumMap<Direction, Integer>(Direction.class);
                for (var face : mesh.faces())
                    for (int i = 0; i < 4; i++) {
                        Vec3 p = face.point(i), q = face.point((i + 1) % 4);
                        String a = point(p), b = point(q);
                        if (a.equals(b)) continue;
                        for (var d : Direction.values()) {
                            var c = new Vec3(8, 8, 8);
                            if (Math.abs(p.subtract(c).dot(d.vector()) - 8) < 1e-7
                                    && Math.abs(q.subtract(c).dot(d.vector()) - 8) < 1e-7)
                                ports.merge(d, 1, Integer::sum);
                        }
                        edges.merge(
                                a.compareTo(b) < 0 ? a + " " + b : b + " " + a, 1, Integer::sum);
                    }
                long open = edges.values().stream().filter(x -> x == 1).count();
                check(
                        open == Integer.bitCount(mask) * n && Collections.max(edges.values()) <= 2,
                        "seam " + mask + " " + n + " " + open);
                for (var d : Direction.values())
                    check(
                            ports.getOrDefault(d, 0) == ((mask & (1 << d.ordinal())) == 0 ? 0 : n),
                            "port " + mask + " " + d);
            }
        }
    }

    private static Path examples = Path.of("examples/assets/workshop/visuals");

    private static PatScene read(String name) throws Exception {
        return PatScene.parse(Files.readString(examples.resolve(name + ".pate")));
    }

    private static void traces() throws Exception {
        var scene = read("plasma");
        var a = scene.player();
        var v = new PatVisual();
        var f = a.sample(v, 0);
        check(
                f.draws().stream().filter(d -> d.data() instanceof PatDetails.Trace).count() == 2,
                "beam and arc");
        var first = a.sample(v, 1);
        check(first.draws().getLast().bone().equals("spark"), "trail appears");
        check(
                a.sample(v, 1)
                        .draws()
                        .getLast()
                        .mesh()
                        .faces()
                        .equals(first.draws().getLast().mesh().faces()),
                "repeat frame");
        check(scene.player().sample(v, 2).draws().size() == f.draws().size(), "independent trail");
        check(a.sample(v, 0).draws().size() == f.draws().size(), "rewind");
        check(a.sample(v.set("active", false), 3).draws().size() == 3, "disabled");
    }

    private static void rigs() throws Exception {
        var path = Path.of("examples/assets/factory/rigs/turntable.patrig");
        var studio = new PatStudio(path, Map.of("rpm", 60.));
        var frame = studio.frame(5, Map.of("rpm", 60.));
        check(Math.abs(frame.transforms().get("product").m23() - 5) < 1e-8, "Studio angle");
        check(studio.frame(6, Map.of("broken", 1.)).pieces().isEmpty(), "Studio visibility");
        var player = PatApi.visual(PatRig.parse(Files.readString(path)));
        player.frame(Affine.IDENTITY, 20);
        check(
                player.frame(Affine.IDENTITY, 1).values().get("degrees") == 0,
                "rig game clock rewind");
        player.animation().speed(-1, 1);
        check(player.frame(Affine.IDENTITY, 2).values().get("degrees") < 0, "intentional reverse");
    }

    private static void visualEffects() throws Exception {
        var coil = read("coil").player();
        var v = new PatVisual();
        int[] expected = {800, 200, 50};
        for (int i = 0; i < 3; i++) {
            var draw = coil.sample(v.set("distance", i * 24), 0).draws().getFirst();
            check(draw.mesh().faces().size() == expected[i], "automatic LOD " + i);
            check(draw.surface().texture().path().equals("block/hot"), "overheat");
            check(Math.abs(draw.surface().map(.5, .25, 1, 0).u() - .57) < 1e-9, "UV deformation");
        }
        check(
                coil.sample(v.set("heat", 0), 0)
                        .draws()
                        .getFirst()
                        .surface()
                        .texture()
                        .path()
                        .equals("block/steel"),
                "cool");
        var grove = read("grove").player();
        var grown = grove.sample(v, 0);
        check(grown.draws().size() == 67, "tree topology");
        check(!grown.bones().equals(grove.sample(v.set("seed", 22), 0).bones()), "seed variation");
        check(grove.sample(v.set("growth", 0), 0).draws().isEmpty(), "dormant");
        check(grove.sample(v.set("growth", .25), 0).draws().size() == 1, "trunk first");
        var debris = read("debris").player();
        var whole = debris.sample(v.set("damage", 0), 0);
        var bounds = whole.meshBounds().orElseThrow();
        check(
                whole.draws().size() == 64
                        && bounds.min().equals(Vec3.ZERO)
                        && bounds.max().equals(Vec3.ONE.times(16)),
                "intact");
        check(debris.sample(v.set("damage", 1), 0).draws().isEmpty(), "broken");
        check(debris.sample(v.set("damage", 0), 0).bones().equals(whole.bones()), "reversible");
        for (String invalid :
                List.of(
                        "connected 2\nsegments 12",
                        "connected 2\nradius 9",
                        "pate 1\nlod 4 2",
                        "pate 1\nemitter fx\n particle arc\n target 0 0 0\nend",
                        "pate 1\nmaterial m\nend\nplant x 0 0 0 6 4 1 1 m m",
                        "pate 1\nmaterial m\nend\nfracture x 0 0 0 1 1 1 m 9")) {
            try {
                PatScene.parse(invalid);
                throw new AssertionError("invalid accepted: " + invalid);
            } catch (IllegalArgumentException expectedFailure) {
                tests++;
            }
        }
    }

    private static void equipment() throws Exception {
        var player = read("exosuit").player();
        var v = new PatVisual().set("right_elbow", 90).set("right_wrist", 0).set("right_knee", 90);
        var frame = player.sample(v, 0);
        check(frame.draws().size() == 19, "all shell parts");
        var hand = frame.bones().get("right_glove").point(Vec3.ZERO);
        check(Math.abs(hand.y() - 6) < 1e-8 && Math.abs(hand.z() + 4) < 1e-8, "hand follows elbow");
        var foot = frame.bones().get("right_boot").point(Vec3.ZERO);
        check(Math.abs(foot.y() - 6) < 1e-8 && Math.abs(foot.z() - 6) < 1e-8, "foot follows knee");
        var next = player.sample(v.set("right_elbow", 0), 1);
        check(
                next.bones().get("left_glove").equals(frame.bones().get("left_glove")),
                "independent arms");
        var auto = player.sample(new PatVisual().set("attack_progress", .5), 2);
        check(auto.bones().get("right_glove").m23() < -3, "automatic flex");
    }

    private static int pieces(PatStructure.Layout layout, String type) {
        return layout.decorate(PatStructure.rules("when " + type + "\nmodel f:m\nend")).size();
    }

    private static void structures() throws Exception {
        var builder = new PatStructure();
        for (int i = 0; i < 27; i++)
            if (i != 13 && i != 4) builder.add(i % 3, i / 3 % 3, i / 9, "wall");
        check(pieces(builder.build(), "lining") == 0, "open cavity");
        var hollow = builder.add(1, 1, 0, "wall").build();
        check(pieces(hollow, "skin") == 54, "only external surfaces");
        check(pieces(hollow, "lining") == 6, "sealed cavity");
        check(pieces(hollow, "rim") == 36, "external edges");
        check(pieces(hollow, "vertex") == 8, "external corners");
        check(
                pieces(
                                new PatStructure()
                                        .add(0, 0, 0, "iron")
                                        .add(0, 0, 1, "brass")
                                        .build(),
                                "joint")
                        == 1,
                "single seam");
        var auto = read("assembly").player();
        var v = new PatVisual();
        check(auto.sample(v, 0).draws().size() == 42 + 32 + 8, "3x3x2 template");
        check(auto.sample(v.structure(hollow), 1).draws().size() == 98, "custom layout");
        check(auto.sample(v.set("progress", 0), 2).draws().isEmpty(), "disassembly");
        check(
                auto.sample(
                                        v.set("progress", 1)
                                                .structure(
                                                        new PatStructure()
                                                                .add(0, 0, 0, "case")
                                                                .build()),
                                        3)
                                .draws()
                                .size()
                        == 26,
                "live rebuild");
    }

    private static void panels() throws Exception {
        var panel = new PatStudio(examples.resolve("monitor.pate"));
        var sample = panel.frame(4, Map.of()).pieces().getFirst();
        var key = sample.surface().texture();
        var page0 = panel.textures.get(key).frame(0);
        panel.frame(4, Map.of("front.page", 1.));
        check(
                !Arrays.equals(page0.copyPixels(), panel.textures.get(key).frame(0).copyPixels()),
                "page changes");
        var fx = new PatStudio(examples.resolve("exhaust.patfx"));
        check(fx.frame(40, Map.of()).pieces().size() == 24, "preview emission rate");
        check(fx.frame(40, Map.of("active", 0.)).pieces().isEmpty(), "disabled emitter");
        var plasma = read("plasma").player();
        check(
                plasma.sample(new PatVisual(), 0).draws().getLast().mesh().faces().size() == 6,
                "continuous beam");
    }

    public static void main(String[] args) throws Exception {
        connectors();
        traces();
        rigs();
        visualEffects();
        equipment();
        structures();
        panels();
        System.out.println("PASS: " + tests + " PAT integration checks");
    }
}
