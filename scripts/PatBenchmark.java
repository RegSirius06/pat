import java.nio.file.*;
import java.util.*;
import pat.*;
import pat.PatTransform.*;
import pat.PatAssembly.*;

/** Headless workload. Run after ./test-core.sh with java -Xmx512m -cp build/pat-core.jar scripts/PatBenchmark.java */
public class PatBenchmark {
    private static volatile double checksum;
    private static final int COUNT = 10_000;

    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.ROOT);
        System.out.printf("Java %s, %d processors, heap limit %d MiB%n",System.getProperty("java.version"),
                Runtime.getRuntime().availableProcessors(),Runtime.getRuntime().maxMemory()>>20);
        Path dir=Files.createTempDirectory("pat-benchmark-");
        try {
            var textures=Files.createDirectories(dir.resolve("bench/textures/block"));
            for(int i=0;i<COUNT;i++) {
                String program="pat 1\nsize 16 16\nbackground #%06X\nline 0 0 15 15 #FFFFFF\n".formatted(i);
                Files.writeString(textures.resolve("skin_"+i+".pat"),program);
            }
            var roots=List.of(new PatAssets.AssetRoot("bench",dir));
            var cache=new PatAssets.Cache(32L<<20);
            for (int pass=0;pass<2;pass++) {
                long t=System.nanoTime();
                var pack=PatAssets.compile(roots,cache,s->{throw new AssertionError(s);});
                double ms=(System.nanoTime()-t)/1e6;
                if(pack.keys().size()!=COUNT || pack.failures()!=0 || pack.cacheHits()!=pass*COUNT
                        || pack.compiled()!=(1-pass)*COUNT) throw new AssertionError("Unexpected resource totals");
                long bytes=0;
                for(var key:pack.keys()) try(var stream=pack.open(key)){bytes+=stream.transferTo(java.io.OutputStream.nullOutputStream());}
                System.out.printf("%d unique 16x16 PNGs: %.2f ms, compiled %d, RAM hits %d, payload %d bytes%n",
                        COUNT,ms,pack.compiled(),pack.cacheHits(),bytes);
            }
            var plan=Plan.preserve(List.of(new Cell<>(0,0,0,"steel"),new Cell<>(0,1,0,"copper")));
            var machines=new ArrayList<PatAssembly<String>>();
            var motors=new ArrayList<PatAnimation>();
            var rig=PatApi.spin(new PatAssets.Key("bench","block/rotor"),new Vec3(0,1,0),new Vec3(8,8,8),40);
            for (int i=0;i<1000;i++) machines.add(PatApi.assembly(plan,12,true));
            for (int i=0;i<300;i++) motors.add(PatApi.animation(rig));
            long[] times=new long[1000];
            for(int frame=-300;frame<times.length;frame++) {
                long t=System.nanoTime();
                double now=(frame+300)/3.0;
                double sum=0;
                for (var machine:machines) {
                    var state=machine.frame(now);
                    sum+=state.progress()+state.cells().size();
                }
                int n=0;
                for (var motor:motors) sum+=motor.pose(Affine.IDENTITY,now+(++n)*0.01).get("body").m03();
                checksum+=sum;
                if(frame>=0) times[frame]=System.nanoTime()-t;
            }
            Arrays.sort(times);
            if(!Double.isFinite(checksum)||checksum==0) throw new AssertionError("Invalid pose");
            System.out.printf("1000 assemblies + 300 one-part rotors, 1000 samples: p50 %.3f ms, p95 %.3f ms, max %.3f ms, checksum %.4f%n",
                    times[499]/1e6,times[949]/1e6,times[999]/1e6,checksum);
            System.out.println("CPU only. No chunk updates, GPU rendering, networking or world simulation.");
        } finally {
            try(var files=Files.walk(dir)) { for(var p:files.sorted(Comparator.reverseOrder()).toList()) Files.delete(p); }
        }
    }
}
