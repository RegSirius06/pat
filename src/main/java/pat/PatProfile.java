package pat;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.LongAdder;

/** CPU-side measurements. A submission is a logical draw, not a graphics driver call. */
public final class PatProfile {
    public enum Quality {
        LOW(32,8,24),NORMAL(128,24,48),HIGH(256,48,96);
        public final int particles,voices,distance;
        Quality(int particles,int voices,int distance){this.particles=particles;this.voices=voices;this.distance=distance;}
    }
    public static volatile Quality quality=Quality.NORMAL;
    public static volatile boolean enabled=Boolean.getBoolean("pat.profile");
    private static final Map<String,Counter> counters=new ConcurrentHashMap<>();
    private static final class Counter {
        final LongAdder samples=new LongAdder(),nanos=new LongAdder(),faces=new LongAdder(),draws=new LongAdder();
        volatile int instances;
    }
    public record Cost(long samples,long nanos,long quads,long submissions,int instances){}
    public static void record(String resource,long elapsed,PatScene.Frame frame,int instances){
        if(!enabled)return;
        var c=counters.computeIfAbsent(resource,k->new Counter());
        c.samples.increment();c.nanos.add(elapsed);c.draws.add(frame.draws().size());c.instances=instances;
        for(var d:frame.draws())if(d.mesh()!=null)c.faces.add(d.mesh().faces().size());
    }
    public static Map<String,Cost> snapshot(){
        var result=new TreeMap<String,Cost>();
        counters.forEach((k,c)->result.put(k,new Cost(c.samples.sum(),c.nanos.sum(),c.faces.sum(),c.draws.sum(),c.instances)));
        return Collections.unmodifiableMap(result);
    }
    public static long heap(){return Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory();}
    public static void export(java.nio.file.Path target)throws java.io.IOException{
        try(var out=java.nio.file.Files.newBufferedWriter(target,java.nio.file.StandardOpenOption.CREATE_NEW)){
            out.write("mod,resource,samples,total_cpu_ns,instances,total_quads,logical_submissions,heap_bytes\n");
            long used=heap();
            for(var entry:snapshot().entrySet()){
                String id=entry.getKey().replaceAll("[^a-zA-Z0-9._:/-]","_");
                if(id.startsWith("-"))id="_"+id;
                var c=entry.getValue();
                out.write(id.split(":",2)[0]+","+id+","+c.samples()+","+c.nanos()+","+c.instances()+","+c.quads()+","+c.submissions()+","+used+"\n");
            }
        }
    }
    public static void reset(){counters.clear();}
    private PatProfile(){}
}
