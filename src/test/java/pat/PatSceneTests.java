package pat;

import pat.PatTransform.*;

import java.nio.*;
import java.nio.file.*;
import java.util.*;

public final class PatSceneTests {
    private static int checks;

    private static void check(boolean ok, String message) {
        checks++;
        if (!ok) throw new AssertionError(message);
    }

    private static void near(double a, double b) {
        check(Math.abs(a - b) < 1e-6, a + " != " + b);
    }

    private static void reject(Runnable r) {
        try {
            r.run();
            throw new AssertionError("expected rejection");
        } catch (IllegalArgumentException ex) {
            check(ex.getMessage() != null, "missing diagnostic");
        }
    }

    private static void formulas() {
        var c = new PatFormula.Clock();
        var visual =
                new PatVisual()
                        .set("rpm", 60)
                        .set("pose", Direction.SOUTH)
                        .set("vec", new Vec3(1, 2, -3))
                        .color("color", 0xffaabbcc)
                        .set("flag", true);
        c.begin(visual, 0);
        near(new PatFormula("vec.y * 3 + pose.south + flag").evaluate(c), 8);
        near(new PatFormula("color == #aabbcc && !false").evaluate(c), 1);
        near(new PatFormula("pow(2,3) + sqrt(4) + abs(-2) + sin(pi/2) + cos(0)").evaluate(c), 14);
        near(
                new PatFormula("clamp(7,1,3)+mod(-2,3)+smoothstep(0,1,.5)+lerp(2,4,.5)")
                        .evaluate(c),
                7.5);
        near(new PatFormula("1 / 0 + 1").evaluate(c), 1);
        near(new PatFormula("mix(#000000,#ffffff,0.5)").evaluate(c), 0xff808080L);
        var phase = new PatFormula("integral(rpm / 60 * 360)");
        near(phase.evaluate(c), 0);
        c.begin(visual, 10);
        near(phase.evaluate(c), 180);
        near(phase.evaluate(c), 180);
        c.begin(visual.set("rpm", 0), 20);
        near(phase.evaluate(c), 270);
        c.begin(visual, 200);
        near(phase.evaluate(c), 270);
        c.begin(visual.set("rpm", -60), 210);
        near(phase.evaluate(c), 180);
        c.begin(visual, 210.5);
        near(phase.evaluate(c), 171);
        c.begin(visual, 1);
        near(phase.evaluate(c), 0);
        var other = new PatFormula.Clock();
        other.begin(visual, 100);
        near(phase.evaluate(other), 0);
        for (String bad :
                List.of(
                        "sin()",
                        "pow(1)",
                        "bad(1,2,3)",
                        "1 foo",
                        "-".repeat(100) + "2",
                        "1+".repeat(200) + "1")) reject(() -> new PatFormula(bad));
    }

    private static void layers() {
        String s =
                """
                pate 1
                input speed 1
                let spin integral(speed * 90)
                bone body root
                    pivot 0 300 0
                    rotate y spin
                end
                template original
                extends original
                bone head body
                    pivot 1 0 0
                    box -1.5 0 -1 3 2 2
                        color #12345678
                    end
                end
                item_slot held head
                    position 1 0 0
                    visible active
                    input held
                end
                animation lift
                    duration 20
                    loop true
                    bone head
                        translate y
                        key 0 0 linear
                        key 20 10 smooth
                    end
                end
                layer lift
                    animation lift
                    mask head
                    weight 0.5
                end
                layer additional
                    mode additive
                    bone head
                    translate y 1
                end
                """;
        var scene = PatScene.parse(s);
        // Repeat an identical local pose while the parent rotates, then restore the parent.
        var linked = PatScene.parse("""
                pate 1
                input angle 0
                bone parent root
                    rotate y angle
                end
                bone child parent
                    translate x 2
                    box 0 0 0 1 1 1
                    end
                end
                """).player();
        var values = new PatVisual();
        near(linked.sample(values, 0).bones().get("child").m03(), 2);
        near(linked.sample(values.set("angle", 90), 1).bones().get("child").m23(), -2);
        near(linked.sample(values.set("angle", 0), 2).bones().get("child").m03(), 2);
        var random = new Random(4217);
        for (int i = 0; i < 256; i++) {
            Vec3 pivot = new Vec3(random.nextDouble(), random.nextDouble(), random.nextDouble()).times(64);
            Affine motion = Affine.translation(pivot.times(-0.2))
                    .multiply(Affine.rotation(new Vec3(1, 3, 5), random.nextDouble() * 360))
                    .multiply(Affine.scale(new Vec3(1.2, 0.3, 2)));
            Affine reference = Affine.translation(pivot).multiply(motion).multiply(Affine.translation(pivot.times(-1)));
            Vec3 delta = motion.around(pivot).point(Vec3.ONE).subtract(reference.point(Vec3.ONE));
            check(delta.dot(delta) < 1e-20, "pivot composition");
        }
        var first = scene.player();
        var second = scene.player();
        var v = new PatVisual().set("active", false);
        var a = first.sample(v, 0);
        check(a.draws().size() == 1, "hidden item");
        check(a.draws().getFirst().surface().argb() == 0x78123456, "RGBA");
        var b = first.sample(v.set("active", true), 10);
        check(b.draws().size() == 2, "visible item");
        check(b.draws().getFirst().mesh() == a.draws().getFirst().mesh(), "shared baked mesh");
        near(b.bones().get("head").m13(), 303.5);
        var frame = first.sample(v, 20);
        near(frame.bones().get("held").m23(), -2);
        near(frame.bones().get("held").m13(), 301);
        near(second.sample(v, 20).bones().get("held").m23(), 0);
        for (String bad : List.of("bone body head", "bone body missing"))
            reject(() -> PatScene.parse(s.replace("bone body root", bad)));
        reject(() -> PatScene.parse(s.replace("key 20", "key 0")));
        reject(() -> PatScene.parse(s.replace("#12345678", "#fff")));
        reject(() -> PatScene.parse(s.replace("mask head", "mask wrong")));
        reject(() -> PatScene.parse(s.replace("input held", "input held\n context wrong")));
        reject(() -> PatScene.parse("pate 1\nbone foo root\n"));
        reject(() -> PatScene.parse("pate 1\ncylinder tank\n segments 99999\nend"));
    }

    private static void connections() {
        var src =
                new StringBuilder(
                        "connected 1\ncenter model test:core\nstraight model test:span\n");
        for (var d : Direction.values())
            src.append("arm " + d.name().toLowerCase(Locale.ROOT) + " test:arm\n");
        var player = PatScene.parse(src + "socket north test:plug\n").player();
        var types = EnumSet.noneOf(PatConnections.Type.class);
        for (int mask = 0; mask < 64; mask++) {
            var type = PatConnections.classify(mask);
            types.add(type);
            var frame =
                    player.sample(
                            new PatVisual().connections(mask).set("machine.north", true), mask);
            boolean span = type == PatConnections.Type.STRAIGHT;
            check(
                    frame.draws().size() == (span ? 1 : Integer.bitCount(mask) + 1),
                    "wrong count for " + mask);
            for (var d : frame.draws()) {
                var dir = Direction.fromCardinal(d.matrix().vector(Direction.UP.vector()));
                if (d.bone().equals("core")) continue;
                check((mask & (1 << dir.ordinal())) != 0, "incorrect orientation");
                if (!span && dir == Direction.NORTH)
                    check(d.model().path().equals("plug"), "machine socket");
            }
        }
        check(types.size() == 9, "all topology types");
        reject(() -> new PatVisual().connections(64));
        var b = new PatStructure().setMaterial("wall", "steel");
        for (int x = -1; x <= 1; x++)
            for (int y = -1; y <= 1; y++)
                for (int z = -1; z <= 1; z++)
                    b.add(x, y, z, x == 0 && y == 0 && z == 0 ? "heater" : "wall");
        var layout = b.build();
        check(
                layout.cells().stream().filter(PatStructure.Cell::exterior).count() == 26,
                "exterior");
        check(layout.cells().stream().filter(PatStructure.Cell::corner).count() == 8, "corners");
        check(layout.cells().stream().filter(c -> c.seams() != 0).count() == 7, "material joins");
        check(
                layout.decorate(PatStructure.rules("when adjacent heater\n model f:vent\nend"))
                                .size()
                        == 6,
                "adjacent");
        check(layout.bounds().maxExclusive().x() == 2, "bounds");
        reject(() -> b.add(0, 0, 0, "wall"));
    }

    private static void primitives() {
        for (var op : PatSceneParser.PRIMITIVES) {
            String props =
                    switch (op) {
                        case "mesh" -> "vertex 0 0 0\nvertex 0 1 0\nvertex 1 1 0\nface 0 1 2";
                        case "lathe", "extrude" -> "point 0 0\npoint 1 0\npoint 1 1\naxis z";
                        case "box" -> "size 1 2 3";
                        case "plane" -> "size 1 2 0";
                        default -> "segments 8\nfrom 1 2 3\nto 4 5 6\nradius 3";
                    };
            var model = PatScene.parse("pate 1\n" + op + " sample\n" + props + "\nend");
            check(
                    !model.player()
                            .sample(new PatVisual(), 1)
                            .draws()
                            .getFirst()
                            .mesh()
                            .faces()
                            .isEmpty(),
                    op);
        }
    }

    private static void examples(Path dir) throws Exception {
        Path root = Path.of("examples");
        var result = PatValidator.validate(List.of(root));
        check(result.ok(), result.toString());
        var base = root.resolve("assets/workshop");
        for (String file :
                List.of(
                        "models/block/base.patm",
                        "rigs/lift.patrig",
                        "visuals/walker.pate",
                        "visuals/drive.pate",
                        "visuals/tank.pate",
                        "visuals/jetpack.pate",
                        "visuals/flower.pate",
                        "visuals/link.pate")) {
            Path input = base.resolve(file);
            var studio = new PatStudio(input);
            check(!studio.frame(5, Map.of()).pieces().isEmpty(), file);
            Path glb = dir.resolve("scene.glb");
            PatGltf.write(studio, glb, "glb", Map.of(), 0, 20);
            var data = ByteBuffer.wrap(Files.readAllBytes(glb)).order(ByteOrder.LITTLE_ENDIAN);
            check(
                    data.getInt() == 0x46546c67
                            && data.getInt() == 2
                            && data.getInt() == data.capacity(),
                    "GLB header");
        }
        var tank = PatScene.parse(Files.readString(base.resolve("visuals/tank.pate"))).player();
        var v = new PatVisual();
        near(tank.sample(v, 0).draws().getFirst().fill(), .75);
        double level = tank.sample(v.set("stored", 250), 1).draws().getFirst().fill();
        check(level > .25 && level < .75, "smooth fluid");
        near(tank.sample(v, 15).draws().getLast().readings().getLast(), .25);
        var png = dir.resolve("view.png");
        PatPreview.run(
                new String[] {
                    "render",
                    base.resolve("visuals/drive.pate").toString(),
                    "--output",
                    png.toString(),
                    "--tick",
                    "10"
                });
        check(
                Arrays.stream(PatPng.read(png).copyPixels()).distinct().count() > 10,
                "nonblank preview");
        var bad = Files.createDirectories(dir.resolve("assets/test/visuals")).resolve("bad.pate");
        Files.writeString(bad, "pate 1\npart sample\nvisible sin()\nend");
        var report = PatValidator.validate(List.of(dir));
        check(!report.ok() && report.errors().getFirst().contains("line 3"), "line diagnostic");
    }

    public static void main(String[] args) throws Exception {
        formulas();
        layers();
        connections();
        primitives();
        var dir = Files.createTempDirectory("pat-studio-");
        try {
            examples(dir);
        } finally {
            try (var paths = Files.walk(dir)) {
                for (var p : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
            }
        }
        System.out.println(
                "PASS: "
                        + checks
                        + " scene assertions (formulas, layers, geometry, masks, structure, Studio,"
                        + " GLB)");
    }
}
