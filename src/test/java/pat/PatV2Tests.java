package pat;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Regression tests for language v2, model generation, cache and backend boundary. */
public final class PatV2Tests {
    private static int checks;
    private static void check(boolean value,String what){checks++;if(!value)throw new AssertionError(what);}
    private static void invalid(String source,String part){
        try{PatCompiler.compileTexture(source);throw new AssertionError("accepted invalid source: "+source);}
        catch(IllegalArgumentException ex){check(ex.getMessage().contains(part),ex.getMessage());}
    }
    private static void badModel(String source,String part){
        try{PatModel.compile(source);throw new AssertionError("accepted invalid model");}
        catch(IllegalArgumentException ex){check(ex.getMessage().contains(part),ex.getMessage());}
    }
    private static void write(Path file,String text)throws IOException{Files.createDirectories(file.getParent());Files.writeString(file,text);}
    private static byte[] read(PatAssets.Snapshot s,PatAssets.Key key)throws IOException{try(var in=s.open(key)){return in==null?null:in.readAllBytes();}}
    public static void main(String[] args)throws Exception{
        String program="""
            pat 2
            size 8 6
            background none
            animation 4 2 interpolate
            palette
              A #AA55CC
              B #10203080
            end
            template mark x y
              pixel x y A
              pixel x+1 y B
            end
            mirror x
                use mark 0 0
            end
            mirror y
                pixel 0 1 #445566
            end
            repeat i 4
                pixel i 2 rgb(i*10,20,30)
            end
            for i 2 4
                pixel i 3 rgba(1,2,3,100+t)
            end
            if t%2==0
                pixel 7 5 A
            else
                pixel 7 5 B
            end
            gradient 0 5 4 5 #000000 #FFFFFF x
            ellipse 5 2 7 4 #777777
            matrix 4 1 2 1
            A.
            end
            """;
        PatTexture tex=PatCompiler.compileTexture(program);
        check(tex.frames()==4&&tex.frameHeight()==6&&tex.sheet().height()==24&&tex.frameTime()==2&&tex.interpolate(),"animation fields");
        check(new String(tex.metadata(),java.nio.charset.StandardCharsets.UTF_8).contains("\"height\":6"),"metadata dimensions");
        check(tex.frame(0).argb(0,0)==0xffaa55cc&&tex.frame(0).argb(7,0)==0xffaa55cc,"mirror x and template");
        check(tex.frame(0).argb(1,0)==0x80102030&&tex.frame(0).argb(6,0)==0x80102030,"template rgba");
        check(tex.frame(0).argb(0,1)==0xff445566&&tex.frame(0).argb(0,4)==0xff445566,"mirror y");
        check(tex.frame(0).argb(3,2)==0xff1e141e,"repeat and rgb expression");
        check(tex.frame(3).argb(3,3)==0x67010203,"for and t alpha");
        check(tex.frame(0).argb(7,5)==0xffaa55cc&&tex.frame(1).argb(7,5)==0x80102030,"conditional frames");
        check(tex.frame(0).argb(2,5)==0xff808080,"gradient midpoint");
        check(tex.frame(0).argb(6,3)==0xff777777,"ellipse centre");
        check(tex.frame(0).argb(4,1)==0xffaa55cc&&tex.frame(0).argb(5,1)==0,"matrix");
        check(PatOptimizer.optimize(program).equals(program),"preserve animated source");
        check(PatCompiler.compile("pat 2\nsize 2 1\npixel 1 0 rgb(clamp(300,0,255),min(5,9),abs(-3))").argb(1,0)==0xffff0503,"formula functions");
        var calls=new AtomicInteger();PatRaster.Backend reference=(w,h,bg,rects)->{calls.incrementAndGet();return PatRaster.CPU.render(w,h,bg,rects);};
        check(PatCompiler.compileTexture(program,reference).equals(tex)&&calls.get()==4,"backend dispatch per frame, identical output");
        check(PatCompiler.compileTexture("pat 1\nsize 3 3\nline 0 0 2 2 #FFFFFF\npixel 1 1 none",reference).sheet().argb(1,1)==0,"v1 backend parity");
        calls.set(0);
        String many="pat 2\nsize 1 1\nrepeat i 70000\npixel 0 0 #123456\nend";
        check(PatCompiler.compileTexture(many,reference).sheet().argb(0,0)==0xff123456&&calls.get()==0,"bounded plan falls back to CPU");
        String head="pat 2\nsize 4 4\n";
        invalid(head+"repeat i -1\nend","negative repeat");
        invalid(head+"repeat i 100001\nend","loop count");
        invalid(head+"let x 1/0","zero");
        invalid(head+"let x 2147483647+1","overflow");
        invalid(head+"pixel 0 0 rgb(256,0,0)","out of range");
        invalid(head+"let x unknown","unknown variable");
        invalid(head+"repeat i 2\npixel 0 0 none","unexpected end");
        invalid(head+"template r\nuse r\nend\nuse r","nesting limit");
        invalid(head+"matrix 0 0 2 1\n...\nend","matrix row");
        invalid(head+"animation 257 1","invalid animation");
        invalid("pat 2\nsize 64 64\nrepeat i 100000\nrect 0 0 63 63 #123456\nend","work budget");
        String model="""
            patm 1
            parent minecraft:block/block
            ambientocclusion false
            texture side sample:block/steel
            element 0 0 0 8.5 16 16
              face north #side 0 0 8 16 90
              face up #side
              rotation 8 8 8 y 22.5 true
              shade false
            end
            """;
        String json=PatModel.compile(model);
        check(json.contains("\"to\":[8.5,16,16]")&&json.contains("\"rotation\":90")&&json.contains("\"angle\":22.5")&&json.contains("\"shade\":false"),"model JSON geometry/UV/rotations");
        badModel("patm 1\nparent bad","namespace");
        badModel("patm 1\nelement 4 0 0 3 1 1\nfaces #a\nend","from must");
        badModel("patm 1\nelement 0 0 0 1 1 1\nfaces #a\nface up #a\nend","duplicate face");
        Path tmp=Files.createTempDirectory("pat-v2-");
        try{
            Path assets=tmp.resolve("assets"),source=assets.resolve("sample/textures/item/example.pat"),lib=assets.resolve("sample/lib/colors.patlib"),disk=tmp.resolve("cache");
            write(lib,"palette\nA #112233\nend\n");
            write(source,"pat 2\nsize 4 4\nanimation 2 3\ninclude ../../lib/colors.patlib\npixel t 0 A\n");
            write(assets.resolve("sample/models/item/custom.patm"),model);
            var roots=List.of(new PatAssets.AssetRoot("test",assets));var errors=new ArrayList<String>();
            var key=new PatAssets.Key("sample","textures/item/example.png");var meta=new PatAssets.Key("sample","textures/item/example.png.mcmeta");var mk=new PatAssets.Key("sample","models/item/custom.json");
            var initial=PatAssets.compile(roots,new PatAssets.Cache(0,disk,1_000_000),errors::add);
            check(initial.compiled()==2&&initial.keys().size()==3&&initial.failures()==0,"animated model pack");
            check(Arrays.equals(read(initial,mk),json.getBytes(java.nio.charset.StandardCharsets.UTF_8)),"model resource bytes");
            check(PatCompiler.compileTexture(source).frame(1).argb(1,0)==0xff112233,"namespace include root for CLI");
            var warm=PatAssets.compile(roots,new PatAssets.Cache(0,disk,1_000_000),errors::add);
            check(warm.cacheHits()==2&&warm.compiled()==0&&Arrays.equals(read(warm,key),read(initial,key))&&Arrays.equals(read(warm,meta),read(initial,meta)),"disk cache across new cache objects");
            write(lib,"palette\nA #ABCDEF\nend\n");
            var changed=PatAssets.compile(roots,new PatAssets.Cache(0,disk,1_000_000),errors::add);
            check(changed.compiled()==1&&changed.cacheHits()==1&&!Arrays.equals(read(changed,key),read(initial,key)),"include changes invalidate cache");
            try(var files=Files.list(disk)){for(Path p:files.toList())Files.writeString(p,"corrupt");}
            var repaired=PatAssets.compile(roots,new PatAssets.Cache(0,disk,1_000_000),errors::add);
            check(repaired.compiled()==2&&repaired.failures()==0&&Arrays.equals(read(repaired,key),read(changed,key)),"corrupt disk cache rebuilt");
            write(lib,"include colors.patlib\n");
            var cycle=PatAssets.compile(roots,new PatAssets.Cache(0),errors::add);
            check(cycle.failures()==1&&cycle.open(key)==null,"include cycle rejected");
            write(lib,"include ../../../escape.patlib\n");
            var escape=PatAssets.compile(roots,new PatAssets.Cache(0),errors::add);
            check(escape.failures()==1&&escape.open(key)==null,"include traversal rejected");
        }finally{try(var files=Files.walk(tmp)){for(Path p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
        System.out.println("PASS: "+checks+" v2 assertions (language, CPU backend, animation, models, persistent cache, includes)");
    }
}
