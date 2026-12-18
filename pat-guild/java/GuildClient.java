package patguild;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import patgui.*;

@EventBusSubscriber(modid="patguild",value=Dist.CLIENT)
public final class GuildClient implements PatOverlay.Provider {
    private static final ResourceLocation ID=ResourceLocation.parse("patguild:bench");
    private static final double[] history=new double[56];
    private static boolean installed;
    private static int tick;
    private static boolean bench(ItemStack item) { return BuiltInRegistries.ITEM.getKey(item.getItem()).equals(ID); }
    private static boolean held(LocalPlayer player) { return bench(player.getMainHandItem()); }
    static double[] samples() { return history; }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if(!installed) { PatOverlay.put(ID,new GuildClient()); installed=true; }
        var mc=Minecraft.getInstance();
        if(mc.player==null || mc.isPaused() || ++tick%4!=0) return;
        System.arraycopy(history,1,history,0,history.length-1);
        history[history.length-1]=mc.player.getHealth()/mc.player.getMaxHealth();
    }
    @Override public PatOverlay.Hud hud(LocalPlayer p) {
        if(!held(p)) return null;
        var text=Component.empty().append(PatOverlay.glyph(ResourceLocation.parse("patguild:meter"),0xe000))
            .append(" ").append(Component.translatable("patguild.health")).append(" "+Math.round(p.getHealth()));
        return new PatOverlay.Hud(PatOverlay.Anchor.TOP_LEFT,text,p.getHealth()/p.getMaxHealth(),0xff60dfbd,history);
    }
    @Override public PatOverlay.Effect effect(LocalPlayer p) {
        return held(p) && p.getHealth()<p.getMaxHealth()*.3 ? new PatOverlay.Effect(0xff572b,.7,true):null;
    }
    @Override public List<Component> tooltip(ItemStack stack) {
        return bench(stack)?List.of(Component.translatable("patguild.help"),PatOverlay.sparkline(history,0x55decf)):List.of();
    }
    @Override public Iterable<PatOverlay.Ghost> plan(LocalPlayer p) {
        if(!held(p) || !(Minecraft.getInstance().hitResult instanceof BlockHitResult hit)
             || hit.getType()!=net.minecraft.world.phys.HitResult.Type.BLOCK) return List.of();
        var center=hit.getBlockPos().relative(hit.getDirection());
        List<PatOverlay.Ghost> cells=new ArrayList<>();
        for(int x=-1;x<=1;x++) for(int z=-1;z<=1;z++)
            cells.add(new PatOverlay.Ghost(center.offset(x,0,z),x==0 && z==0 ?
                BuiltInRegistries.BLOCK.get(ID):Blocks.COPPER_BLOCK));
        return cells;
    }
    @Override public PatOverlay.Motion pose(RenderHandEvent e) {
        if(!bench(e.getItemStack())) return null;
        float t=(float)Math.sin(Math.PI*e.getSwingProgress());
        return new PatOverlay.Motion(-.02f,-.08f*t,-.08f*t,-24*t,12*t,8*t);
    }
    @SubscribeEvent public static void key(InputEvent.Key e) {
        var mc=Minecraft.getInstance();
        if(e.getAction()!=1 || e.getKey()!=296 || mc.player==null || mc.screen!=null || !held(mc.player)) return;
        var pages=new ArrayList<PatGuide.Page>();
        for(String k:List.of("job","tray","plan","health")) pages.add(new PatGuide.Page(
            Component.translatable("patguild.guide"),Component.translatable("patguild."+k),
            mc.player.getMainHandItem().copy(),Component.translatable("patguild."+k+".body")));
        for(int level=1;level<=5;level++) pages.add(new PatGuide.Page(Component.translatable("patgui.trade"),
            Component.translatable("patguild.level",level),new ItemStack(Items.EMERALD),
            Component.translatable("patguild.level."+level)));
        mc.setScreen(new PatGuide(null,Component.translatable("block.patguild.bench"),pages));
    }
}
