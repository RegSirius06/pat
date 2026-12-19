package patgui;

import java.util.*;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import com.mojang.math.Axis;
import pat.PatTimeline;
import pat.PatTransform.Vec3;

final class SceneView {
    final PatTimeline scene;
    private final Map<String,Optional<net.minecraft.world.level.block.entity.BlockEntity>> decorations=new HashMap<>();
    private final Map<String,Optional<net.minecraft.world.entity.LivingEntity>> figures=new HashMap<>();
    private void figure(GuiGraphics g,String id,int x,int y){
        var level=Minecraft.getInstance().level;
        if(level==null)return;
        var entity=figures.computeIfAbsent(id,key->BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.parse(key))
                .filter(type->BuiltInRegistries.ENTITY_TYPE.getKey(type).getNamespace().equals("minecraft"))
                .map(type->type.create(level)).filter(net.minecraft.world.entity.LivingEntity.class::isInstance)
                .map(net.minecraft.world.entity.LivingEntity.class::cast)).orElse(null);
        if(entity==null)return;
        entity.tickCount=(int)tick;
        var rotation=new org.joml.Quaternionf().rotateZ((float)Math.PI).rotateX(.27f).rotateY((float)angle);
        net.minecraft.client.gui.screens.inventory.InventoryScreen.renderEntityInInventory(g,x,y,(float)(zoom*.8),
                new org.joml.Vector3f(),rotation,null,entity);
    }
    private double tick,angle=.58,zoom=23,pan,speed=1;
    private int hidden;
    private long clock;
    private boolean playing=true;
    SceneView(PatTimeline scene){this.scene=scene;}
    private void layer(){
        int layers=0;
        for(var event:scene.events())layers|=1<<event.layer();
        int remaining=hidden==0?layers&~1:layers&~(hidden|(hidden-1));
        hidden=Integer.lowestOneBit(remaining);
    }
    private void seek(int n){playing=false;tick=n;}
    private int u(Vec3 p){return (int)Math.round(210+pan+zoom*(p.x()*Math.cos(angle)+p.z()*Math.sin(angle)));}
    private double depth(Vec3 p){return p.z()*Math.cos(angle)-p.x()*Math.sin(angle);}
    private int v(Vec3 p,int y){return (int)Math.round(y+47+zoom*(depth(p)*.5-p.y()*.866));}
    private static <T extends Comparable<T>> BlockState apply(BlockState state,Property<T> p,String text){
        return p.getValue(text).map(x->state.setValue(p,x)).orElse(state);
    }
    private void block(GuiGraphics g,String data,int x,int y){
        var mc=Minecraft.getInstance();
        String[] parts=data.split("\\[",2);
        var state=BuiltInRegistries.BLOCK.get(ResourceLocation.parse(parts[0])).defaultBlockState();
        if(parts.length==2)for(String spec:parts[1].replace("]","").split(",")){
            String[] kv=spec.split("=",2);
            var prop=state.getBlock().getStateDefinition().getProperty(kv[0]);
            if(prop!=null&&kv.length==2)state=apply(state,prop,kv[1]);
        }
        var pose=g.pose();
        pose.pushPose();
        try{
            pose.translate(x,y,30);
            pose.scale((float)zoom,(float)-zoom,(float)zoom);
            pose.mulPose(Axis.XP.rotationDegrees(30));
            pose.mulPose(Axis.YP.rotation((float)angle));
            pose.translate(-.5,-.5,-.5);
            var provider=mc.renderBuffers().bufferSource();
            if(state.getRenderShape()!=net.minecraft.world.level.block.RenderShape.ENTITYBLOCK_ANIMATED)
                mc.getBlockRenderer().renderSingleBlock(state,pose,provider,LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY);
            if(state.getBlock() instanceof net.minecraft.world.level.block.EntityBlock factory
                    &&parts[0].startsWith("minecraft:")){
                var snapshot=state;
                var decoration=decorations.computeIfAbsent(data,key->Optional.ofNullable(
                    factory.newBlockEntity(net.minecraft.core.BlockPos.ZERO,snapshot))).orElse(null);
                if(decoration!=null&&!decoration.hasLevel())
                    mc.getBlockEntityRenderDispatcher().renderItem(decoration,pose,provider,LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY);
            }
        }finally{pose.popPose();}
    }
    void draw(ManualScreen screen,GuiGraphics g,int y){
        long now=Util.getMillis();
        var mc=Minecraft.getInstance();
        if(playing){
            double old=tick;
            tick+=Math.clamp(now-(clock==0?now:clock),0L,100L)*speed/50;
            if(tick>=scene.length()){tick%=scene.length();old=-1;}
            for(String id:scene.sounds(old,tick,hidden))
                BuiltInRegistries.SOUND_EVENT.getOptional(ResourceLocation.parse(id)).ifPresent(s->
                    mc.getSoundManager().play(SimpleSoundInstance.forUI(s,1)));
        }
        clock=now;
        g.fill(123,y,301,y+94,0xff152936);
        screen.clip(g,123,y,301,y+94);
        try{
            var events=new ArrayList<>(scene.frame(tick,hidden));
            events.sort(Comparator.comparingDouble(e->depth(e.at(tick))));
            for(var e:events){
                var pos=e.at(tick);int x=u(pos),b=v(pos,y);
                String data=e.data();
                switch(e.kind()){
                    case BLOCK->{block(g,data,x,b);screen.sceneHit(x-9,b-9,y,data.split("\\[",2)[0]);}
                    case ENTITY->figure(g,data,x,b);
                    case ITEM->{
                        var a=data.split("\\*");
                        var key=a[0];
                        var item=new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(key)),a.length>1?Integer.parseInt(a[1]):1);
                        g.renderItem(item,x-8,b-8);g.renderItemDecorations(mc.font,item,x-8,b-8);
                        screen.sceneHit(x-9,b-9,y,key);
                    }
                    case LINE,ARROW->{
                        for(int i=0;i<32;i++){
                            var point=e.from().add(e.to().subtract(e.from()).times(i/31d));
                            int a=u(point),c=v(point,y);g.fill(a,c,a+2,c+2,0xffffda54);
                        }
                        if(e.kind()==PatTimeline.Kind.ARROW)g.fill(x-2,b-2,x+3,b+3,-1);
                    }
                    case PARTICLE->{
                        if(!PatControls.disabled("particles.off"))for(int i=0;i<6;i++){
                            double a=i*Math.PI/3,r=12*(tick-e.start())/(e.end()-e.start());
                            int px=x+(int)(r*Math.cos(a)),py=b+(int)(r*Math.sin(a));
                            g.fill(px-1,py-1,px+1,py+1,0xffffbc34);
                        }
                    }
                    case PROCESS->{
                        var recipe=screen.book.demonstrations.get(data);
                        if(recipe==null)continue;
                        double fraction=(tick-e.start())/(e.end()-e.start());
                        Panel.meter(g,x-26,b+9,52,6,0xff7be5bc,fraction,false);
                        for(var slot:recipe.slots()){
                            boolean out=slot.role()==pat.PatProcess.Role.OUTPUT;
                            if(!out&&slot.role()!=pat.PatProcess.Role.INPUT||slot.medium()!=pat.PatProcess.Medium.ITEM)continue;
                            String key=slot.alternative((long)(tick*50));
                            var stack=screen.book.item(key,slot.amount());
                            int posX=x+(out?10:-26);
                            g.renderItem(stack,posX,b-8);g.renderItemDecorations(mc.font,stack,posX,b-8);
                            screen.sceneHit(posX,b-8,y,key);
                        }
                    }
                    case HIGHLIGHT->Panel.frame(g,x-13,b-13,26,26,0xff80ffd4);
                    case DISPLAY,LABEL->screen.text(g,Manual.tr(data),e.kind()==PatTimeline.Kind.LABEL?127:x,
                            e.kind()==PatTimeline.Kind.LABEL?y+4:b,170,-1);
                    default->{}
                }
            }
            g.flush();
        }finally{g.disableScissor();}
        Panel.meter(g,123,y+94,178,6,0xff53ccae,tick/scene.length(),false);
        screen.scrub(y+94,f->seek(Math.min(scene.length()-1,(int)(f*scene.length()))));
        int a=y+101;
        screen.button(g,123,a,20,"|<",()->seek(0));
        screen.button(g,145,a,20,"<",()->seek(scene.step(tick,-1)));
        screen.button(g,167,a,26,playing?"II":">",()->playing=!playing);
        screen.button(g,195,a,20,">|",()->seek(scene.step(tick,1)));
        screen.button(g,217,a,40,speed+"×",()->speed=speed>=4?.5:speed*2);
        screen.button(g,259,a,42,hidden==0?"L +":"L "+Integer.numberOfTrailingZeros(hidden),this::layer);
        screen.button(g,123,a+16,27,"↶",()->angle-=.3);
        screen.button(g,152,a+16,27,"↷",()->angle+=.3);
        screen.button(g,181,a+16,27,"+",()->zoom=Math.min(48,zoom+3));
        screen.button(g,210,a+16,27,"−",()->zoom=Math.max(9,zoom-3));
        screen.button(g,239,a+16,27,"←",()->pan=Math.max(-90,pan-8));
        screen.button(g,268,a+16,27,"→",()->pan=Math.min(90,pan+8));
    }
}
