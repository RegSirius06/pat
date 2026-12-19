package pat;

import java.util.*;
import java.nio.file.*;
import pat.PatTransform.*;
import pat.PatProcess.*;
import pat.PatBlueprint.*;
import pat.PatTracks.*;

public final class PatPresentationTests {
    static int checks;
    static void test(boolean value){if(!value)throw new AssertionError("case "+checks);checks++;}
    public static void main(String[] args)throws Exception{
        var root=Path.of("examples");
        test(PatValidator.validate(List.of(root)).ok());
        var scene=PatTimeline.parse(Files.readString(root.resolve("assets/orchard/scenes/market.patscene")));
        test(scene.frame(40,0).size()==3);
        test(scene.frame(40,2).size()==2);
        test(scene.frame(85,0).size()==2);
        test(scene.sounds(40,70,0).size()==1&&scene.sounds(70,0,0).isEmpty());
        test(scene.step(50,-1)==10&&scene.step(50,1)==55&&scene.step(55,1)==80);
        test(scene.frame(55,0).stream().anyMatch(e->e.kind()==PatTimeline.Kind.PROCESS&&e.data().equals("orchard:pack")));
        test(scene.frame(80,0).stream().noneMatch(e->e.kind()==PatTimeline.Kind.PROCESS));
        var expected=scene.frame(25,0);
        for(int i=0;i<100;i++){scene.frame(90,0);test(scene.frame(25,0).equals(expected));}
        try{PatTimeline.parse("patscene 1 30\n0 40 1 item x 0 0 0 1 2 3 test:b");throw new AssertionError();}
        catch(IllegalArgumentException ex){test(ex.getMessage().contains("line 2"));}
        var blueprint=PatBlueprint.parse(Files.readString(root.resolve("assets/orchard/plans/stall.patplan")));
        test(PatBlueprint.parse(blueprint.encode()).equals(blueprint));
        test(blueprint.view(new Point(2,0,0),1,true,0,0,Set.of(),1,false).cells().get(1).point().equals(new Point(2,0,-1)));
        test(blueprint.view(new Point(0,0,0),0,false,0,2,Set.of(),1,true).cells().isEmpty());
        var needs=blueprint.materials(Map.of("minecraft:chest",1),c->Status.MISSING);
        test(needs.get("minecraft:chest").available()==1&&needs.get("minecraft:oak_planks").missing()==1);
        for(var normal:Direction.values()){
            var c=new PatSurface.Control("run",16,20,20,30,true);
            var f=PatSurface.face(normal,128,List.of(c));
            var pos=f.transform().point(new Vec3(20,25,0));
            test(f.hit(pos,.001).orElseThrow().equals(c));
            test(f.ray(pos.add(normal.vector()),normal.vector().times(-1),2).isPresent());
            test(f.ray(pos.add(normal.vector()),normal.vector().times(-1),.5).isEmpty());
            test(f.hit(f.transform().point(new Vec3(36,25,0)),.001).isEmpty());
        }
        var a=Slot.item(Role.INPUT,"gold|iron*3","demo");
        test(a.amount()==3&&a.alternative(1750).equals("demo:iron"));
        var visible=new PatProcess("demo:test","demo:machine",0,List.of(a),Map.of(),Set.of(Channel.BOOK));
        var hidden=new PatProcess("demo:private","demo:machine",0,List.of(a),Map.of(),Set.of());
        var catalog=new Catalog(List.of(visible,hidden));
        for(var channel:Channel.values()){
            var out=new ArrayList<PatProcess>();catalog.send(channel,out::add);
            test(out.equals(channel==Channel.BOOK?List.of(visible):List.of()));
            test(catalog.uses(channel,"demo:gold").equals(out));
        }
        var tracks=new PatTracks();var events=new ArrayList<String>();
        var clip=new Clip("test",1,10,List.of(new Cue(3,"sound")));
        tracks.request("arm",clip,0,false);tracks.request("arm",clip,0,false);
        tracks.request("eyes",clip,0,false);
        test(tracks.sample(3,2,events::add).size()==2&&events.size()==2);
        tracks.sample(4,2,events::add);test(events.size()==2);
        tracks.sample(15,2,events::add);test(events.size()==3);
        tracks.restore("arm",clip,10,15);tracks.sample(16,2,events::add);test(events.size()==3);
        var j=PatTracks.joint(Vec3.ZERO,new Vec3(0,-1,0),new Vec3(1,0,0),1,1);
        test(Math.abs(j.dot(j)-1)<1e-8&&j.x()>0&&j.y()==-.5);
        var family=new PatFamily(0x996430,0xffdca0,0x331600,7,Map.of());
        for(var shape:PatFamily.Shape.values()){
            var image=family.generate(shape,32);
            test(image.equals(family.generate(shape,32)));
            test(image.equals(PatCompiler.compile(PatOptimizer.encode(image))));
        }
        test(PatBlueprint.parse("\uFEFF"+blueprint.encode().replace("\n","\r\n")).equals(blueprint));
        try{PatBlueprint.parse("patplan 1\n2147483647 0 0 ! minecraft:stone\n");throw new AssertionError();}
        catch(IllegalArgumentException ex){test(ex.getMessage().contains("line 2"));}
        for(int size:new int[]{16,32,64}){
            Set<BitSet> patterns=new HashSet<>();
            for(long seed=0;seed<16;seed++){
                int[] gray=new PatFamily(0xdddddd,0xffffff,0x101010,seed,Map.of()).generate(PatFamily.Shape.ORE,size).copyPixels();
                BitSet mask=new BitSet();
                for(int i=0;i<gray.length;i++){
                    int rgb=gray[i];
                    int luminance=(rgb>>16&255)*299+(rgb>>8&255)*587+(rgb&255)*114;
                    if(luminance>140000)mask.set(i);
                }
                test(!mask.isEmpty()&&patterns.add(mask));
            }
        }
        var mixed=PatBlueprint.parse("patplan 1\n0 0 0 ! demo:a demo:b\n1 0 0 ! demo:b demo:c\n2 0 0 ! demo:a\n");
        var stock=mixed.materials(Map.of("demo:a",1,"demo:b",1,"demo:c",1),c->Status.MISSING);
        test(stock.size()==3&&stock.values().stream().allMatch(n->n.equals(new Need(1,1,0))));
        test(mixed.materials(Map.of("demo:a",1),c->Status.MISSING).values().stream().mapToInt(Need::missing).sum()==2);
        var finish=new PatFinish(1,.5,4,.5,0,List.of(new PatFinish.Layer(PatFinish.Weather.HEAT,1)));
        test(finish.tint(-1,0)==0x80ff6d21);
        extended();
        System.out.println("PASS: "+checks+" presentation checks");
    }
    static void extended(){
        var hip=new Vec3(0,0,0);
        var path=new PatRoute(List.of(hip,new Vec3(1,0,0),new Vec3(1,3,0)));
        test(path.length()==4&&path.sample(1).edge()==1&&path.sample(2).point().equals(new Vec3(1,1,0)));
        test(path.sample(-1).edge()==0&&path.sample(9).local()==1&&PatRoute.phase(3,-1,4)==1);
        test(PatRoute.mix(0xff000000,0xffffffff,.5)==0xff808080);
        try{new PatRoute(List.of(hip,hip));throw new AssertionError();}catch(IllegalArgumentException expected){}
        var pole=new Vec3(0,0,1);
        for(double dist:new double[]{.25,1,1.9,2,6}){
            var leg=PatDynamics.leg(hip,new Vec3(0,-dist,0),pole,1,1);
            var shin=leg.foot().subtract(leg.knee());
            test(Math.abs(leg.knee().dot(leg.knee())-1)<1e-8&&Math.abs(shin.dot(shin)-1)<1e-8);
        }
        var spring=new PatDynamics.Spring();
        test(spring.sample(0,0,.4)==0&&spring.sample(1,1,.4)>0&&spring.sample(1,2,.4)<1);
        test(spring.sample(7,-1,.4)==7);
        var car=new PatDynamics.Drive(-.25,1,.5,1,10,-3).apply(new PatVisual());
        test(car.value("tread",0)==.75&&car.value("door",0)==.5&&car.value("steering",0)==-1);
        var layout=new PatPacking(90,60);
        var exclusion=new PatPacking.Rect(0,0,90,20);
        layout.reserve(exclusion);
        var left=layout.place(0,0,28,30).orElseThrow();
        var right=layout.place(0,0,28,30).orElseThrow();
        test(!left.overlaps(right)&&!exclusion.overlaps(left)&&!exclusion.overlaps(right));
        test(layout.place(0,0,90,60).isEmpty());
        List<Runnable> jobs=new ArrayList<>();
        int[] count={0};
        var cache=new PatResources<String,String>(jobs::add,key->{
            if(++count[0]==2)throw new IllegalArgumentException("Invalid reload");
            return key+count[0];
        });
        var a=cache.request("page");var b=cache.request("page");
        test(jobs.size()==1);
        jobs.removeFirst().run();test(a.join().equals("page1")&&a.join().equals(b.join()));
        var bad=cache.refresh("page");jobs.removeFirst().run();
        test(bad.isCompletedExceptionally()&&cache.current("page").orElseThrow().equals("page1"));
        var stale=cache.refresh("page");cache.clear();jobs.removeFirst().run();
        test(stale.isCompletedExceptionally()&&cache.current("page").isEmpty());
        cache.close();
        try{cache.request("page");throw new AssertionError();}catch(IllegalStateException expected){}
        var demo=PatTimeline.parse("patscene 1 60\n10 45 0 process pressing 0 0 0 0 1 0 orchard:press\n");
        test(demo!=null);
    }
}
