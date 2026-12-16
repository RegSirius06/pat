package pat;

import pat.PatScene.*;
import pat.PatTransform.*;

import java.util.*;

/** Six-bit rendering contract. The consumer decides which neighbours connect. */
public final class PatConnections {
    private PatConnections() {}

    public enum Type {
        ISOLATED,
        END,
        STRAIGHT,
        ELBOW,
        TEE,
        CROSS,
        JUNCTION,
        FIVE,
        FULL
    }

    public static Type classify(int mask) {
        if ((mask & ~63) != 0) throw new IllegalArgumentException("Expected 6 connection bits");
        return switch (Integer.bitCount(mask)) {
            case 0 -> Type.ISOLATED;
            case 1 -> Type.END;
            case 2 -> mask == 3 || mask == 12 || mask == 48 ? Type.STRAIGHT : Type.ELBOW;
            case 3 -> Type.TEE;
            case 4 -> mask == 15 || mask == 51 || mask == 60 ? Type.CROSS : Type.JUNCTION;
            case 5 -> Type.FIVE;
            default -> Type.FULL;
        };
    }

    private static Direction direction(String s) {
        return Direction.valueOf(s.toUpperCase(Locale.ROOT));
    }

    private static final Vec3 CENTER = new Vec3(8, 8, 8);

    private static Node node(String name, PatAssets.Key key, Direction d, String expression) {
        Affine transform =
                d == null ? Affine.IDENTITY : new Mount(d.opposite(), 0).rotation().around(CENTER);
        var mat =
                new Material(
                        null,
                        new PatFormula("#ffffff"),
                        PatSceneParser.ONE,
                        PatSceneParser.ZERO,
                        PatSceneParser.ZERO,
                        PatSceneParser.ZERO,
                        PatSceneParser.ZERO,
                        PatSceneParser.ONE,
                        PatSceneParser.ONE,
                        PatSceneParser.ONE,
                        PatSceneParser.ZERO,
                        PatSceneParser.ZERO,
                        null,
                        PatSceneParser.ZERO);
        var shape = new Shape(Kind.MODEL, null, key, null, "", mat, PatSceneParser.ONE, null);
        return new Node(
                new PatMotion.Part(name, null, transform, CENTER),
                "",
                Map.of(),
                Direction.UP.vector(),
                new PatFormula(expression),
                List.of(shape));
    }

    static PatScene parse(List<String[]> lines) {
        Map<String, PatAssets.Key> models = new LinkedHashMap<>();
        for (var a : lines) {
            if (a.length != 3)
                throw new IllegalArgumentException("expected connection kind, selector and model");
            String key =
                    switch (a[0]) {
                        case "center", "straight" -> {
                            if (!a[1].equals("model"))
                                throw new IllegalArgumentException("expected model");
                            yield a[0];
                        }
                        case "arm", "socket" -> {
                            direction(a[1]);
                            yield a[0] + "." + a[1];
                        }
                        case "node" -> {
                            Type.valueOf(a[1].toUpperCase(Locale.ROOT));
                            yield "node." + a[1];
                        }
                        default ->
                                throw new IllegalArgumentException(
                                        "unknown connection section " + a[0]);
                    };
            if (models.putIfAbsent(key, PatSceneParser.id(a[2])) != null)
                throw new IllegalArgumentException("duplicate " + key);
        }
        var nodes = new LinkedHashMap<String, Node>();
        boolean straight = models.containsKey("straight");
        String ordinary = straight ? "!straight" : "true";
        String center = ordinary;
        for (var e : models.entrySet())
            if (e.getKey().startsWith("node.")) {
                String name = e.getKey();
                center += " && !" + name;
                nodes.put(name, node(name, e.getValue(), null, ordinary + " && " + name));
            }
        if (models.containsKey("center"))
            nodes.put("core", node("core", models.get("center"), null, center));
        for (var d : Direction.values()) {
            String side = d.name().toLowerCase(Locale.ROOT),
                    arm = "arm." + side,
                    socket = "socket." + side;
            String enabled = ordinary + " && connected." + side;
            if (models.containsKey(socket))
                nodes.put(
                        socket,
                        node(socket, models.get(socket), d, enabled + " && machine." + side));
            if (models.containsKey(arm))
                nodes.put(
                        arm,
                        node(
                                arm,
                                models.get(arm),
                                d,
                                enabled
                                        + (models.containsKey(socket)
                                                ? " && !machine." + side
                                                : "")));
            if (straight && d.ordinal() % 2 == 1) {
                String name = "span." + side;
                nodes.put(
                        name,
                        node(name, models.get("straight"), d, "straight && connected." + side));
            }
        }
        return new PatScene(
                nodes, Map.of(), List.of(), Map.of("connections", 0.), Set.of(), List.of());
    }
}
