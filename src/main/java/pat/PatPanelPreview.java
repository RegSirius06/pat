package pat;

import pat.PatAssets.Key;
import pat.PatTransform.Vec3;

import java.awt.Color;
import java.awt.Font;
import java.awt.image.BufferedImage;
import java.util.*;

/** Preview-only panel rasterizer. In-game panels use the Minecraft font and live ItemStacks. */
final class PatPanelPreview {
    private static final class Graph {
        long tick = Long.MIN_VALUE;
        final ArrayDeque<Double> samples = new ArrayDeque<>();
    }

    private final Map<PatDetails.Panel, Key> ids = new IdentityHashMap<>();
    private final Map<PatDetails.Element, Graph> history = new IdentityHashMap<>();

    PatStudio.Piece draw(
            PatScene.Draw d,
            PatDetails.Panel panel,
            int page,
            double tick,
            Map<Key, PatTexture> textures) {
        int width = Math.min(512, panel.pixelsX()), height = Math.min(512, panel.pixelsY());
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        var g = image.createGraphics();
        try {
            g.scale(width / (double) panel.pixelsX(), height / (double) panel.pixelsY());
            g.setColor(new Color(panel.background(), true));
            g.fillRect(0, 0, panel.pixelsX(), panel.pixelsY());
            g.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 10));
            for (int i = 0; i < panel.elements().size(); i++) {
                var e = panel.elements().get(i);
                if (e.page() != page) continue;
                g.setColor(new Color(d.surface().argb(), true));
                int x = e.x(), y = e.y(), w = e.width(), h = e.height();
                double value = d.readings().get(i);
                switch (e.type()) {
                    case "text" -> g.drawString(e.label(), x, y + 9);
                    case "value" ->
                            g.drawString(
                                    value == (long) value
                                            ? Long.toString((long) value)
                                            : String.format(Locale.ROOT, "%.2f", value),
                                    x,
                                    y + 9);
                    case "bar" -> g.fillRect(x, y, (int) Math.round(w * value), h);
                    case "indicator" -> {
                        if (value <= 0) g.setColor(Color.DARK_GRAY);
                        g.fillRect(x, y, 5, 5);
                    }
                    case "item" -> {
                        g.setColor(Color.ORANGE);
                        g.drawRect(x, y, w - 1, h - 1);
                    }
                    case "image" -> {
                        var src = textures.get(PatSceneParser.id(e.label())).frame(0);
                        var tile =
                                new BufferedImage(
                                        src.width(), src.height(), BufferedImage.TYPE_INT_ARGB);
                        tile.setRGB(
                                0, 0, src.width(), src.height(), src.copyPixels(), 0, src.width());
                        g.drawImage(tile, x, y, w, h, null);
                    }
                    case "gauge" -> {
                        double a = Math.PI * (value - .5);
                        g.drawLine(
                                x + w / 2,
                                y + h,
                                x + w / 2 + (int) (h * Math.sin(a)),
                                y + h - (int) (h * Math.cos(a)));
                    }
                    case "graph" -> {
                        var graph = history.computeIfAbsent(e, key -> new Graph());
                        if (tick < graph.tick) graph.samples.clear();
                        if (graph.tick != (long) tick) {
                            graph.tick = (long) tick;
                            graph.samples.addLast(value);
                            if (graph.samples.size() > 128) graph.samples.removeFirst();
                        }
                        int j = 0;
                        for (double t : graph.samples)
                            g.fillRect(
                                    x + w * j++ / 128,
                                    y + (int) ((h - 1) * (1 - t)),
                                    Math.max(1, w / 128),
                                    1);
                    }
                }
            }
        } finally {
            g.dispose();
        }
        Key key = ids.computeIfAbsent(panel, k -> new Key("pat_preview", "display/" + ids.size()));
        textures.put(
                key,
                PatTexture.still(
                        new PatImage(
                                width, height, image.getRGB(0, 0, width, height, null, 0, width))));
        var quad =
                new PatMesh.Face(
                        new Vec3(panel.width(), 0, 0),
                        new Vec3(panel.width(), -panel.height(), 0),
                        new Vec3(0, -panel.height(), 0),
                        Vec3.ZERO);
        return new PatStudio.Piece(
                d.bone(),
                new PatMesh(List.of(quad)),
                new PatScene.Surface(key, -1, d.surface().emission(), 0, 0, 0));
    }
}
