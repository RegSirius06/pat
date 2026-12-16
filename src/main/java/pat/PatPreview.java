package pat;

import static java.lang.Math.*;

import pat.PatTransform.*;

import java.awt.*;
import java.awt.event.*;
import java.awt.image.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

import javax.swing.*;

/** CPU-only z-buffer. Used by the CLI and the interactive viewer. */
final class PatPreview {
    private PatStudio studio;
    private double yaw = 32, pitch = 22, zoom = 1, illumination = 1, tick;
    private Vec3 center;
    private double radius;
    private boolean perspective, grid, axes, pivots, collisions, lightBg, playing = true;
    private final Set<String> hidden = new HashSet<>();
    private final Map<String, Double> values = new LinkedHashMap<>();
    private final Map<PatAssets.Key, Integer> overrides = new HashMap<>();
    private double[] depth;
    private int[] pixels;
    private int w, h;
    private Affine rotation;

    private record Point(double x, double y, double z, double u, double v) {}

    static void run(String[] args) throws IOException {
        if (args.length < 2)
            throw new IllegalArgumentException(
                    "preview|render|export INPUT [--output FILE] [--set name=value] [--tick N]");
        var preview = new PatPreview();
        Path in = Path.of(args[1]).toAbsolutePath().normalize(), out = null;
        String format = "glb";
        int duration = 0;
        for (int i = 2; i < args.length; i += 2) {
            if (i + 1 == args.length)
                throw new IllegalArgumentException("missing value for " + args[i]);
            String arg = args[i + 1];
            switch (args[i]) {
                case "--output" -> out = Path.of(arg).toAbsolutePath().normalize();
                case "--format" -> format = arg;
                case "--duration" -> duration = Integer.parseInt(arg);
                case "--tick" -> preview.tick = Double.parseDouble(arg);
                case "--yaw" -> preview.yaw = Double.parseDouble(arg);
                case "--pitch" -> preview.pitch = Double.parseDouble(arg);
                case "--set" -> {
                    String[] pair = arg.split("=", 2);
                    if (pair.length != 2) throw new IllegalArgumentException("expected name=value");
                    preview.values.put(pair[0], Double.parseDouble(pair[1]));
                }
                default -> throw new IllegalArgumentException("unknown option " + args[i]);
            }
        }
        preview.studio = new PatStudio(in, preview.values);
        if (args[0].equals("preview")) {
            if (GraphicsEnvironment.isHeadless())
                throw new IOException("No graphical display. Use render FILE --output model.png");
            SwingUtilities.invokeLater(preview::window);
            return;
        }
        if (!Set.of("glb", "gltf").contains(format))
            throw new IllegalArgumentException("expected glb or gltf");
        if (out == null)
            out =
                    in.resolveSibling(
                            in.getFileName() + "." + (args[0].equals("render") ? "png" : format));
        if (out.equals(in) || Files.exists(out) && Files.isSameFile(in, out))
            throw new IOException("input and output must differ");
        Files.createDirectories(out.getParent());
        if (args[0].equals("export")) {
            PatGltf.write(preview.studio, out, format, preview.values, preview.tick, duration);
        } else {
            var image = preview.render(960, 960);
            PatPng.write(new PatImage(960, 960, image.getRGB(0, 0, 960, 960, null, 0, 960)), out);
        }
    }

    private void fit(PatStudio.Frame frame) {
        double[] lo = {1e30, 1e30, 1e30}, hi = {-1e30, -1e30, -1e30};
        for (var p : frame.pieces())
            for (var f : p.mesh().faces())
                for (int i = 0; i < 4; i++) {
                    Vec3 q = frame.transforms().get(p.name()).point(f.point(i));
                    double[] v = {q.x(), q.y(), q.z()};
                    for (int j = 0; j < 3; j++) {
                        lo[j] = min(lo[j], v[j]);
                        hi[j] = max(hi[j], v[j]);
                    }
                }
        if (frame.pieces().isEmpty()) {
            center = new Vec3(8, 8, 8);
            radius = 14;
            return;
        }
        center = new Vec3((lo[0] + hi[0]) / 2, (lo[1] + hi[1]) / 2, (lo[2] + hi[2]) / 2);
        radius = max(.001, max(hi[0] - lo[0], max(hi[1] - lo[1], hi[2] - lo[2])) * .8);
    }

    private Point project(Vec3 p, double u, double v) {
        Vec3 q = rotation.vector(p.subtract(center));
        double scale = min(w, h) * .47 * zoom / radius;
        if (perspective) scale *= 4 / max(.25, 4 + q.z() / radius);
        return new Point(w * .5 - q.x() * scale, h * .5 - q.y() * scale, q.z(), u, v);
    }

    private void triangle(Point a, Point b, Point c, PatTexture tex, int color, double shade) {
        double dx = b.x - a.x,
                dy = b.y - a.y,
                ex = c.x - a.x,
                ey = c.y - a.y,
                det = dx * ey - dy * ex;
        if (abs(det) < 1e-8) return;
        int left = max(0, (int) floor(min(a.x, min(b.x, c.x)))),
                right = min(w - 1, (int) ceil(max(a.x, max(b.x, c.x))));
        int top = max(0, (int) floor(min(a.y, min(b.y, c.y)))),
                bottom = min(h - 1, (int) ceil(max(a.y, max(b.y, c.y))));
        int frame =
                tex == null
                        ? 0
                        : Math.floorMod((int) floor(tick / tex.frameTime()), tex.frames())
                                * tex.frameHeight();
        for (int y = top; y <= bottom; y++)
            for (int x = left; x <= right; x++) {
                double px = x + .5 - a.x,
                        py = y + .5 - a.y,
                        j = (px * ey - py * ex) / det,
                        k = (dx * py - dy * px) / det,
                        i = 1 - j - k;
                if (min(i, min(j, k)) < -1e-7) continue;
                double z = i * a.z + j * b.z + k * c.z;
                int idx = y * w + x;
                if (z >= depth[idx]) continue;
                int t = -1;
                if (tex != null) {
                    double u = a.u * i + b.u * j + c.u * k, v = a.v * i + b.v * j + c.v * k;
                    t =
                            tex.sheet()
                                    .argb(
                                            (int) ((u - floor(u)) * tex.sheet().width())
                                                    % tex.sheet().width(),
                                            frame
                                                    + (int) ((v - floor(v)) * tex.frameHeight())
                                                            % tex.frameHeight());
                }
                double alpha = (color >>> 24) * (t >>> 24) / 65025.0;
                if (alpha <= 0) continue;
                int out = 0xff000000;
                for (int shift = 0; shift <= 16; shift += 8) {
                    double src =
                            min(255, ((color >> shift) & 255) * ((t >> shift) & 255) * shade / 255);
                    out |=
                            (int) round(src * alpha + (1 - alpha) * ((pixels[idx] >> shift) & 255))
                                    << shift;
                }
                depth[idx] = z;
                pixels[idx] = out;
            }
    }

    private void line(Graphics2D g, Vec3 a, Vec3 b) {
        var p = project(a, 0, 0);
        var q = project(b, 0, 0);
        g.drawLine((int) p.x, (int) p.y, (int) q.x, (int) q.y);
    }

    BufferedImage render(int width, int height) throws IOException {
        w = width;
        h = height;
        var frame = studio.frame(tick, values);
        if (center == null) fit(frame);
        rotation =
                Affine.rotation(Direction.EAST.vector(), -pitch)
                        .multiply(Affine.rotation(Direction.UP.vector(), yaw));
        var image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        Arrays.fill(pixels, lightBg ? 0xffe6ebf0 : 0xff172332);
        if (depth == null || depth.length != pixels.length) depth = new double[pixels.length];
        Arrays.fill(depth, Double.POSITIVE_INFINITY);
        var g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        if (grid) {
            g.setColor(lightBg ? new Color(201, 210, 217) : new Color(44, 61, 79));
            for (int i = -16; i <= 16; i++) {
                line(g, new Vec3(i * 4, 0, -64), new Vec3(i * 4, 0, 64));
                line(g, new Vec3(-64, 0, i * 4), new Vec3(64, 0, i * 4));
            }
        }
        for (var p : frame.pieces()) {
            if (hidden.contains(p.name())) continue;
            var m = p.surface();
            var transform = frame.transforms().get(p.name());
            double rad = toRadians(m.angle()), c = cos(rad), s = sin(rad);
            var tex = studio.textures.get(m.texture());
            int color = overrides.getOrDefault(m.texture(), m.argb());
            for (var f : p.mesh().faces()) {
                Vec3 normal =
                        transform
                                .vector(f.c().subtract(f.a()))
                                .cross(transform.vector(f.d().subtract(f.b())));
                if (normal.dot(normal) < 1e-22) continue;
                normal = rotation.vector(normal.normalized());
                if (normal.z() > 0) normal = normal.times(-1);
                double shade =
                        max(
                                m.emission() / 15.0,
                                illumination
                                        * (.56
                                                + .51
                                                        * max(
                                                                0,
                                                                normal.dot(
                                                                        new Vec3(
                                                                                -.48, .8, -.35)))));
                Point[] points = new Point[4];
                for (int i = 0; i < 4; i++) {
                    var uv = m.map(f.u(i), f.v(i), c, s);
                    points[i] = project(transform.point(f.point(i)), uv.u(), uv.v());
                }
                triangle(points[0], points[1], points[2], tex, color, shade);
                triangle(points[0], points[2], points[3], tex, color, shade);
            }
        }
        if (axes)
            for (int i = 0; i < 3; i++) {
                g.setColor(new Color[] {Color.RED, Color.GREEN, Color.CYAN}[i]);
                line(
                        g,
                        Vec3.ZERO,
                        new Vec3[] {new Vec3(16, 0, 0), new Vec3(0, 16, 0), new Vec3(0, 0, 16)}[i]);
            }
        if (pivots)
            for (var bone : studio.bones.parts()) {
                var p = project(frame.transforms().get(bone.name()).point(bone.pivot()), 0, 0);
                g.setColor(Color.ORANGE);
                g.fillOval((int) p.x - 4, (int) p.y - 4, 8, 8);
            }
        if (collisions)
            for (var b : studio.collision) {
                g.setColor(Color.MAGENTA);
                for (var f : PatMesh.box(b.from(), b.to().subtract(b.from())).faces())
                    for (int i = 0; i < 4; i++) line(g, f.point(i), f.point((i + 1) % 4));
            }
        g.dispose();
        return image;
    }

    private void window() {
        var win = new JFrame("PAT Studio  •  " + studio.file.getFileName());
        var status = new JLabel(" ");
        var controls = new JPanel();
        controls.setLayout(new BoxLayout(controls, BoxLayout.Y_AXIS));
        JPanel view =
                new JPanel() {
                    @Override
                    protected void paintComponent(Graphics g) {
                        super.paintComponent(g);
                        try {
                            if (getWidth() > 0 && getHeight() > 0)
                                g.drawImage(render(getWidth(), getHeight()), 0, 0, null);
                        } catch (Exception ex) {
                            status.setText(ex.getMessage());
                        }
                    }
                };
        var mouse =
                new MouseAdapter() {
                    int x, y;

                    public void mousePressed(MouseEvent e) {
                        x = e.getX();
                        y = e.getY();
                    }

                    public void mouseDragged(MouseEvent e) {
                        yaw += (e.getX() - x) * .6;
                        pitch = max(-90, min(90, pitch + (e.getY() - y) * .6));
                        mousePressed(e);
                        view.repaint();
                    }

                    public void mouseWheelMoved(MouseWheelEvent e) {
                        zoom = max(.05, min(25, zoom * pow(1.12, -e.getPreciseWheelRotation())));
                        view.repaint();
                    }
                };
        view.addMouseListener(mouse);
        view.addMouseMotionListener(mouse);
        view.addMouseWheelListener(mouse);
        Runnable rebuild =
                () -> {
                    controls.removeAll();
                    check(controls, "Play", playing, b -> playing = b);
                    check(controls, "Perspective", perspective, b -> perspective = b);
                    check(controls, "Light background", lightBg, b -> lightBg = b);
                    check(controls, "Grid • 4 units", grid, b -> grid = b);
                    check(controls, "Axes", axes, b -> axes = b);
                    check(controls, "Pivots", pivots, b -> pivots = b);
                    check(controls, "Collision", collisions, b -> collisions = b);
                    slider(controls, "Light", illumination, 0, 2, n -> illumination = n);
                    var fit = new JButton("Fit");
                    fit.addActionListener(
                            e -> {
                                center = null;
                                zoom = 1;
                            });
                    controls.add(fit);
                    var rewind = new JButton("Restart");
                    rewind.addActionListener(
                            e -> {
                                try {
                                    studio = new PatStudio(studio.file, values);
                                    tick = 0;
                                    center = null;
                                } catch (IOException | IllegalArgumentException ex) {
                                    status.setText(ex.getMessage());
                                }
                            });
                    controls.add(rewind);
                    controls.add(new JLabel("  INPUTS"));
                    studio.defaults.forEach(
                            (name, def) -> {
                                double a =
                                        name.equals("distance")
                                                ? max(128, abs(def) * 2)
                                                : max(1, abs(def) * 2);
                                if (name.equals("connections")) {
                                    for (var dir : Direction.values()) {
                                        int bit = 1 << dir.ordinal();
                                        check(
                                                controls,
                                                dir.name(),
                                                (values.getOrDefault(name, def).intValue() & bit)
                                                        != 0,
                                                on -> {
                                                    int mask =
                                                            values.getOrDefault(name, def)
                                                                    .intValue();
                                                    values.put(
                                                            name,
                                                            (double)
                                                                    (on
                                                                            ? mask | bit
                                                                            : mask & ~bit));
                                                });
                                    }
                                } else
                                    slider(
                                            controls,
                                            name,
                                            values.getOrDefault(name, def),
                                            -a,
                                            a,
                                            v -> values.put(name, v));
                            });
                    controls.add(new JLabel("  PARTS"));
                    for (var part : studio.bones.parts())
                        check(
                                controls,
                                part.name(),
                                !hidden.contains(part.name()),
                                b -> {
                                    if (b) hidden.remove(part.name());
                                    else hidden.add(part.name());
                                });
                    for (var key : studio.textures.keySet()) {
                        var button = new JButton(key.toString());
                        button.addActionListener(
                                e -> {
                                    Color col = JColorChooser.showDialog(win, "Tint", Color.WHITE);
                                    if (col != null) overrides.put(key, col.getRGB());
                                });
                        controls.add(button);
                    }
                    controls.revalidate();
                    controls.repaint();
                };
        rebuild.run();
        var scroll = new JScrollPane(controls);
        scroll.setPreferredSize(new Dimension(252, 600));
        win.add(view);
        win.add(scroll, BorderLayout.EAST);
        win.add(status, BorderLayout.SOUTH);
        win.setSize(1080, 780);
        win.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        win.setVisible(true);
        long[] last = {System.nanoTime(), 0};
        new javax.swing.Timer(
                        33,
                        e -> {
                            long now = System.nanoTime();
                            if (playing) tick += (now - last[0]) / 5e7;
                            last[0] = now;
                            if (now - last[1] > 500000000L) {
                                last[1] = now;
                                try {
                                    if (studio.changed()) {
                                        var next = new PatStudio(studio.file);
                                        values.keySet().retainAll(next.defaults.keySet());
                                        studio = next;
                                        hidden.clear();
                                        overrides.clear();
                                        center = null;
                                        rebuild.run();
                                    }
                                    status.setText(
                                            "  Drag to orbit   •   Wheel to zoom   •   Tick "
                                                    + (long) tick);
                                } catch (Exception ex) {
                                    status.setText(ex.getMessage());
                                }
                            }
                            view.repaint();
                        })
                .start();
    }

    private static void check(
            JPanel p, String title, boolean value, java.util.function.Consumer<Boolean> action) {
        var b = new JCheckBox(title, value);
        b.addActionListener(e -> action.accept(b.isSelected()));
        p.add(b);
    }

    private static void slider(
            JPanel p,
            String name,
            double initial,
            double lo,
            double hi,
            java.util.function.DoubleConsumer action) {
        var label = new JLabel(name + "  " + initial);
        var s = new JSlider(0, 1000, (int) round(1000 * (initial - lo) / (hi - lo)));
        s.addChangeListener(
                e -> {
                    double value = lo + (hi - lo) * s.getValue() / 1000;
                    label.setText(name + "  " + String.format(Locale.ROOT, "%.3f", value));
                    action.accept(value);
                });
        p.add(label);
        p.add(s);
    }
}
