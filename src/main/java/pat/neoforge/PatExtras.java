package pat.neoforge;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.entity.BlockEntity;

import pat.*;
import pat.PatTransform.*;

import java.util.*;

final class PatExtras {
    private static final Map<Object, Map<Object, History>> histories = new WeakHashMap<>();

    private static volatile boolean reset;

    static void reload() {
        reset = true;
    }

    private static final class History {
        long tick = Long.MIN_VALUE;
        final Map<Integer, History> children = new HashMap<>();
        final ArrayDeque<Double> graph = new ArrayDeque<>();
    }

    private static History history(Object owner, Object key) {
        if (reset) {
            reset = false;
            histories.clear();
        }
        return histories
                .computeIfAbsent(owner, k -> new IdentityHashMap<>())
                .computeIfAbsent(key, k -> new History());
    }

    private record Growth(long birth, int lifetime, double start, double end) {
        double at(long age) {
            return Math.max(
                    .001, start + (end - start) * Math.clamp(age / (double) lifetime, 0, 1));
        }
    }

    private static final Map<net.minecraft.client.particle.Particle, Growth> growth =
            new WeakHashMap<>();
    private static long lastTick = Long.MIN_VALUE;

    static void update(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null) {
            growth.clear();histories.clear();lastTick=Long.MIN_VALUE;
            return;
        }
        long now = mc.level.getGameTime();
        if (now == lastTick) return;
        long previous = lastTick;
        lastTick = now;
        growth.entrySet()
                .removeIf(
                        entry -> {
                            var p = entry.getKey();
                            var g = entry.getValue();
                            if (!p.isAlive() || now < g.birth || now - g.birth > g.lifetime)
                                return true;
                            p.scale(
                                    (float)
                                            (g.at(now - g.birth)
                                                    / g.at(Math.max(0, previous - g.birth))));
                            return false;
                        });
    }


    static void emit(PatScene.Draw d, Object owner, double tick) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()||patgui.PatControls.disabled("particles.off")) return;
        var spec = (PatDetails.Emitter) d.data();
        var h = history(owner, spec);
        long now = (long) tick;
        if (h.tick == now) return;
        h.tick = now;
        Vec3 origin;
        Affine transform = d.matrix();
        if (owner instanceof BlockEntity b) {
            var p = b.getBlockPos();
            origin = new Vec3(p.getX(), p.getY(), p.getZ());
        } else if (owner instanceof Entity e) {
            var p = e.getPosition((float) (tick - now));
            origin = new Vec3(p.x, p.y, p.z);
            double yaw =
                    e instanceof net.minecraft.world.entity.LivingEntity living
                            ? living.yBodyRot
                            : e.getYRot();
            transform = Affine.rotation(Direction.UP.vector(), 180 - yaw).multiply(transform);
        } else return;
        Vec3 pos = origin.add(transform.point(Vec3.ZERO).times(1.0 / 16));
        Vec3 v = transform.vector(spec.velocity());
        var type =
                switch (spec.particle()) {
                    case "plasma","soul_fire" -> ParticleTypes.SOUL_FIRE_FLAME;
                    case "vortex","trail" -> ParticleTypes.REVERSE_PORTAL;
                    case "frost","shards" -> ParticleTypes.SNOWFLAKE;
                    case "flash","lightning" -> patgui.PatControls.disabled("effects.noFlash")?ParticleTypes.SMOKE:ParticleTypes.ELECTRIC_SPARK;
                    case "wave","shockwave" -> ParticleTypes.SONIC_BOOM;
                    case "hot_air" -> ParticleTypes.CAMPFIRE_COSY_SMOKE;
                    case "steam" -> ParticleTypes.CLOUD;
                    case "spark", "sparks", "arc" -> ParticleTypes.ELECTRIC_SPARK;
                    case "flame", "fire" -> ParticleTypes.FLAME;
                    case "bubble" -> ParticleTypes.BUBBLE;
                    case "splash" -> ParticleTypes.SPLASH;
                    case "dust" -> ParticleTypes.POOF;
                    case "glow", "beam" -> ParticleTypes.END_ROD;
                    case "exhaust" -> ParticleTypes.LARGE_SMOKE;
                    default -> ParticleTypes.SMOKE;
                };
        double rate = spec.rate() / 20;
        int n = (int) (Math.floor((now + 1) * rate) - Math.floor(now * rate)),
                color = d.surface().argb();
        var rng = mc.level.random;
        for (int i = 0; i < n && PatParticles.take(mc.level); i++) {
            double dx = v.x() + rng.nextGaussian() * spec.spread(),
                    dy = v.y() + rng.nextGaussian() * spec.spread(),
                    dz = v.z() + rng.nextGaussian() * spec.spread();
            var p = mc.particleEngine.createParticle(type, pos.x(), pos.y(), pos.z(), dx, dy, dz);
            if (p != null) {
                p.setParticleSpeed(dx, dy, dz);
                p.setLifetime(spec.lifetime());
                p.scale((float) Math.max(.001, spec.start()));
                if (spec.start() != spec.end() && growth.size() < 4096)
                    growth.put(
                            p,
                            new Growth(
                                    mc.level.getGameTime(),
                                    spec.lifetime(),
                                    spec.start(),
                                    spec.end()));
                p.setColor(
                        (color >> 16 & 255) / 255f,
                        (color >> 8 & 255) / 255f,
                        (color & 255) / 255f);
            }
        }
    }

    static void panel(
            PatScene.Draw d,
            PatVisual visual,
            PoseStack pose,
            MultiBufferSource buffers,
            int light,
            Object owner,
            double tick) {
        var p = (PatDetails.Panel) d.data();
        var mc = Minecraft.getInstance();
        // North faces the viewer. Local +X points left when seen from the north.
        pose.translate(p.width() / 16, 0, 0);
        pose.scale(
                (float) (-p.width() / 16 / p.pixelsX()),
                (float) (-p.height() / 16 / p.pixelsY()),
                1);
        rect(pose, buffers, 0, 0, p.pixelsX(), p.pixelsY(), p.background(), PatDraw.WHITE, light);
        int page = (int) visual.value(d.bone() + ".page", 0);
        var graphs = history(owner, p);
        for (int i = 0; i < p.elements().size(); i++) {
            var e = p.elements().get(i);
            if (e.page() != page) continue;
            double v = d.readings().get(i);
            int x = e.x(), y = e.y(), w = e.width(), h = e.height(), color = d.surface().argb();
            pose.translate(0, 0, -.00015);
            switch (e.type()) {
                case "text", "value" -> {
                    var text =
                            e.type().equals("value")
                                    ? Component.literal(
                                            v == (long) v
                                                    ? Long.toString((long) v)
                                                    : String.format(Locale.ROOT, "%.2f", v))
                                    : e.label().startsWith("@")
                                            ? Component.translatable(e.label().substring(1))
                                            : Component.literal(e.label());
                    mc.font.drawInBatch(
                            text,
                            x,
                            y,
                            color,
                            false,
                            pose.last().pose(),
                            buffers,
                            Font.DisplayMode.NORMAL,
                            0,
                            light);
                }
                case "bar" -> rect(pose, buffers, x, y, w * v, h, color, PatDraw.WHITE, light);
                case "indicator" ->
                        rect(
                                pose,
                                buffers,
                                x,
                                y,
                                5,
                                5,
                                v > 0 ? color : 0xff414449,
                                PatDraw.WHITE,
                                light);
                case "image" ->
                        rect(
                                pose,
                                buffers,
                                x,
                                y,
                                w,
                                h,
                                color,
                                ResourceLocation.parse(e.label())
                                        .withPrefix("textures/")
                                        .withSuffix(".png"),
                                light);
                case "gauge" -> {
                    pose.pushPose();
                    pose.translate(x + w / 2.0, y + h, 0);
                    pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees((float) (180 * v - 90)));
                    rect(pose, buffers, -1, -h, 2, h, color, PatDraw.WHITE, light);
                    pose.popPose();
                }
                case "graph" -> {
                    History hist = graphs.children.computeIfAbsent(i, ignored -> new History());
                    if (tick < hist.tick) hist.graph.clear();
                    if (hist.tick != (long) tick) {
                        hist.tick = (long) tick;
                        hist.graph.addLast(v);
                        if (hist.graph.size() > 128) hist.graph.removeFirst();
                    }
                    int j = 0;
                    for (double t : hist.graph)
                        rect(
                                pose,
                                buffers,
                                x + w * j++ / 128.0,
                                y + h * (1 - t),
                                Math.max(1, w / 128.0),
                                1,
                                color,
                                PatDraw.WHITE,
                                light);
                }
                case "item" -> {
                    if (visual.item(e.label()) instanceof ItemStack stack
                            && !stack.isEmpty()
                            && owner != stack) {
                        pose.pushPose();
                        try {
                            pose.translate(x + w / 2.0, y + h / 2.0, -.02);
                            pose.scale(w, -h, -.01f);
                            mc.getItemRenderer()
                                    .renderStatic(
                                            stack,
                                            ItemDisplayContext.GUI,
                                            light,
                                            OverlayTexture.NO_OVERLAY,
                                            pose,
                                            buffers,
                                            mc.level,
                                            0);
                        } finally {
                            pose.popPose();
                        }
                    }
                }
            }
        }
    }

    private static void rect(
            PoseStack pose,
            MultiBufferSource buffers,
            double x,
            double y,
            double w,
            double h,
            int color,
            ResourceLocation texture,
            int light) {
        var out = buffers.getBuffer(RenderType.entityCutoutNoCull(texture));
        for (int i = 0; i < 4; i++) {
            int u = i == 1 || i == 2 ? 1 : 0, v = i < 2 ? 0 : 1;
            out.addVertex(pose.last(), (float) (x + w * u), (float) (y + h * v), 0)
                    .setColor(color)
                    .setUv(u, v)
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(light)
                    .setNormal(pose.last(), 0, 0, -1);
        }
    }
}
