package pat.neoforge;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.joml.Matrix4f;
import java.util.*;
import pat.PatLayout;

@EventBusSubscriber(modid="pat",value=Dist.CLIENT)
public final class PatWeather {
    public record Climate(int cloud,int glow,float coverage,float curtain,float wind,float precipitation,float fog){
        public Climate{
            if(!Float.isFinite(coverage+curtain+wind+precipitation+fog)||coverage<0||coverage>1||curtain<0||curtain>1
                ||precipitation<0||precipitation>1||fog<0||fog>1)throw new IllegalArgumentException("Invalid atmosphere");
        }
    }
    public interface Source {Climate sample(ClientLevel world,BlockPos eye,Biome biome);}
    private static final Map<ResourceLocation,Source> sources=new HashMap<>();
    private static java.lang.ref.WeakReference<ClientLevel> world=new java.lang.ref.WeakReference<>(null);
    private static Climate state;
    private static double phase;
    public static void register(ResourceLocation dimension,Source source){
        if(sources.putIfAbsent(dimension,source)!=null)throw new IllegalArgumentException("Duplicate atmosphere "+dimension);
    }
    private static float smooth(float a,float b){return a+.065f*(b-a);}
    private static int tint(int a,int b){
        int result=0;
        for(int i=0;i<24;i+=8){
            int x=a>>i&255,y=b>>i&255;
            result|=(x+Integer.signum(y-x)*(int)Math.ceil(Math.abs(x-y)*.065))<<i;
        }
        return result;
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        var mc=Minecraft.getInstance();var level=mc.level;
        if(level!=world.get()){world=new java.lang.ref.WeakReference<>(level);state=null;phase=0;}
        if(level==null||mc.player==null||mc.isPaused())return;
        var source=sources.get(level.dimension().location());if(source==null)return;
        var eye=mc.player.blockPosition();var biome=level.getBiome(eye).value();
        var c=source.sample(level,eye,biome);
        state=state==null?c:new Climate(tint(state.cloud,c.cloud),tint(state.glow,c.glow),
            smooth(state.coverage,c.coverage),smooth(state.curtain,c.curtain),smooth(state.wind,c.wind),
            smooth(state.precipitation,c.precipitation),smooth(state.fog,c.fog));
        phase+=state.wind*.001;
        if(state.precipitation<.01||patgui.PatControls.disabled("particles.off"))return;
        var random=level.random;
        for(int i=0;i<Math.round(20*state.precipitation);i++){
            var p=eye.offset(random.nextInt(19)-9,3+random.nextInt(6),random.nextInt(19)-9);
            if(!level.hasChunkAt(p)||!level.canSeeSky(p))continue;
            boolean snow=biome.getPrecipitationAt(p)==Biome.Precipitation.SNOW;
            PatParticles.emit(level,snow?ParticleTypes.SNOWFLAKE:ParticleTypes.RAIN,p.getX()+random.nextDouble(),p.getY(),
                p.getZ()+random.nextDouble(),state.wind*.03,snow?-.05:-.4,0);
        }
    }
    static Vec3 fog(ClientLevel level,Vec3 base){
        return state==null||world.get()!=level?base:base.lerp(Vec3.fromRGB24(state.cloud),state.fog);
    }
    private static void edge(BufferBuilder mesh,Matrix4f matrix,double angle,double height,int color,int alpha){
        mesh.addVertex(matrix,(float)(85*Math.cos(angle)),(float)height,(float)(85*Math.sin(angle)))
            .setColor((color&0xffffff)|(alpha<<24));
    }
    static void draw(ClientLevel level,Matrix4f view,float partial){
        if(world.get()!=level||state==null||(state.coverage<.001&&state.curtain<.001))return;
        double time=phase+partial*state.wind*.001;
        RenderSystem.enableBlend();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1,1,1,1);
        for(int layer=0;layer<3;layer++){
            boolean glow=layer==2;
            if((glow?state.curtain:state.coverage)<.001)continue;
            var mesh=Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLE_STRIP,DefaultVertexFormat.POSITION_COLOR);
            int color=glow?state.glow:state.cloud;
            for(int i=0;i<=128;i++){
                double a=Math.PI*i/64d,b=a+(layer+1)*time;
                double n=Math.sin(5*b)+.45*Math.sin(13*b+layer)+.23*Math.cos(23*b);
                double y=glow?19+7*Math.sin(a*4+time)+4*n:2+11*layer+4*n;
                int alpha=(int)(glow?state.curtain*(110+45*Math.sin(19*b)):state.coverage*170*PatLayout.fraction(.6+.42*n));
                edge(mesh,view,a,y,color,alpha);
                edge(mesh,view,a,y+(glow?38+8*n:11+4*n),color,0);
            }
            BufferUploader.drawWithShader(mesh.buildOrThrow());
        }
    }
    private PatWeather(){}
}
