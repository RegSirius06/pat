package pat;

import java.nio.file.*;
import java.util.*;

public final class PatTests {
    private static int checks;
    static void check(boolean b,String message) { checks++; if (!b) throw new AssertionError(message); }
    static void invalid(String source,String contains) {
        try { PatCompiler.compile(source); throw new AssertionError("accepted invalid source"); }
        catch (IllegalArgumentException ex) { check(ex.getMessage().contains(contains),ex.getMessage()); }
    }
    static void roundtrip(PatImage image) {
        String encoded=PatOptimizer.encode(image);
        check(image.equals(PatCompiler.compile(encoded)),"pixel round-trip");
        check(encoded.equals(PatOptimizer.encode(image)),"determinism");
    }
    public static void main(String[] args) throws Exception {
        String source="""
            pat 1
            size 8 4
            background bg
            palette
              bg #123456
              X #AABBCC80
            end
            rect 3 2 1 1 X
            line 0 0 3 3 #FFFFFF
            pixel 1 1 none
            outline 5 0 7 3 #00FF00
            matrix 4 1 2 2
            X.
            .X
            end
            """;
        PatImage image=PatCompiler.compile(source);
        check(image.width()==8 && image.height()==4,"size");
        check(image.argb(0,0)==0xffffffff && image.argb(3,3)==0xffffffff,"line endpoints");
        check(image.argb(2,2)==0xffffffff && image.argb(1,1)==0,"layering");
        check(image.argb(3,1)==0x80aabbcc,"alpha and rectangle");
        check(image.argb(4,1)==0x80aabbcc && image.argb(5,1)==0,"partial matrix");
        check(image.argb(7,2)==0xff00ff00 && image.argb(6,2)==0xff123456,"outline");
        check(image.argb(0,3)==0xff123456,"background");
        roundtrip(image);
        for (int[] endpoints: new int[][]{{0,0,7,3},{7,0,0,3},{0,3,7,0},{7,3,0,0},{4,3,0,0},{1,0,2,3},{2,3,1,0},{7,3,7,0},{0,0,0,0}}) {
            var line=PatCompiler.compile("pat 1\nsize 8 4\nline "+endpoints[0]+" "+endpoints[1]+" "+endpoints[2]+" "+endpoints[3]+" #FFFFFF\n");
            check(line.argb(endpoints[0],endpoints[1])==-1 && line.argb(endpoints[2],endpoints[3])==-1,"line endpoints all octants");
            long n=Arrays.stream(line.copyPixels()).filter(p->p==-1).count();
            check(n==Math.max(Math.abs(endpoints[0]-endpoints[2]),Math.abs(endpoints[1]-endpoints[3]))+1,"line pixel count");
        }
        invalid("pat 99\nsize 1 1", "pat 1");
        invalid("pat 1\nsize 0 1", "size");
        invalid("pat 1\nsize 4096 4096", "size");
        invalid("pat 1\nsize 1 1\npixel -1 0 none", "bounds");
        invalid("pat 1\nsize 1 1\nbackground #XYZXYZ", "#RRGGBB");
        invalid("pat 1\nsize 1 1\nbackground absent", "unknown color");
        invalid("pat 1\nsize 2 1\nmatrix\n.\nend", "matrix row");
        invalid("pat 1\nsize 2 1\nmatrix 0 0 2147483647 1\n..\nend", "bounds");
        invalid("pat 1\nsize 1 1\npalette\nA #112233\nA #334455\nend", "duplicate");
        invalid("pat 1\nsize 1 1\nwrong", "unknown command");
        int[] p=image.copyPixels(); p[0]=0; check(image.argb(0,0)==-1,"immutable");
        for (int c:new int[]{0,-1,0x00123456,0x80112233}) { int[] solid=new int[256]; Arrays.fill(solid,c); roundtrip(new PatImage(16,16,solid)); }
        Random r=new Random(42);
        for (int i=0;i<300;i++) {
            int w=r.nextInt(1,33), h=r.nextInt(1,33); int[] data=new int[w*h];
            int[] palette=new int[r.nextInt(1,100)];
            for (int j=1;j<palette.length;j++) palette[j]=r.nextInt();
            for (int j=0;j<data.length;j++) data[j]=palette[r.nextInt(palette.length)];
            roundtrip(new PatImage(w,h,data));
        }
        String redundant="pat 1\nsize 16 16\n"+"rect 0 0 15 15 #112233\n".repeat(32);
        String opt=PatOptimizer.optimize(redundant);
        check(opt.length()<redundant.length(),"size reduction");
        check(PatCompiler.compile(opt).equals(PatCompiler.compile(redundant)),"optimize exact");
        check(PatOptimizer.optimize(source).getBytes(java.nio.charset.StandardCharsets.UTF_8).length<=source.getBytes(java.nio.charset.StandardCharsets.UTF_8).length,"no expansion");
        Path tmp=Files.createTempFile("pat-test", ".png");
        try {
            PatImage alpha=new PatImage(4,1,new int[]{0,0x00123456,0x80112233,0xffaabbcc});
            PatPng.write(alpha,tmp); check(alpha.equals(PatPng.read(tmp)),"PNG RGBA round-trip");
            PatPng.write(image,tmp); check(image.equals(PatPng.read(tmp)),"PNG rectangular round-trip");
        } finally { Files.deleteIfExists(tmp); }
        System.out.println("PASS: "+checks+" assertions, including 300 randomized optimizer cases");
    }
}
