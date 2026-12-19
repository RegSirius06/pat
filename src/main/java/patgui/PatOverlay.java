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
    public enum Meter { RIGHT,LEFT,UP,DOWN,RING,NEEDLE,COMPASS,DIGITS }
    public record Hud(Anchor anchor,Component label,double value,int color,double[] samples,Meter meter) {
        public Hud(Anchor anchor,Component label,double value,int color,double[] samples){this(anchor,label,value,color,samples,Meter.RIGHT);}
    }
    static List<String> names(){return sources.keySet().stream().map(Object::toString).toList();}
    public static void gauge(net.minecraft.client.gui.GuiGraphics g,int x,int y,int w,int h,int color,double raw,Meter meter){
        double v=PatLayout.fraction(raw);
        g.fill(x,y,x+w,y+h,0xff0a121e);
        if(meter==Meter.DIGITS){
            g.drawCenteredString(Minecraft.getInstance().font,Math.round(v*100)+"%",x+w/2,y+(h-8)/2,color);return;
        }
        if(meter.ordinal()<4){
            int dx=(int)Math.round(v*(w-2)),dy=(int)Math.round(v*(h-2));
            switch(meter){
                case RIGHT->g.fill(x+1,y+1,x+1+dx,y+h-1,color);
                case LEFT->g.fill(x+w-1-dx,y+1,x+w-1,y+h-1,color);
                case UP->g.fill(x+1,y+h-1-dy,x+w-1,y+h-1,color);
                case DOWN->g.fill(x+1,y+1,x+w-1,y+1+dy,color);
                default->{}
            }
            return;
        }
        int cx=x+w/2,cy=y+h/2,r=Math.min(w,h)/2-2;
        double start=meter==Meter.NEEDLE?Math.PI*.78:-Math.PI*.5;
        double arc=meter==Meter.NEEDLE?Math.PI*1.44:Math.PI*2;
        for(int i=0;i<60;i++){
            double a=start+arc*i/60;
            int u=cx+(int)Math.round(r*Math.cos(a)),b=cy+(int)Math.round(r*Math.sin(a));
            int c=meter==Meter.RING&&i<60*v?color:i%15==0?-1:0xff405267;
            g.fill(u,b,u+2,b+2,c);
        }
        if(meter!=Meter.RING)for(int i=0;i<=r;i++){
            double a=start+arc*v;
            int u=cx+(int)Math.round(i*Math.cos(a)),b=cy+(int)Math.round(i*Math.sin(a));g.fill(u,b,u+2,b+2,color);
        }
    }
    public record Readout(Component title,String body) {}
    public record Effect(int rgb,double strength,boolean pulse,double shake,boolean blur,boolean frost,boolean grime,double distortion) {
        public Effect(int rgb,double strength,boolean pulse,double shake,boolean blur,boolean frost,boolean grime){
            this(rgb,strength,pulse,shake,blur,frost,grime,0);
        }
        public Effect(int rgb,double strength,boolean pulse){this(rgb,strength,pulse,0,false,false,false);}
    }
    @SubscribeEvent public static void lens(ViewportEvent.ComputeFov event){
        var mc=Minecraft.getInstance();
        if(!event.usedConfiguredFov()||mc.player==null||PatControls.disabled("lens.off")||PatControls.disabled("effects.off"))return;
        double amount=0;
        for(var provider:sources.values()){
            var effect=provider.effect(mc.player);
            if(effect!=null)amount=Math.max(amount,PatLayout.fraction(effect.distortion()));
        }
        if(amount>0)event.setFOV(event.getFOV()*(1+.045*amount*Math.sin(mc.player.tickCount*.17)));
    }
    @SubscribeEvent public static void shake(ViewportEvent.ComputeCameraAngles event){
        var mc=Minecraft.getInstance();
        if(mc.player==null||PatControls.disabled("shake.off")||PatControls.disabled("effects.off")||mc.isPaused())return;
        double amplitude=0;
        for(var p:sources.values()){var fx=p.effect(mc.player);if(fx!=null)amplitude=Math.max(amplitude,PatLayout.fraction(fx.shake()));}
        if(amplitude>0)event.setRoll(event.getRoll()+(float)(amplitude*Math.sin(net.minecraft.Util.getMillis()*.035)*2));
    }
    public enum Switch { TOGGLE, LEVER }
    public record Decoration(ItemStack icon,ResourceLocation image,Switch control,boolean selected) {}
    public record Display(BlockPos origin,pat.PatSurface surface,Map<String,Component> labels,
                          Map<String,Double> levels,Map<String,double[]> series,Map<String,Decoration> decorations) {
        public Display(BlockPos origin,pat.PatSurface surface,Map<String,Component> labels){this(origin,surface,labels,Map.of(),Map.of());}
        public Display(BlockPos origin,pat.PatSurface surface,Map<String,Component> labels,Map<String,Double> levels,Map<String,double[]> series){
            this(origin,surface,labels,levels,series,Map.of());
        }
    }
    public record Flow(String medium,List<net.minecraft.world.phys.Vec3> path,double intensity,int argb,ItemStack stack,
                       pat.PatRoute.Style style,int endColor,ResourceLocation texture,pat.PatRoute route) {
        public Flow(String medium,List<net.minecraft.world.phys.Vec3> path,double intensity,int argb,ItemStack stack){
            this(medium,path,intensity,argb,stack,stack.isEmpty()?pat.PatRoute.Style.ARROW:pat.PatRoute.Style.ITEM,0xffffffff,null);
        }
        public Flow(String medium,List<net.minecraft.world.phys.Vec3> path,double intensity,int argb,ItemStack stack,
                    pat.PatRoute.Style style,int endColor,ResourceLocation texture){
            this(medium,path,intensity,argb,stack,style,endColor,texture,null);
        }
        public Flow{
            path=List.copyOf(path);
            if(!Double.isFinite(intensity)||medium.isBlank()||path.size()<2||path.size()>1024)throw new IllegalArgumentException("Invalid flow");
            route=new pat.PatRoute(path.stream().map(p->new pat.PatTransform.Vec3(p.x,p.y,p.z)).toList());
        }
    }
    public record Ghost(BlockPos pos,Block expected,pat.PatBlueprint.Status status) {
        public Ghost(BlockPos pos,Block expected){this(pos,expected,null);}
    }
    public record Motion(float x,float y,float z,float pitch,float yaw,float roll) {}
    public interface Provider {
        default PatTheme theme(LocalPlayer player){return PatTheme.PAPER;}
        default Iterable<pat.PatPacking.Rect> reserved(LocalPlayer player){return List.of();}
        default ItemStack icon(LocalPlayer player,int index){return ItemStack.EMPTY;}
        default Hud hud(LocalPlayer player) { return null; }
        default List<Hud> instruments(LocalPlayer p){Hud h=hud(p);return h==null?List.of():List.of(h);}
        default Readout readout(LocalPlayer p){return null;}
        default Effect effect(LocalPlayer player) { return null; }
        default List<Component> tooltip(ItemStack stack) { return List.of(); }
        default Iterable<Flow> flows(LocalPlayer player){return List.of();}
        default Iterable<Display> displays(LocalPlayer p){return List.of();}
        default Iterable<Ghost> plan(LocalPlayer player) { return List.of(); }
        default Motion handPose(ItemStack stack,InteractionHand hand,float swing){return null;}
        default Motion pose(RenderHandEvent event) {return handPose(event.getItemStack(),event.getHand(),event.getSwingProgress());}
    }
    private static final Map<ResourceLocation,Provider> sources=new LinkedHashMap<>();
    public static void put(ResourceLocation id,Provider provider) {
        if(sources.putIfAbsent(Objects.requireNonNull(id),Objects.requireNonNull(provider))!=null)
            throw new IllegalArgumentException("Duplicate overlay "+id);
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
        var player=Minecraft.getInstance().player;
        for(var provider:sources.values()) for(var tip:provider.tooltip(e.getItemStack())){
            var theme=player==null?PatTheme.PAPER:provider.theme(player);
            e.getTooltipElements().add(Either.left(theme.apply(tip).copy().withStyle(st->st.getColor()!=null?st:st.withColor(theme.color("highlight",-1)))));
        }
    }
    @SubscribeEvent public static void hud(RenderGuiEvent.Post e) {
        var mc=Minecraft.getInstance();PatControls.frame();
        if(mc.player==null || mc.options.hideGui || sources.isEmpty()||mc.screen instanceof PatControls) return;
        var g=e.getGuiGraphics();
        int w=g.guiWidth(),h=g.guiHeight();
        int[] used=new int[4];
        var packing=new pat.PatPacking(w,Math.max(1,h-38));
        for(var provider:sources.values())for(var box:provider.reserved(mc.player))packing.reserve(box);
        int center=5;
        for(var entry:sources.entrySet()) {
            var provider=entry.getValue();
            String key="pat.hud."+mc.player.getUUID()+"."+entry.getKey()+".";
            if(PatControls.flag(key+"hidden"))continue;
            var theme=provider.theme(mc.player);
            Readout readout=provider.readout(mc.player);
            if(readout!=null){
                int width=Math.min(290,w-8);
                var rows=mc.font.split(Component.literal(readout.body()),width-14);
                int count=Math.min(8,rows.size()),size=21+count*11;
                if(center+size<h-40){
                    var box=packing.place((w-width)/2,center,width,size).orElse(null);
                    if(box!=null){
                    int left=box.x();center=box.y();
                    g.fill(left,center,left+width,center+size,0xe2000000|(theme.color("panel",0)&0xffffff));
                    Panel.frame(g,left,center,width,size,theme.color("highlight",0xff61cdb7));
                    Panel.text(g,mc.font,readout.title(),left+6,center+5,width-12,theme.color("highlight",0xff61cdb7));
                    for(int i=0;i<count;i++)g.drawString(mc.font,rows.get(i),left+6,center+17+11*i,-1,false);
                    center+=size+3;
                    }
                }
            }
            Effect effect=provider.effect(mc.player);
            if(effect!=null&&!PatControls.flag("pat.effects.off")) {
                if(effect.blur()&&!PatControls.disabled("blur.off")){
                    mc.gameRenderer.processBlurEffect(0);
                    mc.getMainRenderTarget().bindWrite(false);
                }
                if(effect.frost()||effect.grime()){
                    var rng=new java.util.Random(531);
                    for(int i=0;i<80*PatLayout.fraction(effect.strength());i++){
                        int px=rng.nextInt(w),py=rng.nextInt(h);
                        if(px>w/5&&px<w*4/5&&py>h/5&&py<h*4/5)continue;
                        int r=1+rng.nextInt(5);
                        g.fill(px-r,py-r,px+r,py+r,effect.frost()?0x6694dcff:0x70503826);
                    }
                }
                double wave=effect.pulse()&&!PatControls.flag("pat.effects.noFlash")?.75+.25*Math.sin(net.minecraft.Util.getMillis()*.004):1;
                int alpha=(int)(124*PatLayout.fraction(effect.strength())*wave);
                for(int i=0;i<12;i++) Panel.frame(g,i,i,w-2*i,h-2*i,((alpha*(12-i)/12)<<24)|(effect.rgb()&0xffffff));
            }
            int index=0;
            for(Hud hud:provider.instruments(mc.player)){
                double level=PatControls.smooth(key+index++,hud.value());
                int id=hud.anchor().ordinal();
                boolean compact=PatControls.flag(key+"compact");
                boolean graph=!compact&&hud.meter().ordinal()<2&&hud.samples()!=null&&hud.samples().length>0;
                boolean dial=!compact&&hud.meter().ordinal()>=2;
                int size=graph?49:compact?17:dial?36:25;
                float scale=Math.clamp(PatControls.value(key+"scale",100),50,200)/100f;
                int sw=Math.round(114*scale),sh=Math.round(size*scale);
                int start=id<2&&center>5&&w<sw*2+310?center:6;
                int x=id%2==0?6:w-sw-6,y=id<2?start+used[id]:h-42-used[id]-sh;

                used[id]+=sh+3;
                x=Math.clamp(x+PatControls.value(key+"x",0),0,Math.max(0,w-sw));
                y=Math.clamp(y+PatControls.value(key+"y",0),0,Math.max(0,h-sh));
                var rect=packing.place(x,y,sw,sh).orElse(null);
                if(rect==null)continue;
                x=rect.x();y=rect.y();
                var icon=provider.icon(mc.player,index-1);
                g.pose().pushPose();
                try{
                    g.pose().translate(x,y,0);g.pose().scale(scale,scale,1);
                    g.fill(0,0,114,size,(Math.clamp(PatControls.value(key+"alpha",219),0,255)<<24)|(theme.color("panel",0)&0xffffff));
                    int inset=0;
                    if(!compact&&!icon.isEmpty()){
                        g.pose().pushPose();
                        try{g.pose().translate(3,dial?10:2,0);g.pose().scale(.75f,.75f,1);g.renderItem(icon,0,0);}
                        finally{g.pose().popPose();}
                        inset=14;
                    }
                    Panel.text(g,mc.font,theme.apply(hud.label()),4+inset,dial?12:4,(dial?73:106)-inset,theme.color("hudText",0xffeaf5ff));
                    if(!compact){
                        if(dial)gauge(g,80,3,30,30,hud.color(),level,hud.meter());
                        else gauge(g,4,15,106,7,hud.color(),level,hud.meter());
                    }
                    if(graph)Panel.graph(g,4,24,106,21,hud.color(),hud.samples());
                }finally{g.pose().popPose();}
            }
        }
    }
    private static void quad(com.mojang.blaze3d.vertex.VertexConsumer vb,org.joml.Matrix4f m,float l,float t,float r,float b,int argb){
        vb.addVertex(m,l,t,-.05f).setColor(argb);vb.addVertex(m,l,b,-.05f).setColor(argb);
        vb.addVertex(m,r,b,-.05f).setColor(argb);vb.addVertex(m,r,t,-.05f).setColor(argb);
    }
    @SubscribeEvent public static void ghosts(RenderLevelStageEvent e) {
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || sources.isEmpty()&&Projection.ghosts().isEmpty()) return;
        var mc=Minecraft.getInstance();
        if(mc.player==null || mc.level==null || mc.options.hideGui) return;
        var origin=e.getCamera().getPosition();
        var buffers=mc.renderBuffers().bufferSource();
        for(var provider:sources.values())for(var display:provider.displays(mc.player)){
            var anchor=display.origin();
            if(anchor.distToCenterSqr(origin)>4096||!mc.level.hasChunkAt(anchor))continue;
            var t=display.surface().transform();
            var pose=e.getPoseStack();
            pose.pushPose();
            try{
                pose.translate(anchor.getX()-origin.x,anchor.getY()-origin.y,anchor.getZ()-origin.z);
                pose.mulPose(new org.joml.Matrix4f(
                    (float)t.m00(),(float)t.m10(),(float)t.m20(),0,
                    (float)t.m01(),(float)t.m11(),(float)t.m21(),0,
                    (float)t.m02(),(float)t.m12(),(float)t.m22(),0,
                    (float)t.m03(),(float)t.m13(),(float)t.m23(),1));
                pose.translate(0,0,-.35);
                var eye=new pat.PatTransform.Vec3(origin.x-anchor.getX(),origin.y-anchor.getY(),origin.z-anchor.getZ());
                var look=mc.player.getLookAngle();
                var hover=display.surface().ray(eye,new pat.PatTransform.Vec3(look.x,look.y,look.z),mc.player.blockInteractionRange()).orElse(null);
                var theme=provider.theme(mc.player);
                for(var c:display.surface().controls()){
                    var label=display.labels().get(c.action());
                    if(label==null)continue;
                    var vb=buffers.getBuffer(RenderType.gui());
                    boolean pressed=hover==c&&mc.options.keyUse.isDown();
                    int color=!c.enabled()?0xff5d6167:pressed?theme.color("selection",0xffffa054):hover==c?theme.color("accent",0xff127e76):theme.color("panel",0xff152936);
                    var matrix=pose.last().pose();
                    int x=c.x(),y=c.y(),r=x+c.width(),b=y+c.height();
                    vb.addVertex(matrix,x,y,0).setColor(color);vb.addVertex(matrix,x,b,0).setColor(color);
                    vb.addVertex(matrix,r,b,0).setColor(color);vb.addVertex(matrix,r,y,0).setColor(color);
                    var level=display.levels().get(c.action());
                    if(level!=null)quad(vb,matrix,x+2,b-5,x+2+(float)((c.width()-4)*PatLayout.fraction(level)),b-2,0xffff9955);
                    var samples=display.series().get(c.action());
                    if(samples!=null)for(int j=0;j<samples.length;j++){
                        float unit=(c.width()-4f)/samples.length;
                        quad(vb,matrix,x+2+j*unit,b-2-(float)PatLayout.fraction(samples[j])*(c.height()-5),x+1+(j+1)*unit,b-1,0xff157470);
                    }
                    var art=display.decorations().get(c.action());
                    int margin=0;
                    if(art!=null){
                        if(art.control()!=null){
                            boolean on=art.selected();
                            quad(vb,matrix,x+2,y+2,x+18,b-2,on?0xff168157:0xff823132);
                            if(art.control()==Switch.TOGGLE)quad(vb,matrix,x+(on?11:3),y+4,x+(on?17:9),b-4,-1);
                            else quad(vb,matrix,x+7,on?y+3:b-8,x+13,on?y+8:b-3,-1);
                            margin=19;
                        }
                        if(art.image()!=null){
                            var image=buffers.getBuffer(RenderType.text(art.image()));
                            int l=x+margin+1,side=Math.min(16,c.height()-2);
                            for(int corner:new int[]{0,2,3,1}){
                                int u=corner%2,v=corner/2;
                                image.addVertex(matrix,l+side*u,y+1+side*v,-.1f).setColor(-1).setUv(u,v).setLight(15728880);
                            }
                            margin+=side+2;
                        }
                        if(art.icon()!=null&&!art.icon().isEmpty()){
                            pose.pushPose();
                            try{
                                pose.translate(x+margin+9,y+c.height()/2f,-1);pose.scale(14,-14,-.5f);
                                mc.getItemRenderer().renderStatic(art.icon(),ItemDisplayContext.GUI,15728880,OverlayTexture.NO_OVERLAY,pose,buffers,mc.level,0);
                            }finally{pose.popPose();}
                            margin+=18;
                        }
                    }
                    label=theme.apply(label);
                    pose.pushPose();
                    pose.translate(0,0,-.15);
                    mc.font.drawInBatch(label,x+margin+(c.width()-margin-mc.font.width(label))/2f,y+(c.height()-9)/2f,
                        -1,false,pose.last().pose(),buffers,net.minecraft.client.gui.Font.DisplayMode.NORMAL,0,15728880);
                    pose.popPose();
                }
            }finally{pose.popPose();}
        }
        int checked=0;
        if(!PatControls.disabled("flows.off"))PatStreams.render(e,sources.values());
        record Layer(Iterable<Ghost> ghosts,PatTheme theme){}
        List<Layer> plans=new ArrayList<>();
        plans.add(new Layer(Projection.ghosts(),PatTheme.PAPER));
        for(var provider:sources.values())plans.add(new Layer(provider.plan(mc.player),provider.theme(mc.player)));
        outer: for(var source:plans) for(var ghost:source.ghosts()) {
            if(++checked>1024) break outer;
            BlockPos pos=ghost.pos();
            if(pos.distToCenterSqr(origin)>4096 || !mc.level.hasChunkAt(pos)) continue;
            var state=mc.level.getBlockState(pos);
            if(ghost.status()==null&&state.is(ghost.expected()))continue;
            var box=new AABB(pos).inflate(.002);
            if(!e.getFrustum().isVisible(box)) continue;
            var status=ghost.status()!=null?ghost.status():(state.canBeReplaced()?pat.PatBlueprint.Status.MISSING:pat.PatBlueprint.Status.WRONG);
            int rgb=source.theme().color("ghost."+status.name(),status.rgb)&0xffffff;
            for(int pass=0;pass<(status==pat.PatBlueprint.Status.ALTERNATE||status==pat.PatBlueprint.Status.WRONG?2:1);pass++)
                LevelRenderer.renderLineBox(e.getPoseStack(),buffers.getBuffer(RenderType.lines()),
                    box.inflate(.035*pass).move(-origin.x,-origin.y,-origin.z),(rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f,.86f);
            if(ghost.status()!=null){
                var pose=e.getPoseStack();pose.pushPose();
                try{
                    pose.translate(pos.getX()+.5-origin.x,pos.getY()+.65-origin.y,pos.getZ()+.5-origin.z);
                    pose.mulPose(e.getCamera().rotation());pose.scale(-.025f,-.025f,.025f);
                    mc.font.drawInBatch(status.icon,-4,-4,0xff000000|rgb,false,pose.last().pose(),buffers,
                            net.minecraft.client.gui.Font.DisplayMode.SEE_THROUGH,0x77000000,15728880);
                } finally{pose.popPose();}
            }
        }
        buffers.endBatch(RenderType.lines());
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
