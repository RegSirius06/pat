package pat.neoforge;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Matrix4f;

@EventBusSubscriber(modid="pat",value=Dist.CLIENT)
public final class PatSky {
    /** All angles in radians. Plane and body transforms are evaluated from the consumer's clock. */
    public record Body(ResourceLocation texture,float radius,float opacity,float yaw,float pitch,float roll,
                       float x,float z,int sides) {
        public Body {
            if(!(radius>0&&radius<=1024)||sides<0||sides>256)throw new IllegalArgumentException("Invalid body");
        }
    }
    public record Frame(float tilt,float spin,float stars,java.util.List<Body> bodies) {
        public Frame{bodies=java.util.List.copyOf(bodies);}
    }
    public interface Provider {
        Frame sample(ClientLevel level,float partial);
        default Vec3 tint(ClientLevel level,float partial,Vec3 base){return base;}
        default float light(ClientLevel level,float partial,float base){return base;}
    }
    private static final java.util.Map<ResourceLocation,Provider> skies=new java.util.concurrent.ConcurrentHashMap<>();
    public static void register(ResourceLocation dimension,Provider provider){
        if(skies.putIfAbsent(dimension,provider)!=null)throw new IllegalArgumentException("Duplicate sky "+dimension);
    }
    /** Star-shaped boundary coordinates around the texture centre, in [-1,1]. */
    public record Vertex(float x,float z){
        public Vertex{if(!(Math.abs(x)<=1&&Math.abs(z)<=1))throw new IllegalArgumentException("Sky boundary");}
    }
    private static final java.util.Map<ResourceLocation,java.util.List<Vertex>> outlines=new java.util.concurrent.ConcurrentHashMap<>();
    public static void outline(ResourceLocation texture,java.util.List<Vertex> polygon){
        if(polygon.size()<3||polygon.size()>256||outlines.putIfAbsent(texture,java.util.List.copyOf(polygon))!=null)
            throw new IllegalArgumentException("Duplicate or invalid outline "+texture);
    }
    public static Provider find(ClientLevel level){return level==null?null:skies.get(level.dimension().location());}
    @SubscribeEvent public static void fog(ViewportEvent.ComputeFogColor e){
        var world=Minecraft.getInstance().level;
        if(find(world)==null||e.getCamera().getFluidInCamera()!=FogType.NONE)return;
        Vec3 color=find(world).tint(world,(float)e.getPartialTick(),new Vec3(e.getRed(),e.getGreen(),e.getBlue()));
        color=PatWeather.fog(world,color);
        e.setRed((float)color.x);e.setGreen((float)color.y);e.setBlue((float)color.z);
    }
    private static void disc(Matrix4f matrix,ResourceLocation image,float r,float opacity,int sides){
        if(opacity<=0)return;
        RenderSystem.setShaderColor(1,1,1,opacity);
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0,image);
        var outline=outlines.get(image);
        if(outline!=null){
            var fan=Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLE_FAN,DefaultVertexFormat.POSITION_TEX);
            fan.addVertex(matrix,0,90,0).setUv(.5f,.5f);
            for(int i=0;i<=outline.size();i++){
                var p=outline.get(i%outline.size());
                fan.addVertex(matrix,r*p.x,90,r*p.z).setUv(.5f+.5f*p.x,.5f+.5f*p.z);
            }
            BufferUploader.drawWithShader(fan.buildOrThrow());return;
        }
        if(sides>=3){
            var fan=Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLE_FAN,DefaultVertexFormat.POSITION_TEX);
            fan.addVertex(matrix,0,90,0).setUv(.5f,.5f);
            for(int i=0;i<=sides;i++){
                double a=2*Math.PI*i/sides;
                float x=(float)Math.cos(a),z=(float)Math.sin(a);
                fan.addVertex(matrix,r*x,90,r*z).setUv(.5f+.5f*x,.5f+.5f*z);
            }
            BufferUploader.drawWithShader(fan.buildOrThrow());return;
        }
        var b=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX);
        b.addVertex(matrix,-r,90,-r).setUv(0,0);
        b.addVertex(matrix,r,90,-r).setUv(1,0);
        b.addVertex(matrix,r,90,r).setUv(1,1);
        b.addVertex(matrix,-r,90,r).setUv(0,1);
        BufferUploader.drawWithShader(b.buildOrThrow());
    }
    public static void draw(ClientLevel w,Matrix4f view,Matrix4f projection,VertexBuffer stars,float partial,Runnable fog){
        var frame=find(w).sample(w,partial);
        var plane=new Matrix4f(view).rotateY((float)-Math.PI/2).rotateZ(frame.tilt);
        try{
            RenderSystem.defaultBlendFunc();
            FogRenderer.setupNoFog();
            if(frame.stars>.01f){
                RenderSystem.setShaderColor(.9f,.94f,1,frame.stars);
                stars.bind();
                try{stars.drawWithShader(new Matrix4f(plane).rotateX(frame.spin),projection,GameRenderer.getPositionShader());}
                finally{VertexBuffer.unbind();}
            }
            for(var body:frame.bodies){
                var matrix=new Matrix4f(plane).rotateY(body.yaw).rotateX(body.pitch).rotateZ(body.roll).translate(body.x,0,body.z);
                disc(matrix,body.texture,body.radius,body.opacity,body.sides);
            }
            PatWeather.draw(w,view,partial);
        }finally{
            RenderSystem.setShaderColor(1,1,1,1);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.depthMask(true);
            fog.run();
        }
    }
}
