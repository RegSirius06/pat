package pat.neoforge;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.model.data.ModelData;
import pat.PatAssembly;
import pat.PatStructure;
import pat.PatTransform.Vec3;
import pat.PatAssets.Key;
import pat.PatTransform.Affine;

import java.util.*;
import java.util.function.Function;

/** Optional physical-client adapter for standalone, baked PATM/JSON parts. */
public final class PatAssemblyRenderer {
    private final ModelBlockRenderer renderer;
    private final Map<Key,ModelResourceLocation> locations;

    public static ModelResourceLocation location(Key key) {
        return ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath(key.namespace(),key.path()));
    }

    public PatAssemblyRenderer(ModelBlockRenderer renderer, Collection<Key> keys) {
        this.renderer = Objects.requireNonNull(renderer);
        var ids = new HashMap<Key,ModelResourceLocation>();
        for (Key key : keys) ids.put(key,location(key));
        locations = Map.copyOf(ids);
    }

    /** Render saved ordinary block models with their original material and block-state properties. */
    public static void renderBlocks(PatAssembly.Frame<net.minecraft.world.level.block.state.BlockState> frame,
                                    PoseStack stack, net.minecraft.client.renderer.MultiBufferSource buffers,
                                    int light, int overlay) {
        var dispatcher = Minecraft.getInstance().getBlockRenderer();
        frame.draw((state,pose) -> {
            stack.pushPose();
            try {
                stack.mulPose(PatRigRenderer.toBlockMatrix(pose));
                dispatcher.renderSingleBlock(state,stack,buffers,light,overlay,ModelData.EMPTY,null);
            } finally { stack.popPose(); }
        });
    }

    public void render(PatAssembly.Frame<Key> frame, PoseStack stack, Function<Key,VertexConsumer> buffers,
                       int light, int overlay) {
        frame.draw((key,pose) -> part(key,pose,stack,buffers.apply(key),light,overlay));
    }

    /** Progress from PatAssembly.Frame. Decreasing progress retraces the same path. */
    public void decorations(List<PatStructure.Decoration> plan, double progress, Affine root, PoseStack stack,
                            Function<Key,VertexConsumer> buffers,int light,int overlay) {
        if(!Double.isFinite(progress))throw new IllegalArgumentException("Invalid assembly progress");
        Vec3 center=new Vec3(8,8,8);
        for(var piece:plan) {
            double t=Math.min(1,progress*(plan.size()+2.0)/3-piece.order()/3.0);
            if(t<=0)continue;
            double f=t*t*(3-2*t);
            var matrix=root.multiply(piece.matrix());
            if(f<1)matrix=matrix.multiply(Affine.scale(Vec3.ONE.times(f)).around(center));
            part(piece.model(),matrix,stack,buffers.apply(piece.model()),light,overlay);
        }
    }

    public void part(Key key, Affine pose, PoseStack stack, VertexConsumer buffer, int light, int overlay) {
        var id = locations.get(key);
        if (id == null) throw new IllegalArgumentException("Unregistered assembly model " + key);
        var model = Minecraft.getInstance().getModelManager().getModel(id);
        stack.pushPose();
        try {
            stack.mulPose(PatRigRenderer.toBlockMatrix(pose));
            renderer.renderModel(stack.last(),buffer,null,model,1,1,1,light,overlay,ModelData.EMPTY,null);
        } finally {
            stack.popPose();
        }
    }
}
