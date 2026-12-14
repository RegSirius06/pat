package pat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import pat.PatAssembly.Cell;
import pat.PatAssembly.Plan;
import pat.PatAssembly.Phase;
import pat.PatTransform.Affine;
import pat.PatTransform.Vec3;

public final class PatAssemblyTests {
    private static int checks;
    private static void test(boolean ok,String what) {
        checks++;
        if (!ok) throw new AssertionError(what);
    }
    private static void reject(Runnable op,String message) {
        try { op.run(); throw new AssertionError("Expected rejection: "+message); }
        catch (IllegalArgumentException ex) { test(ex.getMessage().contains(message),ex.getMessage()); }
    }
    private static final String SHELL = """
        model Frame
            texture alloy sample:block/steel
            texture particle #alloy
            element body 0 0 0 16 16 16
                faces #alloy 0 0 16 16
            end
            element rim 0 16 0 16 17 16
                faces #alloy
            end
        end
        model Machine extends Frame
            override texture alloy sample:block/copper
            remove element rim
            override element body 2 0 2 14 32 14
                faces #alloy
                emissive
            end
        end
        """;
    private static void geometry() {
        String input = "patm 2\n"+SHELL+"export Machine\n";
        var out = PatModel.compile(input);
        test(out.contains("[14,32,14]") && !out.contains("17") && out.contains("block_light"),"replacement and removal");
        test(out.contains("sample:block/copper") && !out.contains("sample:block/steel"),"rebound texture");
        var parent = PatModel.compile(input.replace("export Machine","export Frame"));
        test(parent.contains("sample:block/steel") && parent.contains("[16,17,16]"),"base untouched");
        reject(() -> PatModel.compile(input.replace("extends Frame","extends Machine")),"Cyclic geometry");
        reject(() -> PatModel.compile(input.replace("extends Frame","extends Absent")),"Unknown base");
        reject(() -> PatModel.compile(input.replace("override texture","texture")),"Use override");
        reject(() -> PatModel.compile(input.replace("remove element rim","remove element typo")),"No inherited");
        reject(() -> PatModel.compile(input.replace("sample:block/steel","#particle")),"Cyclic texture alias");
        reject(() -> PatModel.compile(input.replace("faces #alloy 0","faces #missing 0")),"Unknown texture alias");
        reject(() -> PatModel.compile(input.replace("16 17 16","16 33 16")),"out of range");
        reject(() -> PatModel.compile(input.replace("export Machine","export Typo")),"Export one");
        reject(() -> PatModel.compile(input+"model Bad extends Bad\nend\n"),"Cyclic geometry");
        reject(() -> PatModel.compile(input+"export Frame\n"),"exactly one");
    }

    private static final String BADGE = """
        pat 4
        size 8 8
        background none
        image badge
            pat 2
            size 2 3
            background none
            pixel 0 0 #FF0000
            pixel 1 0 #00FF00
            pixel 1 2 #0000FF
        endimage
        """;
    private static void composition() {
        PatImage image = PatCompiler.compile(BADGE+"paste badge 1 2 rotate 90 scale 2");
        test(image.argb(5,2)==0xffff0000 && image.argb(6,3)==0xffff0000,"nearest clockwise");
        test(image.argb(1,4)==0xff0000ff && image.argb(6,5)==0xff00ff00,"rotation of non-square input");
        test(image.argb(0,0)==0 && image.argb(1,2)==0,"transparent background");
        var masked = PatCompiler.compile(BADGE+"""
            image mask
                pat 1
                size 2 3
                background none
                pixel 0 0 #FFFFFF80
            endimage
            paste badge 0 0 mask mask opacity 128 flip x
            """);
        test(masked.argb(1,0)==0x40ff0000 && masked.argb(0,0)==0,"mask, flip and opacity");
        var blended = PatCompiler.compile(BADGE.replace("background none\nimage","background #0000FF\nimage")
                +"paste badge 0 0 opacity 128\npaste badge 4 0 replace\n");
        test(blended.argb(0,0)==0xff80007f && blended.argb(0,1)==0xff0000ff && blended.argb(4,1)==0,"over vs replace");
        var cropped = PatCompiler.compile(BADGE+"paste badge 0 0 crop 1 1 1 2 rotate 270");
        test(cropped.argb(1,0)==0xff0000ff,"crop before rotation");
        String animated = """
            pat 4
            size 1 1
            animation 2 4 interpolate
            image light
                pat 2
                size 1 1
                animation 2 2
                pixel 0 0 rgb(t,0,0)
            endimage
            paste light 0 0
            """;
        var t = PatCompiler.compileTexture(animated);
        test(t.frames()==2 && t.frameTime()==4 && t.interpolate() && t.frame(1).argb(0,0)==0xff010000,"frame timing");
        reject(() -> PatCompiler.compile(animated.replace("2 4","3 4")),"needs animation");
        reject(() -> PatCompiler.compile(BADGE+"paste badge 7 0"),"past the canvas");
        reject(() -> PatCompiler.compile(BADGE+"paste badge 0 0 scale 2 scale 2"),"Duplicate");
        reject(() -> PatCompiler.compile(BADGE+"paste badge 0 0 rotate 45"),"rotate 0");
        reject(() -> PatCompiler.compile(BADGE+"paste badge 0 0 crop 1 0 2 2"),"integer");
        reject(() -> PatCompiler.compile(BADGE+"paste badge 0 0 mask absent"),"Unknown image");
        reject(() -> PatCompiler.compile(BADGE+"paste badge 0"),"Missing argument");
        reject(() -> PatOptimizer.optimize(BADGE+"paste badge 0 0"),"discard image references");
        reject(() -> PatCompiler.compile(BADGE.replace("pixel 1 2","pixel 1+ 2")+"paste badge 0 0"),"PAT line 10");
        // Compare all 16 flip/rotation combinations with forward-mapped source coordinates.
        for(int angle : new int[]{0,90,180,270}) for(String flip : List.of("","x","y","xy")) {
            var result = PatCompiler.compile(BADGE+"paste badge 0 0 rotate "+angle+(flip.isEmpty()?"":" flip "+flip));
            int[] colors={0xffff0000,0xff00ff00,0,0,0,0xff0000ff};
            for(int i=0;i<6;i++) {
                int x=flip.contains("x")?1-i%2:i%2, y=flip.contains("y")?2-i/2:i/2, w=2,h=3;
                for(int r=0;r<angle;r+=90) { int old=x; x=h-1-y; y=old; int n=w; w=h; h=n; }
                test(result.argb(x,y)==colors[i],"flip and rotation "+flip+" "+angle);
            }
        }
    }

    private static void integration() throws Exception {
        Path tmp=Files.createTempDirectory("pat-assembly-");
        try {
            var dir=Files.createDirectories(tmp.resolve("assets/fixture/textures/block"));
            var base=dir.resolve("base.pat");
            var out=dir.resolve("dial.pat");
            Files.writeString(base,"pat 2\nsize 2 2\nbackground #FFFFFF\n");
            Files.writeString(out,"pat 4\nsize 2 2\nimage icon base.pat\npaste icon 0 0\n");
            var model=Files.createDirectories(tmp.resolve("assets/fixture/models/block")).resolve("shell.patm");
            var lib=Files.createDirectories(tmp.resolve("assets/fixture/patlib")).resolve("shell.patlib");
            Files.writeString(lib,"patlib geometry\n"+SHELL);
            Files.writeString(model,"patm 2\ninclude ../../patlib/shell.patlib\ninclude ../../patlib/shell.patlib\nexport Machine\n");
            var roots=List.of(new PatAssets.AssetRoot("test",tmp.resolve("assets")));
            var cache=new PatAssets.Cache(1024*1024);
            var errors=new ArrayList<String>();
            test(PatValidator.validate(List.of(tmp)).ok(),"integration project");
            test(PatAssets.compile(roots,cache,errors::add).compiled()==3,errors.toString());
            test(PatAssets.compile(roots,cache,errors::add).cacheHits()==3,"all warm");
            Files.writeString(base,"pat 2\nsize 2 2\nbackground #FF0000\n");
            test(PatAssets.compile(roots,cache,errors::add).compiled()==2,"image change invalidates both");
            test(PatCompiler.compile(out).argb(0,0)==0xffff0000,"read actual image");
            Files.writeString(lib,"patlib geometry\n"+SHELL.replace("sample:block/copper","sample:block/iron"));
            test(PatAssets.compile(roots,cache,errors::add).compiled()==1,"parent change invalidates child");
            Files.writeString(lib,"patlib geometry\n"+SHELL.replace("16 17 16","16 33 16"));
            test(PatValidator.validate(List.of(tmp)).errors().getFirst().contains(lib+":8:"),"original geometry line");
            Files.writeString(base,"pat 2\nsize 2 2\npixel typo 0 #010101\n");
            test(PatValidator.validate(List.of(tmp)).errors().stream().anyMatch(e -> e.contains(base+":3:") && e.contains("included by "+out)),"physical image line");
            Files.writeString(out,"pat 4\nsize 2 2\nimage icon ../../../outside.pat\npaste icon 0 0\n");
            test(PatValidator.validate(List.of(tmp)).errors().stream().anyMatch(e -> e.contains("PAT-I002")),"confined image reference");
        } finally {
            try (var paths=Files.walk(tmp)) { for(var p:paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p); }
        }
    }

    private static void motion() {
        var cells = new ArrayList<>(List.of(new Cell<>(-1,0,0,"copper"),new Cell<>(0,1,1,"iron")));
        var plan = Plan.preserve(cells);
        cells.clear();
        var player = PatApi.assembly(plan,20,false);
        player.setAssembled(true,10);
        for(int i=0;i<=80;i++) {
            double now=10+i*0.25;
            player.setAssembled(true,now);
            var frame=player.frame(now);
            Map<String,Vec3> positions=new HashMap<>();
            frame.draw((key,pose) -> positions.put(key,pose.point(Vec3.ZERO)));
            test(positions.equals(Map.of("copper",new Vec3(-16,0,0),"iron",new Vec3(0,16,16))),"mixed material and coordinates");
            test(Math.abs(frame.progress()-i*i*(240.0-2*i)/512000)<1e-8,"smooth timing");
        }
        test(player.frame(30).phase()==Phase.ASSEMBLED,"complete");
        player.setAssembled(false,31);
        var mid=player.frame(38.25);
        player.setAssembled(true,38.25);
        test(mid.progress()==player.frame(38.25).progress(),"continuous reversal");
        test(player.frame(46).phase()==Phase.ASSEMBLED,"remaining duration only");
        reject(() -> Plan.preserve(List.of(new Cell<>(0,0,0,"x"),new Cell<>(0,0,0,"y"))),"Two cells");
        reject(() -> PatApi.assembly(plan,0,false),"positive");
        reject(() -> player.frame(Double.NaN),"Non-finite");

        var replacement = new Plan<>(plan.originals(),List.of(new Cell<>(0,0,0,"press")),new Vec3(8,16,8));
        var folding = PatApi.assembly(replacement,32,false);
        folding.setAssembled(true,0);
        folding.setAssembled(false,32);
        var forward = PatApi.assembly(replacement,32,false);
        forward.setAssembled(true,0);
        for (int i=0;i<=256;i++) {
            var a=forward.frame(i/8.0);
            var b=folding.frame(64-i/8.0);
            test(a.cells().equals(b.cells()) && a.transform().equals(b.transform()),"reversible geometry");
            test(a.cells().size()==(i<128?2:1),"no overlapping model sets");
            test(a.transform().point(replacement.pivot()).equals(replacement.pivot()),"fixed press joint");
        }
    }

    public static void main(String[] args) throws Exception {
        geometry();
        composition();
        integration();
        motion();
        System.out.println("PASS: "+checks+" assembly assertions (geometry, images, cache, animation)");
    }
}
