package pat.neoforge;

import com.mojang.blaze3d.vertex.*;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.fluids.FluidStack;

import pat.*;
import pat.PatTransform.*;

import java.util.*;
import java.util.function.Predicate;

final class PatDraw {
    static final ResourceLocation WHITE =
            ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    private static int depth;

    static ResourceLocation texture(PatAssets.Key id) {
        return id == null
                ? WHITE
                : ResourceLocation.fromNamespaceAndPath(
                        id.namespace(), "textures/" + id.path() + ".png");
    }

    static void render(
            PatScene.Frame frame,
            PatVisual visual,
            PoseStack pose,
            MultiBufferSource buffers,
            int light,
            int overlay,
            Object owner,
            double tick,
            Predicate<String> mount) {
        if (depth >= 4) return;
        depth++;
        try {
            var mc = Minecraft.getInstance();
            for (var d : frame.draws()) {
                pose.pushPose();
                try {
                    if (mount != null && !mount.test(d.anchor())) continue;
                    pose.mulPose(PatRigRenderer.toBlockMatrix(d.matrix()));
                    var m = d.surface();
                    int packed =
                            LightTexture.pack(
                                    Math.max(m.emission(), LightTexture.block(light)),
                                    LightTexture.sky(light));
                    int color = m.argb();
                    switch (d.kind()) {
                        case MODEL -> {
                            var baked =
                                    mc.getModelManager().getModel(PatVisuals.modelId(d.model()));
                            var buffer =
                                    buffers.getBuffer(
                                            (color >>> 24) == 255
                                                    ? Sheets.cutoutBlockSheet()
                                                    : Sheets.translucentCullBlockSheet());
                            PatRigRenderer.drawModel(
                                    mc.getBlockRenderer().getModelRenderer(),
                                    pose,
                                    buffer,
                                    baked,
                                    color,
                                    packed,
                                    overlay);
                        }
                        case ITEM -> {
                            if (visual.item(d.input()) instanceof ItemStack stack
                                    && !stack.isEmpty()
                                    && stack != owner)
                                mc.getItemRenderer()
                                        .renderStatic(
                                                stack,
                                                ItemDisplayContext.valueOf(
                                                        d.context().toUpperCase(Locale.ROOT)),
                                                packed,
                                                overlay,
                                                pose,
                                                buffers,
                                                mc.level,
                                                0);
                        }
                        case MESH -> {
                            ResourceLocation id = texture(m.texture());
                            var buffer =
                                    buffers.getBuffer(
                                            (color >>> 24) == 255
                                                    ? RenderType.entityCutoutNoCull(id)
                                                    : RenderType.entityTranslucent(id));
                            mesh(
                                    d.mesh(),
                                    pose.last(),
                                    buffer,
                                    m,
                                    packed,
                                    overlay,
                                    color,
                                    null,
                                    -1);
                        }
                        case FLUID -> {
                            if (!(visual.fluid(d.input()) instanceof FluidStack stack)
                                    || stack.isEmpty()) continue;
                            var fluid = IClientFluidTypeExtensions.of(stack.getFluid());
                            var id = fluid.getStillTexture(stack);
                            if (id == null) continue;
                            var sprite = mc.getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(id);
                            var t = (PatDetails.Tank) d.data();
                            var f = t.volume().faces();
                            Vec3 min = f.get(0).b(), max = f.get(1).c(), dir = t.fill().vector();
                            double delta = 1 - d.fill();
                            pose.translate(
                                    dir.x() < 0
                                            ? delta * max.x() / 16
                                            : dir.x() > 0 ? delta * min.x() / 16 : 0,
                                    dir.y() < 0
                                            ? delta * max.y() / 16
                                            : dir.y() > 0 ? delta * min.y() / 16 : 0,
                                    dir.z() < 0
                                            ? delta * max.z() / 16
                                            : dir.z() > 0 ? delta * min.z() / 16 : 0);
                            pose.scale(
                                    dir.x() != 0 ? (float) d.fill() : 1,
                                    dir.y() != 0 ? (float) d.fill() : 1,
                                    dir.z() != 0 ? (float) d.fill() : 1);
                            int glow = stack.getFluid().getFluidType().getLightLevel(stack);
                            int illumination =
                                    LightTexture.pack(
                                            Math.max(glow, LightTexture.block(packed)),
                                            LightTexture.sky(packed));
                            mesh(
                                    t.volume(),
                                    pose.last(),
                                    buffers.getBuffer(
                                            RenderType.entityTranslucent(
                                                    TextureAtlas.LOCATION_BLOCKS)),
                                    m,
                                    illumination,
                                    overlay,
                                    fluid.getTintColor(stack),
                                    sprite,
                                    t.surface() ? -1 : t.fill().ordinal());
                        }
                        case DISPLAY ->
                                PatExtras.panel(d, visual, pose, buffers, packed, owner, tick);
                        case EFFECT -> PatExtras.emit(d, owner, tick);
                    }
                } finally {
                    pose.popPose();
                }
            }
        } finally {
            depth--;
        }
    }

    static void mesh(
            PatMesh mesh,
            PoseStack.Pose pose,
            VertexConsumer out,
            PatScene.Surface m,
            int light,
            int overlay,
            int color,
            TextureAtlasSprite sprite,
            int omit) {
        double angle = Math.toRadians(m.angle()), c = Math.cos(angle), s = Math.sin(angle);
        int face = -1;
        for (var f : mesh.faces()) {
            if (++face == omit) continue;
            Vec3 n = mesh.normal(face);
            if (n == Vec3.ZERO) continue;
            for (int i = 0; i < 4; i++) {
                Vec3 p = f.point(i);
                var mapped = m.map(f.u(i), f.v(i), c, s);
                float u = (float) mapped.u(), v = (float) mapped.v();
                if (sprite != null) {
                    u = sprite.getU(u);
                    v = sprite.getV(v);
                }
                out.addVertex(pose, (float) p.x() / 16, (float) p.y() / 16, (float) p.z() / 16)
                        .setColor(color)
                        .setUv(u, v)
                        .setOverlay(overlay)
                        .setLight(light)
                        .setNormal(pose, (float) n.x(), (float) n.y(), (float) n.z());
            }
        }
    }
}
