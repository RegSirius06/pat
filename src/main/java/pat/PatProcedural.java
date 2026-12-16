package pat;

import static java.lang.Math.*;

import pat.PatScene.*;
import pat.PatTransform.*;

import java.util.*;

/** Expand once at load time. Generated parts use the ordinary bone and material pipeline. */
final class PatProcedural {
    private PatProcedural() {}

    private static final PatFormula ONE = PatSceneParser.ONE;

    private static Node node(
            String name,
            String parent,
            Vec3 p,
            Vec3 pivot,
            Map<String, PatFormula> motion,
            PatMesh mesh,
            Material material) {
        var shape = new Shape(Kind.MESH, mesh, null, null, "", material, ONE, null);
        return new Node(
                new PatMotion.Part(name, parent, Affine.translation(p), pivot),
                "",
                motion,
                Direction.UP.vector(),
                ONE,
                List.of(shape));
    }

    static List<Node> plant(
            String name,
            Vec3 base,
            int levels,
            int forks,
            double length,
            double radius,
            Material stem,
            Material leaf) {
        if (levels < 1 || levels > 6 || forks < 1 || forks > 4 || length <= 0 || radius <= 0)
            throw new IllegalArgumentException("invalid plant dimensions");
        var out = new ArrayList<Node>();
        branch(out, name, null, base, 0, levels, forks, length, radius, 0, stem, leaf);
        return out;
    }

    private static void branch(
            List<Node> out,
            String name,
            String parent,
            Vec3 p,
            int layer,
            int levels,
            int forks,
            double length,
            double radius,
            int sibling,
            Material stem,
            Material leaf) {
        if (out.size() >= 512) throw new IllegalArgumentException("plant exceeds 512 nodes");
        int index = out.size();
        var motion = new HashMap<String, PatFormula>();
        String noise = "noise(" + index + ",seed)";
        var grow = new PatFormula("clamp(growth*" + levels + "-" + layer + ",0,1)");
        for (String axis : List.of("x", "y", "z")) motion.put("scale." + axis, grow);
        motion.put(
                "rotate.y",
                new PatFormula((sibling * 360.0 / forks + layer * 71) + "+35*" + noise));
        motion.put(
                "rotate.x",
                new PatFormula(
                        (layer == 0 ? "0" : "28+11*" + noise)
                                + "+wind*5*sin(time*2+seed+"
                                + index
                                + ")"));
        PatMesh trunk =
                PatMesh.primitive(
                        "frustum",
                        Vec3.ZERO,
                        Direction.UP.vector(),
                        radius,
                        length,
                        radius * .68,
                        6,
                        360,
                        List.of(),
                        List.of(),
                        true);
        out.add(node(name, parent, p, Vec3.ZERO, Map.copyOf(motion), trunk, stem));
        var tip = new Vec3(0, length, 0);
        if (layer + 1 == levels) {
            double size = length * .48;
            var crown =
                    PatMesh.primitive(
                            "sphere",
                            Vec3.ZERO,
                            Direction.UP.vector(),
                            size,
                            1,
                            0,
                            8,
                            360,
                            List.of(),
                            List.of(),
                            true);
            out.add(node(name + "_leaf", name, tip, Vec3.ZERO, Map.of(), crown, leaf));
        } else
            for (int i = 0; i < forks; i++)
                branch(
                        out,
                        name + "_" + i,
                        name,
                        tip,
                        layer + 1,
                        levels,
                        forks,
                        length * .72,
                        radius * .65,
                        i,
                        stem,
                        leaf);
    }

    static List<Node> fracture(String name, Vec3 base, Vec3 size, int n, Material mat) {
        if (n < 1 || n > 8 || min(size.x(), min(size.y(), size.z())) <= 0)
            throw new IllegalArgumentException(
                    "fracture requires positive size and 1..8 subdivisions");
        var out = new ArrayList<Node>();
        var unit = size.times(1.0 / n);
        var mesh = PatMesh.box(Vec3.ZERO, unit);
        for (int i = 0; i < n * n * n; i++) {
            var at = new Vec3(unit.x() * (i % n), unit.y() * ((i / n) % n), unit.z() * (i / n / n));
            String t = "clamp(damage*1.4-0.2*(1+noise(" + i + ",seed)),0,1)";
            var motion = new HashMap<String, PatFormula>();
            motion.put("translate.x", new PatFormula("noise(" + (i + 1000) + ",seed)*9*" + t));
            motion.put("translate.z", new PatFormula("noise(" + (i + 2000) + ",seed)*9*" + t));
            motion.put("translate.y", new PatFormula(t + "*(12-24*" + t + ")"));
            motion.put("rotate.x", new PatFormula("noise(" + (i + 3000) + ",seed)*270*" + t));
            motion.put("rotate.z", new PatFormula("noise(" + (i + 4000) + ",seed)*180*" + t));
            var scale = new PatFormula("1-" + t + "*" + t);
            for (String a : List.of("x", "y", "z")) motion.put("scale." + a, scale);
            out.add(
                    node(
                            name + "_" + i,
                            null,
                            base.add(at),
                            unit.times(.5),
                            Map.copyOf(motion),
                            mesh,
                            mat));
        }
        return out;
    }
}
