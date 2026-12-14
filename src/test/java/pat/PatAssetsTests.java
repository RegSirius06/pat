package pat;
import java.nio.file.*;
import java.net.URI;
import java.io.*;
import java.util.*;
import javax.imageio.ImageIO;
public final class PatAssetsTests {
    private static int checks;
    private static void check(boolean ok,String message) {checks++; if(!ok) throw new AssertionError(message);}
    private static void write(Path file,String text) throws IOException {Files.createDirectories(file.getParent()); Files.writeString(file,text);}
    private static String src(String color) {return "pat 1\nsize 16 8\nbackground none\nrect 2 2 5 5 "+color+"\npixel 3 3 none\n";}
    private static PatAssets.Key key(String ns,String name) {return new PatAssets.Key(ns,"textures/"+name+".png");}
    private static int color(PatAssets.Snapshot snap,PatAssets.Key key,int x,int y) throws IOException {
        try(var in=snap.open(key)) {var img=ImageIO.read(in); check(img.getWidth()==16&&img.getHeight()==8,"non-square PNG"); return img.getRGB(x,y);}
    }
    public static void main(String[] args) throws Exception {
        Path tmp=Files.createTempDirectory("pat-test-");
        try {
            Path a=tmp.resolve("exploded/assets"), p=a.resolve("one/textures/block/first.pat");
            write(p,src("#112233")); write(a.resolve("one/pat/item/legacy.pat"),src("#112233"));
            write(a.resolve("one/textures/item/bad.pat"),"pat 1\nsize 16 8\nrect nope\n");
            write(a.resolve("one/models/ignore.pat"),src("#112233"));
            Path zip=tmp.resolve("other.jar");
            try(var fs=FileSystems.newFileSystem(URI.create("jar:"+zip.toUri()),Map.of("create","true"))) {
                Path b=fs.getPath("/assets"); write(b.resolve("two/textures/item/second.pat"),src("#AABBCC80"));
                var roots=List.of(new PatAssets.AssetRoot("exploded",a),new PatAssets.AssetRoot("jar",b),new PatAssets.AssetRoot("missing",tmp.resolve("missing")));
                var cache=new PatAssets.Cache(1024*1024); var errors=new ArrayList<String>();
                var first=PatAssets.compile(roots,cache,errors::add);
                var k1=key("one","block/first"); var k2=key("two","item/second");
                check(first.keys().size()==3,"two namespaces, legacy and canonical"); check(first.namespaces().equals(Set.of("one","two")),"namespace list");
                check(first.compiled()==2&&first.cacheHits()==1&&first.failures()==1,"deduplication and invalid source");
                check(errors.getFirst().contains("bad.png")&&errors.getFirst().contains("bad.pat:3:"),"diagnostics");
                check(color(first,k1,0,0)==0,"background none"); check(color(first,k1,3,3)==0,"erase pixel");
                check(color(first,k1,2,2)==0xff112233,"opaque pixel"); check(color(first,k2,2,2)==0x80aabbcc,"alpha pixel");
                check(first.open(key("one","item/missing"))==null,"absent resource");
                errors.clear(); var next=PatAssets.compile(roots,cache,errors::add);
                check(next.compiled()==0&&next.cacheHits()==3,"warm reload");
                write(p,src("#FFEEDD")); next=PatAssets.compile(roots,cache,errors::add);
                check(next.compiled()==1&&next.cacheHits()==2,"source mutation invalidates cache");
                check(color(next,k1,2,2)==0xffffeedd,"new PNG"); check(color(first,k1,2,2)==0xff112233,"immutable old snapshot");
                Files.delete(p); next=PatAssets.compile(roots,cache,errors::add); check(next.open(k1)==null,"deletion invalidates resource");
                write(a.resolve("two/pat/item/second.pat"),src("#000000")); errors.clear(); next=PatAssets.compile(roots,cache,errors::add);
                check(next.open(k2)==null&&next.failures()==2,"duplicate resource omitted"); check(errors.stream().anyMatch(x->x.contains("duplicate PAT resource two:textures/item/second.png")),"duplicate diagnostic");
                next=PatAssets.compile(List.of(new PatAssets.AssetRoot("jar",b)),new PatAssets.Cache(0),errors::add);
                check(next.compiled()==1&&next.cacheHits()==0,"cache disabled");
            }
        } finally {try(var paths=Files.walk(tmp)) { for(Path path:paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path); }}
        System.out.println("PASS: "+checks+" asset assertions (directory/JAR, alpha, cache, reload, diagnostics)");
    }
}
