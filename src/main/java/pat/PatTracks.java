package pat;

import java.util.*;
import java.util.function.Consumer;
import pat.PatTransform.Vec3;

/** Instance-local independent tracks. Time is the host's synchronized tick, including fractional ticks. */
public final class PatTracks {
    public record Cue(double at,String action){}
    public record Clip(String id,int priority,double length,List<Cue> cues){
        public Clip{
            cues=cues.stream().sorted(Comparator.comparingDouble(Cue::at)).toList();
            if(!(length>0&&Double.isFinite(length))||cues.stream().anyMatch(c->!(c.at>=0&&c.at<length)))
                throw new IllegalArgumentException("Cue outside clip");
        }
    }
    public record Pose(String clip,double phase,double weight){}
    private static final class Track{
        final Deque<Clip> queue=new ArrayDeque<>();
        Clip clip;
        double start,previous;
        void play(Clip next,double at){clip=next;start=at;previous=-1;}
    }
    private final Map<String,Track> tracks=new LinkedHashMap<>();
    public void request(String part,Clip clip,double now,boolean interrupt){
        var t=tracks.computeIfAbsent(part,k->new Track());
        if(t.clip==null||interrupt&&clip.priority>=t.clip.priority)t.play(clip,now);
        else if(t.queue.size()<64)t.queue.add(clip);
    }
    public void restore(String part,Clip clip,double start,double now){
        var t=new Track();t.play(clip,start);t.previous=now-start;tracks.put(part,t);
    }
    public Map<String,Pose> sample(double now,double blend,Consumer<String> event){
        var result=new LinkedHashMap<String,Pose>();
        var fired=new ArrayList<String>();
        tracks.forEach((key,t)->{
            while(t.clip!=null){
                double age=now-t.start;
                if(age<0)break;
                for(var cue:t.clip.cues)if(t.previous<cue.at&&age>=cue.at)fired.add(cue.action);
                t.previous=Math.max(t.previous,age);
                if(age<t.clip.length){
                    double weight=blend<=0?1:PatLayout.fraction(Math.min(age,t.clip.length-age)/blend);
                    result.put(key,new Pose(t.clip.id,age/t.clip.length,weight*weight*(3-2*weight)));break;
                }
                t.play(t.queue.poll(),t.start+t.clip.length);
            }
        });
        fired.forEach(event);
        return Map.copyOf(result);
    }
    public static double breathing(double tick,double rate){return Math.sin(tick*rate)*.5+.5;}
    public static double blink(long seed,double tick){
        double t=(tick+Math.floorMod(seed,71))%89;
        return Math.max(0,1-Math.abs(t-2)*.5);
    }
    /** Analytic two-link solution. Pole vector chooses the bending plane. */
    public static Vec3 joint(Vec3 root,Vec3 target,Vec3 pole,double upper,double lower){
        if(!(upper>0&&lower>0))throw new IllegalArgumentException("Invalid limb lengths");
        var d=target.subtract(root);
        double length=Math.sqrt(d.dot(d));
        var n=length<1e-10?new Vec3(0,-1,0):d.times(1/length);
        double r=Math.clamp(length,Math.max(1e-10,Math.abs(upper-lower)),upper+lower);
        var perp=pole.subtract(n.times(n.dot(pole)));
        if(perp.dot(perp)<1e-14)perp=n.cross(Math.abs(n.y())<.9?new Vec3(0,1,0):new Vec3(1,0,0));
        double x=(r*r+upper*upper-lower*lower)/(2*r);
        return root.add(n.times(x)).add(perp.normalized().times(Math.sqrt(Math.max(0,upper*upper-x*x))));
    }
}
