package patgui;

import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import pat.PatRoute;
import pat.PatRoute.Style;
import java.util.*;

final class PatStreams {
    private static Vec3 vec(pat.PatTransform.Vec3 v){return new Vec3(v.x(),v.y(),v.z());}
    private static Vec3 side(Vec3 axis){return axis.cross(Math.abs(axis.y)>.9?new Vec3(1,0,0):new Vec3(0,1,0)).normalize();}
    private static void line(PoseStack.Pose pose,VertexConsumer v,Vec3 a,Vec3 b,int c,int d){
        var n=b.subtract(a).normalize();
        if(n.lengthSqr()<.5)return;
        v.addVertex(pose,(float)a.x,(float)a.y,(float)a.z).setColor(c).setNormal(pose,(float)n.x,(float)n.y,(float)n.z);
        v.addVertex(pose,(float)b.x,(float)b.y,(float)b.z).setColor(d).setNormal(pose,(float)n.x,(float)n.y,(float)n.z);
    }
    private static void uv(PoseStack.Pose pose,VertexConsumer v,Vec3 p,float u,float t,int color,Vec3 n){
        v.addVertex(pose,(float)p.x,(float)p.y,(float)p.z).setColor(color).setUv(u,t)
          .setOverlay(OverlayTexture.NO_OVERLAY).setLight(15728880).setNormal(pose,(float)n.x,(float)n.y,(float)n.z);
    }
    private static void tube(PoseStack.Pose pose,VertexConsumer v,Vec3 a,Vec3 b,double radius,double phase,int c,int d){
        var axis=b.subtract(a).normalize();
        var u=side(axis).scale(radius);var z=axis.cross(u);
        for(int i=0;i<4;i++){
            var n=u.normalize();
            var l=u.subtract(z);var r=u.add(z);
            float start=(float)-phase,finish=start+(float)b.distanceTo(a);
            uv(pose,v,a.add(l),start,0,c,n);uv(pose,v,a.add(r),start,1,c,n);
            uv(pose,v,b.add(r),finish,1,d,n);uv(pose,v,b.add(l),finish,0,d,n);
            var prior=u;u=z;z=prior.scale(-1);
        }
    }
    static void render(RenderLevelStageEvent e,Iterable<PatOverlay.Provider> sources){
        var mc=Minecraft.getInstance();var origin=e.getCamera().getPosition();
        var pose=e.getPoseStack();var buffers=mc.renderBuffers().bufferSource();
        double time=(mc.level.getGameTime()+e.getPartialTick().getGameTimeDeltaPartialTick(false))/20d;
        int budget=512,seen=0;
        for(var provider:sources)for(var flow:provider.flows(mc.player)){
            if(++seen>512||budget<=0)return;
            if(!(flow.intensity()>0))continue;
            var route=flow.route();var style=flow.style();
            double power=pat.PatLayout.fraction(flow.intensity());
            double phase=PatRoute.phase(time,.5+power*2,route.length());
            double radius=.025+.085*power;
            int first=flow.argb(),last=flow.endColor();
            for(int j=1;j<flow.path().size();j++){
                if(--budget<0)return;
                var start=flow.path().get(j-1);var end=flow.path().get(j);
                if(!e.getFrustum().isVisible(new AABB(start,end).inflate(.5)))continue;
                var a=start.subtract(origin);var b=end.subtract(origin);
                if(Math.min(a.lengthSqr(),b.lengthSqr())>4096)continue;
                int c=PatRoute.mix(first,last,route.atVertex(j-1)/route.length());
                int d=PatRoute.mix(first,last,route.atVertex(j)/route.length());
                if(flow.texture()!=null){
                    tube(pose.last(),buffers.getBuffer(RenderType.entityTranslucent(flow.texture())),a,b,radius,
                        PatRoute.phase(time,.5+power*2,1)-route.atVertex(j-1),c,d);
                }else if(style==Style.LIQUID){
                    var box=new AABB(a,b).inflate(radius);
                    LevelRenderer.addChainedFilledBoxVertices(pose,buffers.getBuffer(RenderType.debugFilledBox()),
                        box.minX,box.minY,box.minZ,box.maxX,box.maxY,box.maxZ,(c>>16&255)/255f,(c>>8&255)/255f,(c&255)/255f,.66f);
                }
                var v=buffers.getBuffer(RenderType.lines());
                var axis=b.subtract(a).normalize();var u=side(axis);var w=axis.cross(u);
                if(style==Style.ARC&&!PatControls.disabled("effects.noFlash")){
                    var prev=a;
                    for(int i=1;i<=8;i++){
                        var next=a.lerp(b,i/8d);
                        if(i!=8)next=next.add(u.scale(radius*Math.sin(i*18+time*11))).add(w.scale(radius*Math.cos(i*13+time*11)));
                        line(pose.last(),v,prev,next,c,d);prev=next;
                    }
                }else line(pose.last(),v,a,b,c,d);
                if(style==Style.ROTOR){
                    var mid=a.lerp(b,.5);
                    double turn=time*(1+power*10);
                    var spoke=u.scale(.18*Math.cos(turn)).add(w.scale(.18*Math.sin(turn)));
                    line(pose.last(),v,mid.subtract(spoke),mid.add(spoke),c,d);
                }
            }
            int markers=style==Style.PARTICLES?6:style==Style.ITEM?1:Math.clamp((int)Math.ceil(route.length()/2),1,16);
            for(int k=0;k<markers;k++){
                var s=route.sample((phase+route.length()*k/markers)%route.length());
                var point=vec(s.point()).subtract(origin);
                if(point.lengthSqr()>4096)continue;
                var axis=vec(s.tangent());var side=side(axis);
                var v=buffers.getBuffer(RenderType.lines());
                var tail=point.subtract(axis.scale(.13+radius));
                line(pose.last(),v,tail,point,first,last);
                if(style==Style.PARTICLES||style==Style.PULSE){
                    LevelRenderer.renderLineBox(pose,v,new AABB(point,point).inflate(radius),1,1,1,.95f);
                }else{
                    for(int sign:new int[]{-1,1})line(pose.last(),v,tail.add(side.scale(sign*.10)),point,first,last);
                }
                if(!flow.stack().isEmpty()){
                    pose.pushPose();
                    try{
                        pose.translate(point.x,point.y,point.z);pose.scale(.35f,.35f,.35f);
                        mc.getItemRenderer().renderStatic(flow.stack(),ItemDisplayContext.FIXED,15728880,OverlayTexture.NO_OVERLAY,pose,buffers,mc.level,0);
                    }finally{pose.popPose();}
                }
            }
        }
    }
}
