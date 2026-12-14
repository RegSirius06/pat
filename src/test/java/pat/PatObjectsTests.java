package pat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/** Inheritance, materials, lexical scope, alpha composition, and real resource integration. */
public final class PatObjectsTests {
    private static int checks;
    private static final String BASE = """
        abstract texture Base
            size 4 4
            background none
            param color body
            param int position = 1
            param bool enabled = true
            private layer frame
                rect 0 0 3 3 body
            end
            abstract layer detail
            layer signal
                if enabled
                    pixel position 3 #FFFFFF
                end
            end
        end
        """;
    private static final String CONCRETE = """
        extends Base
        set body #FF0000
        override layer detail
            rect 1 1 2 3 #0000FF
        end
        """;
    private static void check(boolean ok,String why) {
        checks++;if(!ok)throw new AssertionError(why);
    }
    private static PatTexture compile(String source) {return PatCompiler.compileTexture("pat 3\n"+source);}
    private static void invalid(String source,String... parts) {
        try { compile(source);throw new AssertionError("Invalid PAT 3 accepted:\n"+source); }
        catch(PatDiagnostic e) {
            check(e.line()>0&&!e.help().isBlank(),e.getMessage());
            for(String p:parts)check(e.getMessage().contains(p),e.getMessage());
        }
    }
    private static final class Recording implements PatRaster.Backend {
        int calls;
        @Override public PatImage render(int w,int h,int bg,List<PatRaster.Rect> rects) {
            calls++;return PatRaster.CPU.render(w,h,bg,rects);
        }
    }
    private static void write(Path p,String s)throws IOException {Files.createDirectories(p.getParent());Files.writeString(p,s);}
    private static int pixel(PatAssets.Snapshot snapshot,PatAssets.Key key,int x,int y)throws IOException {
        try(var stream=snapshot.open(key)) {return javax.imageio.ImageIO.read(stream).getRGB(x,y);}
    }
    public static void main(String[] args)throws IOException {
        var image=compile(BASE+CONCRETE).sheet();
        check(image.argb(0,0)==0xffff0000,"inherited private casing");
        check(image.argb(2,2)==0xff0000ff,"concrete layer override");
        check(image.argb(1,3)==0xffffffff,"overrides keep the inherited paint order");
        var variant=compile(BASE+"""
            abstract texture Mid extends Base
                set body #00FF00
                override layer detail
                    pixel 0 0 #FFFF00
                end
            end
            extends Mid
            set enabled false
            override layer detail
                pixel 2 1 #0000FF
            end
            """).sheet();
        check(variant.argb(0,0)==0xff00ff00&&variant.argb(2,1)==0xff0000ff&&variant.argb(1,3)==0xff00ff00,
            "multi-level inheritance, overrides, disabled boolean");
        check(compile(BASE+CONCRETE+"layer cut\n pixel 0 0 none\nend\n").sheet().argb(0,0)==0,
            "ordinary replacement layers can erase");
        check(compile(BASE+CONCRETE+"layer cut over\n pixel 0 0 none\nend\n").sheet().argb(0,0)==0xffff0000,
            "transparent source-over pixel cannot erase previous layers");
        String material="""
            material Steel
                color base #888888
                color edge #000000
            end
            material Copper extends Steel
                color base #BB7755
            end
            abstract texture Metal
                size 2 2
                param material skin = Steel
                param color mark = Steel.edge
                background skin.base
                layer edge
                    pixel 0 0 skin.edge
                    pixel 1 1 mark
                end
            end
            extends Metal
            set skin Copper
            set mark Copper.base
            """;
        var metal=compile(material).sheet();
        check(metal.argb(1,0)==0xffbb7755&&metal.argb(0,0)==0xff000000&&metal.argb(1,1)==0xffbb7755,
            "inherited material fields, alias palette and typed color assignment");
        String anim=BASE+CONCRETE+"""
            animation 4 2 interpolate
            layer cursor over
                pixel t 0 #00FF0080
            end
            """;
        var texture=compile(anim);var recording=new Recording();
        var fromBackend=PatCompiler.compileTexture("pat 3\n"+anim,recording);
        check(texture.equals(fromBackend)&&recording.calls>=4,"existing backend contract remains usable with composed layers");
        check(texture.frames()==4&&texture.frameTime()==2&&texture.interpolate(),"animation metadata inherited by PAT 3");
        for(int t=0;t<4;t++)check(texture.frame(t).argb(t,0)==0xff7f8000,"moving blended pixel, frame "+t);
        check(compile("size 1 1\nbackground #00000080\nlayer a over\npixel 0 0 #FFFFFF80\nend").sheet().argb(0,0)==0xc0aaaaaa,
            "correct straight-alpha blending for two translucent surfaces");
        // Independent floating-point reference, excluding the explicitly defined hidden-RGB alpha-zero case.
        var random=new Random(5271);
        for(int i=0;i<1000;i++) {
            int src=random.nextInt(),dst=random.nextInt();
            double sa=(src>>>24)/255.0,da=(dst>>>24)/255.0;
            double alpha=sa+da*(1-sa);
            int expected=(int)Math.round(alpha*255)<<24;
            if(sa==0)expected=dst;
            else if(da==0)expected=src;
            else for(int shift=0;shift<24;shift+=8) {
                double s=(src>>>shift)&255,d=(dst>>>shift)&255;
                expected|=(int)Math.floor((s*sa+d*da*(1-sa))/alpha+0.50000000001)<<shift;
            }
            check(PatRaster.sourceOver(src,dst)==expected,"source-over reference at "+i);
        }
        invalid(BASE+"extends Base\nset body #FF0000\n", "abstract layer 'detail'","override layer detail");
        invalid(BASE+CONCRETE.replace("set body #FF0000\n",""),"Required parameter 'body'","set body");
        invalid(BASE+CONCRETE+"override layer frame\nend\n", "Cannot override private layer");
        invalid(BASE+CONCRETE+"layer frame\nend\n", "already exists in the parent");
        invalid(BASE+CONCRETE+"override layer other\nend\n", "No inherited layer");
        invalid(BASE+CONCRETE+"set unknown 1\n", "Unknown parameter");
        invalid(BASE+CONCRETE+"set position #FFFFFF\n", "signed 32-bit integer");
        invalid(BASE+CONCRETE+"set enabled 1\n", "true or false");
        invalid(BASE+CONCRETE+"param color position = #FFFFFF\n", "already declared");
        invalid(BASE+CONCRETE+"layer bad\nif 0\npixel absent 0 body\nend\nend\n", "unknown variable: absent");
        invalid(BASE+CONCRETE+"layer bad\nif 0\npixel 0 0 absent\nend\nend\n", "unknown color: absent");
        invalid(BASE+CONCRETE+"layer bad\nlet position 2\nend\n", "reserved name: position");
        invalid(BASE+CONCRETE+"layer a\nlet local 1\nend\nlayer b\npixel local 0 body\nend\n", "unknown variable: local");
        invalid(BASE.replace("rect 0 0 3 3 body","rect 0 0 3+ 3 body")+CONCRETE,"expression 3+");
        invalid("texture A extends B\nsize 1 1\nend\ntexture B extends A\nend\nextends A\n", "Cyclic or too deep texture inheritance");
        invalid("material A extends B\nend\nmaterial B extends A\nend\nsize 1 1\n", "Cyclic or too deep material inheritance");
        var chain=new StringBuilder("texture T0\nsize 1 1\nend\n");
        for(int i=1;i<=32;i++)chain.append("texture T").append(i).append(" extends T").append(i-1).append("\nend\n");
        invalid(chain+"size 1 1\n", "inheritance exceeds 32 levels");
        var materialChain=new StringBuilder("material M0\ncolor base #FFFFFF\nend\n");
        for(int i=1;i<=32;i++)materialChain.append("material M").append(i).append(" extends M").append(i-1).append("\nend\n");
        invalid(materialChain+"size 1 1\n", "inheritance exceeds 32 levels");
        invalid("extends NotFound\n", "Unknown parent texture");
        invalid("material A extends NotFound\nend\nsize 1 1\n", "Unknown parent material");
        invalid("size 2 2\nparam material skin\n", "needs a default palette");
        invalid(material.replace("material Copper extends Steel","material Copper"), "lacks required color 'edge'");
        invalid(material.replace("set skin Copper","set skin Missing"), "Unknown material 'Missing'");
        invalid(material.replace("pixel 0 0 skin.edge","pixel 0 0 skin.extra"), "unknown color: skin.extra");
        invalid("size 1 1\nabstract texture Unused\nsize 1 1\nlayer bad\nif 0\npixel 0+ 0 none\nend\nend\nend\n", "expression 0+");
        invalid("size 1 1\nabstract texture Unused\nsize 1 1\nlayer bad\npixel missing 0 none\nend\nend\n", "unknown variable: missing");
        invalid("size 1 1\nlayer x\npixel 0 0 none\n", "Unexpected end of file");
        invalid("size 1 1\nlayer x nonsense\nend\n", "Invalid layer blend mode");
        invalid("size 1 1\nlayer x\nlet x 1/0\nend\n", "Division or remainder by zero");
        check(compile("size 1 1\nlayer x\nif 0\nlet x 1/0\nend\nend\n").sheet().argb(0,0)==0,"inactive arithmetic not evaluated");
        try { PatOptimizer.optimize("pat 3\n"+BASE+CONCRETE);throw new AssertionError("optimizer flattened inherited source"); }
        catch(IllegalArgumentException e){check(e.getMessage().contains("discard inherited structure"),"explicit optimizer refusal");}

        Path tmp=Files.createTempDirectory("pat-object-tests-");
        try {
            Path res=tmp.resolve("res"),ns=res.resolve("assets/sample"),lib=ns.resolve("patlib/base.patlib"),
                unused=ns.resolve("patlib/unused.patlib"),other=ns.resolve("patlib/other.patlib"),tex=ns.resolve("textures/item/test.pat");
            write(lib,"patlib 3\n"+BASE);
            write(other,"patlib 3\ninclude base.patlib\n");
            write(unused,"patlib 3\nabstract texture Later\nsize 1 1\nparam color c\nabstract layer fill\nend\n");
            write(tex,"pat 3\ninclude ../../patlib/base.patlib\ninclude ../../patlib/other.patlib\n"+CONCRETE);
            check(PatValidator.validate(List.of(res)).ok(),"standalone abstract library and diamond includes accepted");
            var key=new PatAssets.Key("sample","textures/item/test.png");
            var roots=List.of(new PatAssets.AssetRoot("sample",res.resolve("assets")));
            var cacheDir=tmp.resolve("cache");
            var snapshot=PatAssets.compile(roots,new PatAssets.Cache(0,cacheDir,1_000_000),s->{throw new AssertionError(s);});
            check(snapshot.compiled()==1&&pixel(snapshot,key,0,0)==0xffff0000,"inherited asset compiled");
            snapshot=PatAssets.compile(roots,new PatAssets.Cache(0,cacheDir,1_000_000),s->{throw new AssertionError(s);});
            check(snapshot.cacheHits()==1,"persistent object resource cache");
            write(lib,"patlib 3\n"+BASE.replace("rect 0 0 3 3 body","rect 0 0 3 3 #00FF00"));
            snapshot=PatAssets.compile(roots,new PatAssets.Cache(0,cacheDir,1_000_000),s->{throw new AssertionError(s);});
            check(snapshot.compiled()==1&&snapshot.cacheHits()==0&&pixel(snapshot,key,0,0)==0xff00ff00,"parent edit invalidates disk cache");
            write(lib,"patlib 3\n"+BASE.replace("rect 0 0 3 3 body","rect 0 0 3+ 3 body"));
            var bad=PatValidator.validate(List.of(res));
            check(!bad.ok()&&bad.errors().stream().anyMatch(s->s.contains(lib+":9:")&&s.contains("expression 3+")&&s.contains("included by "+tex)),"original library location: "+bad.errors());
            write(lib,"patlib 3\n"+BASE);
            write(unused,"patlib 3\nabstract texture Later\nsize 1 1\nlayer bad\npixel 1+ 0 none\nend\nend\n");
            bad=PatValidator.validate(List.of(res));
            check(!bad.ok()&&bad.errors().stream().anyMatch(s->s.contains(unused+":5:")&&s.contains("expression 1+")),"unused PAT 3 library rejected: "+bad.errors());
            Files.delete(unused);
            write(other,"patlib 3\ninclude other.patlib\n");
            bad=PatValidator.validate(List.of(res));
            check(!bad.ok()&&bad.errors().stream().anyMatch(s->s.contains("Cyclic PAT include")),"include-once cannot hide actual cycles");
        } finally {
            try(var paths=Files.walk(tmp)){for(Path p:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}
        }
        // Real PATC 2 example: same body for all 16 masks, same resource names as PATC 1.
        var key=new PatAssets.Key("test","blockstates/casing.json");
        String v2="""
            patc 2
            material Steel
                color base #123456
            end
            texture C
                size 2 2
                param material skin = Steel
                background skin.base
                layer border
                    if joined_top==0
                        line 0 0 1 0 #FFFFFF
                    end
                end
            end
            extends C
            """;
        String v1="patc 1\nsize 2 2\nbackground #123456\nif joined_top==0\nline 0 0 1 0 #FFFFFF\nend\n";
        var a=PatConnected.compile(key,v1,PatRaster.CPU);var b=PatConnected.compile(key,v2,PatRaster.CPU);
        check(a.keySet().equals(b.keySet()),"connected resource keys unchanged");
        for(var k:a.keySet())check(java.util.Arrays.equals(a.get(k),b.get(k)),"PATC 1/2 same output for "+k);
        System.out.println("PASS: "+checks+" object language assertions (inheritance, types, materials, scope, alpha, cache, PATC 2)");
    }
}
