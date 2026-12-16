package pat;

import pat.PatScene.*;
import pat.PatStructure.*;
import pat.PatTransform.*;

import java.util.*;

/** A standalone structure scene with an example layout and replaceable, immutable live layouts. */
record PatSkin(List<Rule> rules) {
    static PatScene parse(List<String[]> lines) {
        var builder = new PatStructure();
        var text = new StringBuilder();
        int cells = 0;
        for (var a : lines) {
            if (a[0].equals("material") && a.length == 3) builder.setMaterial(a[1], a[2]);
            else if (a[0].equals("cell") && a.length == 5) {
                if (++cells > 4096) throw new IllegalArgumentException("too many cells");
                builder.add(
                        Integer.parseInt(a[1]),
                        Integer.parseInt(a[2]),
                        Integer.parseInt(a[3]),
                        a[4]);
            } else if (a[0].equals("fill") && a.length == 8) {
                int x = Integer.parseInt(a[1]),
                        y = Integer.parseInt(a[2]),
                        z = Integer.parseInt(a[3]);
                int dx = Integer.parseInt(a[4]),
                        dy = Integer.parseInt(a[5]),
                        dz = Integer.parseInt(a[6]);
                if (Math.min(dx, Math.min(dy, dz)) < 1
                        || Math.max(dx, Math.max(dy, dz)) > 4096
                        || (long) dx * dy * dz + cells > 4096)
                    throw new IllegalArgumentException("invalid fill dimensions");
                cells += dx * dy * dz;
                for (int i = 0; i < dx; i++)
                    for (int j = 0; j < dy; j++)
                        for (int k = 0; k < dz; k++) builder.add(x + i, y + j, z + k, a[7]);
            } else text.append(String.join(" ", a)).append('\n');
        }
        return new PatSkin(PatStructure.rules(text.toString())).scene(builder.build(), true);
    }

    PatScene scene(Layout layout, boolean live) {
        var parts = new LinkedHashMap<String, Node>();
        var plan = layout.decorate(rules);
        var one = PatSceneParser.ONE;
        var zero = PatSceneParser.ZERO;
        var mat =
                new Material(
                        null,
                        new PatFormula("#ffffff"),
                        one,
                        zero,
                        zero,
                        zero,
                        zero,
                        one,
                        one,
                        one,
                        zero,
                        zero,
                        null,
                        zero);
        var center = new Vec3(8, 8, 8);
        for (var piece : plan) {
            var shape = new Shape(Kind.MODEL, null, piece.model(), null, "", mat, one, null);
            String name = "trim_" + piece.order();
            var scale =
                    new PatFormula(
                            "smoothstep(0,3,progress*"
                                    + (plan.size() + 2)
                                    + "-"
                                    + piece.order()
                                    + ")");
            parts.put(
                    name,
                    new Node(
                            new PatMotion.Part(name, null, piece.matrix(), center),
                            "",
                            Map.of("scale.x", scale, "scale.y", scale, "scale.z", scale),
                            Direction.UP.vector(),
                            one,
                            List.of(shape)));
        }
        if (parts.isEmpty())
            parts.put(
                    "empty",
                    new Node(
                            new PatMotion.Part("empty", null, Affine.IDENTITY, center),
                            "",
                            Map.of(),
                            Direction.UP.vector(),
                            one,
                            List.of()));
        return new PatScene(
                parts,
                Map.of(),
                List.of(),
                Map.of("progress", 1.),
                Set.of(),
                List.of(),
                live ? this : null);
    }
}
