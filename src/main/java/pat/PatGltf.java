package pat;

import static java.lang.Math.*;

import pat.PatTransform.*;

import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;

/** Rigid node animation. Transform samples are local to the parent, in blocks. */
final class PatGltf {
    private final ByteArrayOutputStream data = new ByteArrayOutputStream();
    private final List<Object> views = new ArrayList<>(),
            accessors = new ArrayList<>(),
            meshes = new ArrayList<>(),
            materials = new ArrayList<>(),
            textures = new ArrayList<>(),
            images = new ArrayList<>(),
            nodes = new ArrayList<>(),
            samplers = new ArrayList<>(),
            channels = new ArrayList<>();
    private final Map<PatAssets.Key, Integer> textureIds = new HashMap<>();

    private static String json(Object x) {
        if (x instanceof String s)
            return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
        if (x instanceof Map<?, ?> m) {
            var out = new StringJoiner(",", "{", "}");
            m.forEach((k, v) -> out.add(json(k) + ":" + json(v)));
            return out.toString();
        }
        if (x instanceof List<?> l) {
            var out = new StringJoiner(",", "[", "]");
            l.forEach(v -> out.add(json(v)));
            return out.toString();
        }
        return x.toString();
    }

    private int view(byte[] bytes) {
        while (data.size() % 4 != 0) data.write(0);
        views.add(Map.of("buffer", 0, "byteOffset", data.size(), "byteLength", bytes.length));
        data.writeBytes(bytes);
        return views.size() - 1;
    }

    private int floats(List<Double> values, int dim, boolean bounds) {
        var b = ByteBuffer.allocate(values.size() * 4).order(ByteOrder.LITTLE_ENDIAN);
        var lo = new ArrayList<>(Collections.nCopies(dim, Float.MAX_VALUE));
        var hi = new ArrayList<>(Collections.nCopies(dim, -Float.MAX_VALUE));
        for (int i = 0; i < values.size(); i++) {
            float x = values.get(i).floatValue();
            if (!Float.isFinite(x)) throw new IllegalArgumentException("number outside glTF range");
            b.putFloat(x);
            int k = i % dim;
            lo.set(k, min(lo.get(k), x));
            hi.set(k, max(hi.get(k), x));
        }
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("bufferView", view(b.array()));
        a.put("componentType", 5126);
        a.put("count", values.size() / dim);
        a.put("type", dim == 1 ? "SCALAR" : "VEC" + dim);
        if (bounds) {
            a.put("min", lo);
            a.put("max", hi);
        }
        accessors.add(a);
        return accessors.size() - 1;
    }

    private void primitive(PatStudio studio, PatStudio.Piece piece, List<Object> primitives)
            throws IOException {
        var pos = new ArrayList<Double>();
        var uv = new ArrayList<Double>();
        var normals = new ArrayList<Double>();
        var mat = piece.surface();
        double theta = toRadians(mat.angle()), c = cos(theta), s = sin(theta);
        for (var face : piece.mesh().faces())
            for (int k = 1; k <= 2; k++) {
                var n =
                        face.point(k)
                                .subtract(face.a())
                                .cross(face.point(k + 1).subtract(face.a()));
                if (n.dot(n) < 1e-22) continue;
                n = n.normalized();
                for (int i : new int[] {0, k, k + 1}) {
                    Vec3 p = face.point(i).times(1.0 / 16);
                    Collections.addAll(pos, p.x(), p.y(), p.z());
                    Collections.addAll(normals, n.x(), n.y(), n.z());
                    var mapped = mat.map(face.u(i), face.v(i), c, s);
                    Collections.addAll(uv, mapped.u(), mapped.v());
                }
            }
        if (pos.isEmpty()) return;
        int color = mat.argb();
        double r = (color >> 16 & 255) / 255.,
                g = (color >> 8 & 255) / 255.,
                b = (color & 255) / 255.,
                a = (color >>> 24) / 255.;
        Map<String, Object> pbr = new LinkedHashMap<>();
        pbr.put("baseColorFactor", List.of(pow(r, 2.2), pow(g, 2.2), pow(b, 2.2), a));
        pbr.put("metallicFactor", 0);
        var attributes = new LinkedHashMap<String, Object>();
        attributes.put("POSITION", floats(pos, 3, true));
        attributes.put("NORMAL", floats(normals, 3, false));
        if (mat.texture() != null) {
            if (!textureIds.containsKey(mat.texture())) {
                int id = images.size();
                var png = PatPng.encode(studio.textures.get(mat.texture()).frame(0));
                images.add(Map.of("mimeType", "image/png", "bufferView", view(png)));
                textures.add(Map.of("source", id, "sampler", 0));
                textureIds.put(mat.texture(), id);
            }
            pbr.put("baseColorTexture", Map.of("index", textureIds.get(mat.texture())));
            attributes.put("TEXCOORD_0", floats(uv, 2, false));
        }
        double e = mat.emission() / 15.;
        materials.add(
                Map.of(
                        "doubleSided",
                        true,
                        "pbrMetallicRoughness",
                        pbr,
                        "alphaMode",
                        a < 1 ? "BLEND" : "MASK",
                        "emissiveFactor",
                        List.of(r * e, g * e, b * e)));
        primitives.add(Map.of("attributes", attributes, "material", materials.size() - 1));
    }

    private static Affine local(Affine parent, Affine child) {
        if (parent == null) return child;
        return parent.inverse().multiply(child);
    }

    private static List<Double> quaternion(Vec3 a, Vec3 b, Vec3 c) {
        double trace = a.x() + b.y() + c.z(), x, y, z, w;
        if (trace > 0) {
            double s = sqrt(trace + 1) * 2;
            w = s / 4;
            x = (b.z() - c.y()) / s;
            y = (c.x() - a.z()) / s;
            z = (a.y() - b.x()) / s;
        } else if (a.x() > b.y() && a.x() > c.z()) {
            double s = sqrt(1 + a.x() - b.y() - c.z()) * 2;
            x = s / 4;
            w = (b.z() - c.y()) / s;
            y = (b.x() + a.y()) / s;
            z = (c.x() + a.z()) / s;
        } else if (b.y() > c.z()) {
            double s = sqrt(1 + b.y() - a.x() - c.z()) * 2;
            y = s / 4;
            w = (c.x() - a.z()) / s;
            x = (b.x() + a.y()) / s;
            z = (c.y() + b.z()) / s;
        } else {
            double s = sqrt(1 + c.z() - a.x() - b.y()) * 2;
            z = s / 4;
            w = (a.y() - b.x()) / s;
            x = (c.x() + a.z()) / s;
            y = (c.y() + b.z()) / s;
        }
        return List.of(x, y, z, w);
    }

    private static List<List<Double>> trs(Affine m) {
        var x = m.vector(Direction.EAST.vector());
        var y = m.vector(Direction.UP.vector());
        var z = m.vector(Direction.SOUTH.vector());
        return List.of(
                List.of(m.m03() / 16, m.m13() / 16, m.m23() / 16),
                quaternion(x.normalized(), y.normalized(), z.normalized()),
                List.of(sqrt(x.dot(x)), sqrt(y.dot(y)), sqrt(z.dot(z))));
    }

    static void write(
            PatStudio studio,
            Path out,
            String format,
            Map<String, Double> values,
            double tick,
            int duration)
            throws IOException {
        new PatGltf().encode(studio, out, format.equals("glb"), values, tick, duration);
    }

    private void encode(
            PatStudio studio,
            Path out,
            boolean binary,
            Map<String, Double> values,
            double tick,
            int duration)
            throws IOException {
        var parts = studio.bones.parts();
        if (duration < 0 || duration > 2400 || (duration + 1L) * parts.size() > 250000)
            throw new IllegalArgumentException("animation sample limit");
        var first = studio.frame(tick, values);
        var index = new LinkedHashMap<String, Integer>();
        var children = new HashMap<String, List<Integer>>();
        for (var part : parts) {
            children.computeIfAbsent(part.parent(), k -> new ArrayList<>()).add(index.size());
            index.put(part.name(), index.size());
        }
        var frames = new ArrayList<Map<String, Affine>>();
        frames.add(first.transforms());
        var times = new ArrayList<Double>();
        times.add(0.);
        for (int i = 1; i <= duration; i++) {
            frames.add(studio.frame(tick + i, values).transforms());
            times.add(i / 20.);
        }
        int time = duration == 0 ? -1 : floats(times, 1, true);
        for (var part : parts) {
            Map<String, Object> node = new LinkedHashMap<>();
            node.put("name", part.name());
            if (children.containsKey(part.name())) node.put("children", children.get(part.name()));
            var primitives = new ArrayList<Object>();
            for (var p : first.pieces())
                if (p.name().equals(part.name())) primitive(studio, p, primitives);
            if (!primitives.isEmpty()) {
                node.put("mesh", meshes.size());
                meshes.add(Map.of("primitives", primitives));
            }
            var tracks =
                    List.of(
                            new ArrayList<Double>(),
                            new ArrayList<Double>(),
                            new ArrayList<Double>());
            for (var frame : frames) {
                var m =
                        local(
                                part.parent() == null ? null : frame.get(part.parent()),
                                frame.get(part.name()));
                var sample = trs(m);
                for (int i = 0; i < 3; i++) tracks.get(i).addAll(sample.get(i));
            }
            for (int k = 0; k < 3; k++) {
                String path = List.of("translation", "rotation", "scale").get(k);
                int dim = k == 1 ? 4 : 3;
                var track = tracks.get(k);
                node.put(path, track.subList(0, dim));
                if (duration > 0) {
                    channels.add(
                            Map.of(
                                    "sampler",
                                    samplers.size(),
                                    "target",
                                    Map.of("node", nodes.size(), "path", path)));
                    samplers.add(Map.of("input", time, "output", floats(track, dim, false)));
                }
            }
            nodes.add(node);
        }
        if (meshes.isEmpty()) throw new IOException("No visible geometry to export");
        var doc = new LinkedHashMap<String, Object>();
        doc.put("asset", Map.of("version", "2.0", "generator", "PAT Studio"));
        doc.put("scene", 0);
        doc.put("scenes", List.of(Map.of("nodes", children.get(null))));
        doc.put("nodes", nodes);
        doc.put("meshes", meshes);
        doc.put("materials", materials);
        if (!images.isEmpty()) {
            doc.put("images", images);
            doc.put("textures", textures);
            doc.put("samplers", List.of(Map.of("magFilter", 9728, "minFilter", 9728)));
        }
        if (duration > 0)
            doc.put(
                    "animations",
                    List.of(Map.of("name", "PAT", "channels", channels, "samplers", samplers)));
        doc.put("accessors", accessors);
        doc.put("bufferViews", views);
        if (!binary) {
            doc.put(
                    "buffers",
                    List.of(
                            Map.of(
                                    "byteLength",
                                    data.size(),
                                    "uri",
                                    "data:application/octet-stream;base64,"
                                            + Base64.getEncoder()
                                                    .encodeToString(data.toByteArray()))));
            Files.writeString(out, json(doc));
            return;
        }
        doc.put("buffers", List.of(Map.of("byteLength", data.size())));
        byte[] bytes = json(doc).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        int size = (bytes.length + 3) & ~3;
        var buf = ByteBuffer.allocate(28 + size + data.size()).order(ByteOrder.LITTLE_ENDIAN);
        buf.putInt(0x46546c67)
                .putInt(2)
                .putInt(buf.capacity())
                .putInt(size)
                .putInt(0x4e4f534a)
                .put(bytes);
        while (buf.position() % 4 != 0) buf.put((byte) 32);
        buf.putInt(data.size()).putInt(0x004e4942).put(data.toByteArray());
        Files.write(out, buf.array());
    }
}
