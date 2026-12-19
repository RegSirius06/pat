package pat.neoforge;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.*;
import net.minecraft.sounds.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import pat.PatProfile;

/** Client-only loop leases. Providers refresh their active sources every tick. */
@EventBusSubscriber(modid="pat",value=Dist.CLIENT)
public final class PatAudio {
    public record Track(Object owner,ResourceLocation channel,SoundEvent sound,Vec3 position,
                        float volume,float pitch,boolean occlusion){}
    public interface Source {Iterable<Track> tracks();}
    private record Key(Object owner,ResourceLocation channel){}
    private static final Map<ResourceLocation,Source> sources=new LinkedHashMap<>();
    private static final Map<Key,Voice> voices=new LinkedHashMap<>();
    private static Object world;
    private static long tick;
    public static void register(ResourceLocation name,Source source){
        if(sources.putIfAbsent(name,source)!=null)throw new IllegalArgumentException("Duplicate sound source "+name);
    }
    /** Mixer diagnostics on the client thread. No sound instance or owner is retained. */
    public record Levels(float gain,float pitch){}
    public static Optional<Levels> levels(Object owner,ResourceLocation channel){
        var voice=voices.get(new Key(owner,channel));
        return voice==null||voice.isStopped()?Optional.empty():Optional.of(new Levels(voice.getVolume(),voice.getPitch()));
    }
    public static void reset(){
        PatAmbience.invalidate();
        voices.values().forEach(Voice::close);voices.clear();
    }
    private static final class Voice extends AbstractTickableSoundInstance{
        Track target;
        long seen;
        float obstruction=1;
        Voice(Track t){
            super(t.sound,SoundSource.BLOCKS,RandomSource.create());
            looping=true;delay=0;volume=.001f;pitch=t.pitch;update(t);
        }
        void close(){stop();}
        void update(Track t){target=t;seen=PatAudio.tick;x=t.position.x;y=t.position.y;z=t.position.z;}
        public void tick(){
            var mc=Minecraft.getInstance();
            if(mc.level!=world||mc.player==null||PatAudio.tick-seen>10){stop();return;}
            if(PatAudio.tick%5==0&&target.occlusion){
                obstruction=mc.level.clip(new ClipContext(mc.player.getEyePosition(),target.position,ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE,mc.player)).getType()==HitResult.Type.MISS?1:.45f;
            }
            float goal=seen+1<PatAudio.tick?0:Math.clamp(target.volume,0f,1f)*obstruction;
            volume+=(goal-volume)*.25f;pitch+=(Math.clamp(target.pitch,.5f,2f)-pitch)*.18f;
        }
    }
    @SubscribeEvent public static void update(ClientTickEvent.Post event){
        var mc=Minecraft.getInstance();
        if(world!=mc.level){reset();PatProfile.reset();world=mc.level;}
        if(world==null||mc.player==null){if(!voices.isEmpty())reset();return;}
        if(mc.isPaused())return;
        tick++;
        voices.values().removeIf(voice->{
            if(tick-voice.seen>10)voice.close();
            return voice.isStopped();
        });
        if(patgui.PatControls.disabled("sound.off")){reset();return;}
        for(var source:sources.values())for(var t:source.tracks()){
            if(t.position.distanceToSqr(mc.player.position())>4096||!mc.level.hasChunkAt(net.minecraft.core.BlockPos.containing(t.position)))continue;
            var key=new Key(t.owner,t.channel);
            var voice=voices.get(key);
            if(voice!=null&&voice.target.sound!=t.sound){voice.close();voices.remove(key);voice=null;}
            if(voice==null){
                if(voices.size()>=PatProfile.quality.voices)continue;
                voices.put(key,voice=new Voice(t));mc.getSoundManager().play(voice);
            }else voice.update(t);
        }
    }
    private PatAudio(){}
}
