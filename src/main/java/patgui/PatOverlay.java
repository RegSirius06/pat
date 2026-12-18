package patgui;

import java.util.*;
import java.util.function.*;
import com.mojang.math.Axis;
import com.mojang.datafixers.util.Either;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import pat.PatLayout;

/** Register once on the physical client. Providers read live, already synchronized client state. */
@EventBusSubscriber(modid="pat",value=Dist.CLIENT)
public final class PatOverlay {
    private PatOverlay() {}
    public enum Anchor { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }
    public record Hud(Anchor anchor,Component label,double value,int color,double[] samples) {}
    public record Effect(int rgb,double strength,boolean pulse) {}
    public record Ghost(BlockPos pos,Block expected) {}
    public record Motion(float x,float y,float z,float pitch,float yaw,float roll) {}
    public interface Provider {
        default Hud hud(LocalPlayer player) { return null; }
        default Effect effect(LocalPlayer player) { return null; }
        default List<Component> tooltip(ItemStack stack) { return List.of(); }
        default Iterable<Ghost> plan(LocalPlayer player) { return List.of(); }
        default Motion pose(RenderHandEvent event) { return null; }
    }
    private static final Map<ResourceLocation,Provider> sources=new LinkedHashMap<>();
    public static void put(ResourceLocation id,Provider provider) {
        sources.put(Objects.requireNonNull(id),Objects.requireNonNull(provider));
    }
    public static void remove(ResourceLocation id) { sources.remove(id); }
    public static Component glyph(ResourceLocation font,int codepoint) {
        return Component.literal(Character.toString(codepoint)).withStyle(style->style.withFont(font));
    }
    public static Component sparkline(double[] data,int rgb) {
        StringBuilder s=new StringBuilder();
        for(int i=Math.max(0,data.length-32);i<data.length;i++)
            s.append((char)(0x2581+Math.round(PatLayout.fraction(data[i])*7)));
        return Component.literal(s.toString()).withColor(rgb);
    }
    @SubscribeEvent public static void tips(RenderTooltipEvent.GatherComponents e) {
        if(e.getItemStack().isEmpty()) return;
        for(var provider:sources.values()) for(var tip:provider.tooltip(e.getItemStack()))
            e.getTooltipElements().add(Either.left(tip));
    }
    @SubscribeEvent public static void hud(RenderGuiEvent.Post e) {
        var mc=Minecraft.getInstance();
        if(mc.player==null || mc.options.hideGui || sources.isEmpty()) return;
        var g=e.getGuiGraphics();
        int w=g.guiWidth(),h=g.guiHeight();
        int[] used=new int[4];
        for(var provider:sources.values()) {
            Effect effect=provider.effect(mc.player);
            if(effect!=null) {
                double wave=effect.pulse()?.75+.25*Math.sin(net.minecraft.Util.getMillis()*.004):1;
                int alpha=(int)(124*PatLayout.fraction(effect.strength())*wave);
                for(int i=0;i<12;i++) Panel.frame(g,i,i,w-2*i,h-2*i,((alpha*(12-i)/12)<<24)|(effect.rgb()&0xffffff));
            }
            Hud hud=provider.hud(mc.player);
            if(hud==null) continue;
            int id=hud.anchor().ordinal(), size=hud.samples()==null?25:49;
            if(used[id]+size>h/2-45) continue;
            int x=(id%2==0)?6:w-120,y=id<2?6+used[id]:h-42-used[id]-size;
            used[id]+=size+3;
            g.fill(x,y,x+114,y+size,0xdb101d2a);
            Panel.text(g,mc.font,hud.label(),x+4,y+4,106,0xffeaf5ff);
            Panel.meter(g,x+4,y+15,106,7,hud.color(),hud.value(),false);
            if(hud.samples()!=null) Panel.graph(g,x+4,y+24,106,21,hud.color(),hud.samples());
        }
    }
    @SubscribeEvent public static void ghosts(RenderLevelStageEvent e) {
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || sources.isEmpty()) return;
        var mc=Minecraft.getInstance();
        if(mc.player==null || mc.level==null || mc.options.hideGui) return;
        var origin=e.getCamera().getPosition();
        var buffers=mc.renderBuffers().bufferSource();
        int checked=0,drawn=0;
        outer: for(var provider:sources.values()) for(var ghost:provider.plan(mc.player)) {
            if(++checked>1024) break outer;
            BlockPos pos=ghost.pos();
            if(pos.distToCenterSqr(origin)>4096 || !mc.level.hasChunkAt(pos)) continue;
            var state=mc.level.getBlockState(pos);
            if(state.is(ghost.expected())) continue;
            var box=new AABB(pos).inflate(.002);
            if(!e.getFrustum().isVisible(box)) continue;
            boolean free=state.canBeReplaced();
            LevelRenderer.renderLineBox(e.getPoseStack(),buffers.getBuffer(RenderType.lines()),
                box.move(-origin.x,-origin.y,-origin.z),free?.15f:1f,free?.95f:.28f,free?.88f:.18f,.86f);
            drawn++;
        }
        if(drawn>0) buffers.endBatch(RenderType.lines());
    }
    @SubscribeEvent public static void hand(RenderHandEvent e) {
        var mc=Minecraft.getInstance();
        if(mc.player==null || e.getItemStack().isEmpty() || e.isCanceled()) return;
        for(var provider:sources.values()) {
            var pose=provider.pose(e);
            if(pose==null) continue;
            boolean left=(mc.player.getMainArm()==HumanoidArm.LEFT)==(e.getHand()==InteractionHand.MAIN_HAND);
            int side=left?-1:1;
            var m=e.getPoseStack();
            m.pushPose();
            try {
                m.translate(side*(.56+pose.x()),-.52-.6*e.getEquipProgress()+pose.y(),-.72+pose.z());
                m.mulPose(Axis.XP.rotationDegrees(pose.pitch()));
                m.mulPose(Axis.YP.rotationDegrees(side*(45+pose.yaw())));
                m.mulPose(Axis.ZP.rotationDegrees(side*pose.roll()));
                mc.getItemRenderer().renderStatic(mc.player,e.getItemStack(),
                    left?ItemDisplayContext.FIRST_PERSON_LEFT_HAND:ItemDisplayContext.FIRST_PERSON_RIGHT_HAND,
                    left,m,e.getMultiBufferSource(),mc.level,e.getPackedLight(),OverlayTexture.NO_OVERLAY,mc.player.getId());
            } finally { m.popPose(); }
            e.setCanceled(true);
            return;
        }
    }
}
