package pat.neoforge;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix4f;
import pat.PatRig;
import pat.PatAnimation;
import pat.PatTransform.Affine;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/** Client-only helper for rendering named baked model parts of a declarative PAT rig.
 * The consumer owns render bounds, render layer, lighting, block entities and gameplay.
 */
public final class PatRigRenderer {
    private final ModelBlockRenderer renderer;
    private final PatRig rig;
    private final Map<String, ModelResourceLocation> models;

    public PatRigRenderer(ModelBlockRenderer renderer, PatRig rig) {
        this.renderer = renderer;
        this.rig = rig;
        this.models = modelLocations(rig);
    }

    /** Register these models in ModelEvent.RegisterAdditional before model baking. */
    public static Map<String, ModelResourceLocation> modelLocations(PatRig rig) {
        var result = new LinkedHashMap<String, ModelResourceLocation>();
        rig.models().forEach((name, id) -> result.put(name, ModelResourceLocation.standalone(
                ResourceLocation.fromNamespaceAndPath(id.namespace(), id.path()))));
        return Collections.unmodifiableMap(result);
    }

    /** Render a player directly; the consumer supplies its mount/root and current fractional tick. */
    public void render(PatAnimation animation, Affine root, double now, PoseStack stack, VertexConsumer buffer,
                       int light, int overlay) {
        if(animation.rig()!=rig)throw new IllegalArgumentException("Animation player belongs to a different rig");
        render(animation.pose(root,now),stack,buffer,light,overlay);
    }

    /** Caller chooses the vertex buffer (e.g. solid block sheet for opaque parts). */
    public void render(Map<String, Affine> transforms, PoseStack stack, VertexConsumer buffer,
                       int light, int overlay) {
        renderLayers(transforms,stack,name->buffer,light,overlay);
    }

    /** Choose buffers per part. For mixed materials put opaque/cutout/translucent geometry in separate parts. */
    public void renderLayers(Map<String,Affine> transforms, PoseStack stack,
                             Function<String,VertexConsumer> buffers, int light,int overlay) {
        Objects.requireNonNull(buffers,"buffers");
        if (!transforms.keySet().equals(models.keySet())) throw new IllegalArgumentException("Pose parts do not match renderer rig");
        var manager = Minecraft.getInstance().getModelManager();
        for (var entry : transforms.entrySet()) {
            // Do not keep stale baked models or atlas sprites across F3+T.
            var model = manager.getModel(models.get(entry.getKey()));
            stack.pushPose();
            try {
                stack.mulPose(toBlockMatrix(entry.getValue()));
                renderer.renderModel(stack.last(), Objects.requireNonNull(buffers.apply(entry.getKey()),"part buffer"), null, model, 1, 1, 1,
                        light, overlay, ModelData.EMPTY, null);
            } finally {
                stack.popPose();
            }
        }
    }

    /** Baked vertices use blocks; PAT uses 16 units/block. Only translation changes units. */
    public static Matrix4f toBlockMatrix(Affine a) {
        return new Matrix4f()
                .m00((float) a.m00()).m10((float) a.m01()).m20((float) a.m02()).m30((float) (a.m03() / 16))
                .m01((float) a.m10()).m11((float) a.m11()).m21((float) a.m12()).m31((float) (a.m13() / 16))
                .m02((float) a.m20()).m12((float) a.m21()).m22((float) a.m22()).m32((float) (a.m23() / 16));
    }
}
