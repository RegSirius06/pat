package pat.neoforge;

import com.google.gson.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.packs.resources.ResourceManager;
import pat.PatProfile;
import java.util.*;

/** Optional client resources, resolved on demand. A clock returns ticks, not fractions of a day. */
public final class PatAmbience {
    private PatAmbience(){}
    private record Layer(PatSky.Body body,float period,float phase,float distance,int copies,float fade){}
    private record Profile(List<Layer> layers,float stars,float tilt,float day,int fog,float density,
                           List<SoundEvent> sounds,float gain,float pitch,float variation,int cooldown){}
    private record Cached(ResourceManager manager,Profile data){}
    private static final Map<ResourceLocation,Cached> cache=new HashMap<>();
    private static final Map<Key,Last> played=new HashMap<>();
    private record Key(ResourceLocation profile,UUID owner){}
    private record Last(long tick,int index){}
    private static long soundTick=Long.MIN_VALUE;
    private static int used;
    private static java.lang.ref.WeakReference<ClientLevel> world=new java.lang.ref.WeakReference<>(null);
    private static float read(JsonObject o,String key,float fallback,float min,float max){
        float v=o.has(key)?o.get(key).getAsFloat():fallback;
        if(!(v>=min&&v<=max))throw new IllegalArgumentException(key+" out of range");
        return v;
    }
    private static Profile parse(JsonObject root){
        if(root.get("version").getAsInt()!=1)throw new IllegalArgumentException("Expected version 1");
        var layers=new ArrayList<Layer>();
        int budget=128;
        if(root.has("layers"))for(var e:root.getAsJsonArray("layers")){
            var o=e.getAsJsonObject();
            int copies=(int)read(o,"copies",1,1,128);
            if((budget-=copies)<0)throw new IllegalArgumentException("Exceeded 128 sky bodies");
            var body=new PatSky.Body(ResourceLocation.parse(o.get("texture").getAsString()),read(o,"radius",12,.01f,1024),
                read(o,"alpha",1,0,1),read(o,"yaw",0,-64,64),read(o,"pitch",0,-64,64),read(o,"roll",0,-64,64),0,0,(int)read(o,"sides",0,0,256));
            layers.add(new Layer(body,read(o,"period",0,-1e8f,1e8f),read(o,"phase",0,-64,64),read(o,"distance",0,0,2048),copies,read(o,"trail",0,0,1)));
        }
        var events=new ArrayList<SoundEvent>();
        if(root.has("sounds"))for(var e:root.getAsJsonArray("sounds")){
            if(events.size()==64)throw new IllegalArgumentException("Exceeded 64 variants");
            events.add(BuiltInRegistries.SOUND_EVENT.getOptional(ResourceLocation.parse(e.getAsString())).orElseThrow(()->new IllegalArgumentException("Missing sound "+e)));
        }
        return new Profile(layers,read(root,"stars",1,0,1),read(root,"tilt",0,-64,64),read(root,"day",24000,1,1e8f),
            root.has("fog")?Integer.parseInt(root.get("fog").getAsString().replace("#",""),16):0,read(root,"density",0,0,1),
            events,read(root,"gain",1,0,1),read(root,"pitch",1,.5f,2),read(root,"variation",0,0,.5f),(int)read(root,"cooldown",4,0,1200));
    }
    static synchronized void invalidate(){
        cache.replaceAll((id,c)->new Cached(null,c.data));
    }
    private static synchronized Profile get(ResourceLocation id){
        var manager=Minecraft.getInstance().getResourceManager();
        var old=cache.get(id);
        if(old!=null&&old.manager==manager)return old.data;
        Profile p=old==null?null:old.data;
        try(var in=manager.openAsReader(id)){
            p=parse(JsonParser.parseReader(in).getAsJsonObject());
        }catch(Exception e){
            org.slf4j.LoggerFactory.getLogger("PAT").error("Could not load {}, retaining previous profile",id,e);
        }
        cache.put(id,new Cached(manager,p));
        return p;
    }
    public interface Clock {double ticks(ClientLevel level,float partial);}
    public static PatSky.Provider sky(ResourceLocation id,Clock clock){
        return new PatSky.Provider(){
            public PatSky.Frame sample(ClientLevel level,float partial){
                var p=get(id);
                if(p==null)return new PatSky.Frame(0,0,1,List.of());
                double t=clock.ticks(level,partial);
                var out=new ArrayList<PatSky.Body>();
                for(var layer:p.layers){
                    var b=layer.body;
                    double angle=layer.phase+(layer.period==0?0:Math.PI*2*(t%layer.period)/layer.period);
                    for(int i=0;i<layer.copies;i++){
                        float f=i/(float)layer.copies;
                        double a=angle+(layer.fade==0?2*Math.PI*f:-layer.fade*f);
                        float weight=layer.fade==0?1:1-f;
                        out.add(new PatSky.Body(b.texture(),b.radius()*weight,b.opacity()*weight,b.yaw(),b.pitch(),b.roll(),
                            layer.distance*(float)Math.cos(a),layer.distance*(float)Math.sin(a),b.sides()));
                    }
                }
                return new PatSky.Frame(p.tilt,(float)((t%p.day)*Math.PI*2/p.day),p.stars,out);
            }
            public Vec3 tint(ClientLevel l,float partial,Vec3 base){
                var p=get(id);
                return p==null?base:base.lerp(Vec3.fromRGB24(p.fog),p.density);
            }
        };
    }
    /** Invoke from a client animation cue. Throttling and non-repetition are scoped to a single owner and resource. */
    public static boolean play(ResourceLocation id,UUID owner,Vec3 where,SoundSource category){
        var mc=Minecraft.getInstance();
        if(mc.level==null||mc.player==null||mc.isPaused()||patgui.PatControls.disabled("sound.off")||mc.player.distanceToSqr(where)>4096)return false;
        long now=mc.level.getGameTime();
        if(world.get()!=mc.level){world=new java.lang.ref.WeakReference<>(mc.level);played.clear();soundTick=Long.MIN_VALUE;}
        if(now!=soundTick){
            soundTick=now;used=0;
            if(played.size()>1024)played.values().removeIf(x->now-x.tick>1200);
        }
        if(used>=PatProfile.quality.voices)return false;
        var p=get(id);
        if(p==null||p.sounds.isEmpty())return false;
        var k=new Key(id,owner);
        var last=played.get(k);
        if(last!=null&&now-last.tick<p.cooldown)return false;
        int n=p.sounds.size();
        var r=mc.level.random;
        int i=last==null||n==1?r.nextInt(n):(last.index+1+r.nextInt(n-1))%n;
        played.put(k,new Last(now,i));used++;
        mc.level.playLocalSound(where.x,where.y,where.z,p.sounds.get(i),category,p.gain,
            Math.clamp(p.pitch+p.variation*(2*r.nextFloat()-1),.5f,2f),false);
        return true;
    }
}
