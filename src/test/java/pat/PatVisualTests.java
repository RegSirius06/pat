package pat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import pat.PatAssets.Key;
import pat.PatMotion.Interpolation;
import pat.PatTransform.Affine;
import pat.PatTransform.Direction;
import pat.PatTransform.Mount;
import pat.PatTransform.Vec3;

/** Public visual API, generated connected resources, caching and compiler diagnostics. */
public final class PatVisualTests {
    private static int checks;
    private static final Key ID=new Key("example","blockstates/panel.json");
    private static final String SURFACE="""
        patc 1
        size 8 8
        background #445566
        if joined_left==0
            line 0 1 0 6 #FF0000
        end
        if joined_right==0
            line 7 1 7 6 #00FF00
        end
        if joined_top==0
            line 1 0 6 0 #0000FF
        end
        if joined_bottom==0
            line 1 7 6 7 #FFFF00
        end
        """;
    private static final String RIG="""
        patrig 1
        input progress 0
        part base root example:block/base
            translate 1 0 0 clamp time
                key 0 0 linear
                key 20 20 linear
            end
        end
        part ram base example:block/ram
            translate 0 1 0 clamp progress
                key 0 0 linear
                key 1 16 linear
            end
        end
        """;
    private static void check(boolean ok,String what){checks++;if(!ok)throw new AssertionError(what);}
    private static void equal(double expected,double actual,String what){check(Math.abs(expected-actual)<1e-9,what+": "+expected+" != "+actual);}
    @FunctionalInterface private interface Action {void run() throws Exception;}
    private static void rejects(Action action,String text)throws Exception{
        try{action.run();}catch(IllegalArgumentException ex){check(ex.getMessage().contains(text),"expected '"+text+"' in "+ex.getMessage());return;}
        throw new AssertionError("Expected rejection: "+text);
    }
    private static String text(byte[] bytes){return new String(bytes,StandardCharsets.UTF_8);}
    private static void write(Path path,String contents)throws IOException{Files.createDirectories(path.getParent());Files.writeString(path,contents);}
    private static int bit(Direction d){return PatConnected.bit(d);}
    private static int color(byte[] png,int x,int y)throws IOException{return ImageIO.read(new ByteArrayInputStream(png)).getRGB(x,y);}

    private static void connected()throws Exception{
        Map<Key,byte[]> assets=PatConnected.compile(ID,SURFACE,PatRaster.CPU);
        check(assets.keySet().equals(PatConnected.outputKeys(ID)),"exact output key set");
        check(assets.size()==82,"16 sprites, 64 models, 1 blockstate, 1 item model");
        check(text(assets.get(new Key("example","models/item/panel.json"))).contains(PatConnected.modelId(ID,0)),"item parent");
        var variants=text(assets.get(ID));
        check(variants.startsWith("{\"variants\":"),"variants JSON");
        for(int m=0;m<16;m++){
            byte[] png=assets.get(PatConnected.textureKey(ID,m));
            int[] expected={0xffff0000,0xff00ff00,0xff0000ff,0xffffff00};
            int[][] points={{0,3},{7,3},{3,0},{3,7}};
            for(int e=0;e<4;e++)check(color(png,points[e][0],points[e][1])==((m&(1<<e))==0?expected[e]:0xff445566),"edge mask "+m+" / "+e);
            check(color(png,3,3)==0xff445566,"center unchanged");
        }
        for(int m=0;m<64;m++){
            String json=text(assets.get(PatConnected.modelKey(ID,m)));
            check(variants.contains("\""+PatConnected.stateVariant(m)+"\":{\"model\":\""+PatConnected.modelId(ID,m)+"\"}"),"each of 64 states has its model");
            for(Direction d:Direction.values()){
                String n=d.name().toLowerCase(java.util.Locale.ROOT);
                boolean hidden=(m&bit(d))!=0;
                check(json.contains("\"cullface\":\""+n+"\"")==!hidden,"visible face "+m+"/"+d);
                check(PatConnected.faceMask(m,d)==PatConnected.faceMask(m^bit(d),d),"normal neighbor does not affect tangential mask");
                if(!hidden){int mask=PatConnected.faceMask(m,d);check(json.contains("\""+n+"\":\"example:block/pat_connected/panel/"+mask+"\""),"correct face sprite");}
            }
        }
        // Independently specified UV orientation, not inferred from model generation.
        check(PatConnected.faceMask(bit(Direction.EAST),Direction.NORTH)==1,"north left=east");
        check(PatConnected.faceMask(bit(Direction.WEST),Direction.SOUTH)==1,"south left=west");
        check(PatConnected.faceMask(bit(Direction.NORTH),Direction.WEST)==1,"west left=north");
        check(PatConnected.faceMask(bit(Direction.SOUTH),Direction.EAST)==1,"east left=south");
        check(PatConnected.faceMask(bit(Direction.NORTH),Direction.UP)==4,"up top=north");
        check(PatConnected.faceMask(bit(Direction.SOUTH),Direction.DOWN)==4,"down top=south");
        check(text(assets.get(PatConnected.modelKey(ID,63))).contains("\"elements\":[]"),"enclosed cube has no faces");
        rejects(()->PatConnected.compile(ID,"patc 1\nsize 12 8\nbackground #000000",PatRaster.CPU),"square power-of-two");
        rejects(()->PatConnected.compile(ID,"patc 1\nsize 8 8\nbackground none",PatRaster.CPU),"opaque full-cube");
        rejects(()->PatConnected.compile(ID,"patc 1\nsize 8 8\nbackground #000000\nanimation 2 1",PatRaster.CPU),"static");
        rejects(()->PatConnected.compile(ID,"patc 1\nsize 8 8\nbackground #000000\nlet joined_left 0",PatRaster.CPU),"reserved name");
        rejects(()->PatConnected.faceMask(64,Direction.UP),"0..63");
    }

    private static void families() throws Exception {
        String family="example:metal_casings";
        check(PatConnected.sameFamily(family,family),"same family connects");
        check(!PatConnected.sameFamily(family,"example:other_family"),"different families stay separate");
        check(!PatConnected.sameFamily(null,family)&&!PatConnected.sameFamily(family,null),"null family never joins distinct blocks");
        check(PatConnected.validateFamily(family).equals(family),"valid namespaced family");
        rejects(()->PatConnected.validateFamily("Metal Casings"),"namespaced ID");
    }

    private static void light()throws Exception{
        String header="patm 1\ntexture skin example:block/skin\nrender_type minecraft:cutout\nelement 0 0 0 16 16 16\nfaces #skin\n";
        String model=PatModel.compile(header+"emissive\nend\n");
        check(model.contains("\"block_light\":15,\"sky_light\":15,\"ambient_occlusion\":false"),"fullbright face data");
        check(model.contains("\"shade\":false"),"fullbright default no directional shade");
        check(model.contains("\"render_type\":\"minecraft:cutout\""),"render type");
        check(PatModel.compile(header+"face_emissive north\nend\n").contains("\"north\":{\"texture\":\"#skin\",\"neoforge_data\":"),"per-face fullbright");
        check(PatModel.compile(header+"light 2 9\nend\n").contains("\"block_light\":2,\"sky_light\":9"),"partial light");
        check(!PatModel.compile(header+"end\n").contains("neoforge_data"),"ordinary model unchanged");
        check(PatModel.compile(header+"emissive\nshade true\nend\n").contains("\"shade\":true"),"explicit shade override");
        rejects(()->PatModel.compile(header+"light 16 0\nend\n"),"0 to 15");
        rejects(()->PatModel.compile(header+"emissive\nlight 0 0\nend\n"),"duplicate element light");
        rejects(()->PatModel.compile(header+"face_emissive north\nface_light north 0 0\nend\n"),"duplicate face light");
        rejects(()->PatModel.compile(header+"face_emissive typo\nend\n"),"Declare face typo");
    }

    private static void animation()throws Exception{
        PatRig rig=PatRig.parse(RIG);
        var a=PatApi.animation(rig);var b=PatApi.animation(rig);
        equal(5,a.time(5),"default clock");
        a.seek(0,100).speed(2,100); equal(6,a.time(103),"speed");
        a.speed(0.5,103);equal(6,a.time(103),"no jump at speed change");equal(7,a.time(105),"new speed");
        a.pause(105);equal(7,a.time(200),"pause");a.play(200);equal(8,a.time(202),"resume");
        a.speed(-1,202);equal(5,a.time(205),"reverse");
        equal(205,b.time(205),"other player's independent clock");
        a.transition("progress",1,10,205,Interpolation.LINEAR);
        equal(0,a.input("progress",205),"transition starts at old value");
        equal(0.5,a.input("progress",210),"halfway");
        equal(1,a.input("progress",215),"reaches target");
        a.transition("progress",0,10,210,Interpolation.SMOOTH);
        equal(.5,a.input("progress",210),"retarget without jump");equal(.25,a.input("progress",215),"smooth midpoint");
        a.set("progress",.75);equal(.75,a.input("progress",1000),"immediate assignment");
        equal(0,b.input("progress",1000),"other player's independent input");
        a.pause(210).transition("progress",1,5,210,Interpolation.STEP);
        equal(.75,a.input("progress",214),"step holds");equal(1,a.input("progress",215),"input transition finishes while time paused");
        a.resetInput("progress");equal(0,a.input("progress",215),"default restored");
        a.seek(6,215).set("progress",.5);
        var pose=a.pose(Affine.IDENTITY,215);
        Vec3 ram=pose.get("ram").point(Vec3.ZERO);
        equal(6,ram.x(),"parent translation");equal(8,ram.y(),"child driven by input");
        for(Direction direction:Direction.values())for(int roll=0;roll<4;roll++){
            var mount=new Mount(direction,roll);
            check(a.pose(mount,215).equals(rig.evaluate(mount.modelTransform(),6,Map.of("progress",.5))),"API matches direct sampling on every mount");
        }
        rejects(()->a.set("unknown",1),"Unknown animation input");
        rejects(()->a.transition("progress",1,-1,0,Interpolation.LINEAR),"nonnegative");
        rejects(()->a.speed(Double.NaN,0),"finite");
        var rotor=PatApi.spin(new Key("example","block/rotor"),new Vec3(0,1,0),new Vec3(8,8,8),20);
        check(rotor.models().get("body").equals(new Key("example","block/rotor")),"preset model ID");
        var spin=PatApi.animation(rotor).pose(Affine.IDENTITY,5).get("body");
        Vec3 turned=spin.point(new Vec3(9,8,8));equal(8,turned.x(),"quarter turn x");equal(7,turned.z(),"quarter turn z");
        var slider=PatApi.slide(new Key("example","block/ram"),new Vec3(0,3,0),12);
        var slide=PatApi.animation(slider).set("progress",.5).pose(Affine.IDENTITY,0).get("body");
        equal(6,slide.point(Vec3.ZERO).y(),"preset normalized direction");
        equal(12,PatApi.animation(slider).set("progress",2).pose(Affine.IDENTITY,0).get("body").point(Vec3.ZERO).y(),"preset clamps progress");
        rejects(()->PatApi.spin(new Key("example","block/rotor"),new Vec3(0,1,0),Vec3.ZERO,0),"positive");
        rejects(()->PatApi.slide(new Key("example","block/ram"),Vec3.ZERO,4),"Zero-length");

        var statePlayer=PatApi.animation(slider);
        var states=PatApi.states(statePlayer)
                .state("idle",Map.of("progress",0.0))
                .state("running",Map.of("progress",1.0))
                .state("overheated",Map.of("progress",0.25))
                .build("idle");
        equal(0,states.input("progress",0),"initial visual state");
        states.transitionTo("running",20,0,Interpolation.SMOOTH);
        equal(.5,states.input("progress",10),"state controller interpolates inputs");
        equal(1,states.input("progress",20),"state controller reaches target");
        check(states.state().equals("running"),"state controller tracks target name");
        states.setState("overheated");equal(.25,states.input("progress",20),"immediate visual state");
        rejects(()->states.transitionTo("missing",10,20,Interpolation.LINEAR),"Unknown PAT visual state");
        rejects(()->PatApi.states(statePlayer).state("bad",Map.of("unknown",1.0)),"Unknown input");
        rejects(()->PatApi.states(statePlayer).state("bad",Map.of("progress",Double.NaN)),"must be finite");
    }

    private static void assets()throws Exception{
        Path tmp=Files.createTempDirectory("pat-connected-test-");
        try{
            Path root=tmp.resolve("resources"),p=root.resolve("assets/example/blockstates/panel.patc");
            write(p,SURFACE);
            var roots=List.of(new PatAssets.AssetRoot("fixture",root.resolve("assets")));
            var errors=new ArrayList<String>();
            Path cachePath=tmp.resolve("cache");
            var cache=new PatAssets.Cache(4*1024*1024,cachePath,8*1024*1024);
            var first=PatAssets.compile(roots,cache,errors::add);
            check(first.failures()==0&&first.compiled()==1&&first.keys().size()==82,"generated virtual pack");
            var warm=PatAssets.compile(roots,cache,errors::add);
            check(warm.cacheHits()==1&&warm.compiled()==0,"warm group cache");
            var cold=PatAssets.compile(roots,new PatAssets.Cache(4*1024*1024,cachePath,8*1024*1024),errors::add);
            check(cold.cacheHits()==1&&cold.keys().equals(first.keys()),"persistent group cache");
            for(Key k:first.keys())try(var a=first.open(k);var b=cold.open(k)){check(java.util.Arrays.equals(a.readAllBytes(),b.readAllBytes()),"byte-exact disk roundtrip "+k);}
            write(p,SURFACE.replace("#445566","#778899"));
            var changed=PatAssets.compile(roots,cache,errors::add);
            check(changed.compiled()==1&&changed.cacheHits()==0,"source invalidates group");
            check(PatValidator.validate(List.of(root)).connected()==1,"validator recognizes PATC");
            Path library=root.resolve("assets/example/patlib/panel.patlib");
            write(library,"if joined_top==0\n    pixel 1+ 1 #FFFFFF\nend\n");
            write(p,SURFACE+"include ../patlib/panel.patlib\n");
            var bad=PatValidator.validate(List.of(root));
            check(!bad.ok()&&bad.errors().getFirst().contains("panel.patlib:2:"),"physical include diagnostic");
            write(library,"pixel 1 1 #FFFFFF\n");
            var include=PatAssets.compile(roots,cache,errors::add);
            check(include.compiled()==1&&include.failures()==0,"valid library generated");
            write(library,"pixel 1 1 #000000\n");
            check(PatAssets.compile(roots,cache,errors::add).compiled()==1,"library invalidates group");
            write(library,"if joined_left==1\n    pixel 8 0 #FFFFFF\nend\n");
            check(!PatValidator.validate(List.of(root)).ok(),"validation executes all masks");
            var invalid=PatAssets.compile(roots,cache,errors::add);
            check(invalid.failures()==1&&invalid.keys().isEmpty(),"bad variant rejects entire group");
            write(library,"pixel 1 1 #FFFFFF\n");
            Path collision=root.resolve("assets/example/models/block/pat_connected/panel/0.patm");
            write(collision,"patm 1\nparent minecraft:block/cube_all\n");
            check(!PatValidator.validate(List.of(root)).ok(),"generated path collision rejected at build");
            var duplicate=PatAssets.compile(roots,cache,errors::add);
            check(duplicate.failures()==2&&duplicate.keys().isEmpty(),"generated group and conflicting source rejected at runtime");
            Files.delete(collision);
            // Archive-backed resources must behave like exploded resources.
            Path jar=tmp.resolve("fixture.jar");
            try(var fs=java.nio.file.FileSystems.newFileSystem(java.net.URI.create("jar:"+jar.toUri()),Map.of("create","true"))){
                Path target=fs.getPath("/assets/example/blockstates/panel.patc");write(target,SURFACE);
                var archive=PatAssets.compile(List.of(new PatAssets.AssetRoot("jar",fs.getPath("/assets"))),new PatAssets.Cache(0),errors::add);
                check(archive.failures()==0&&archive.keys().equals(first.keys()),"archive PATC discovery");
            }
        }finally{try(var files=Files.walk(tmp)){for(Path p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
    }
    public static void main(String[] args)throws Exception{
        connected();families();light();animation();assets();
        System.out.println("PASS: "+checks+" visual assertions (connected masks, generated assets, cache, emissive data, animation API)");
    }
}
