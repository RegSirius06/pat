package pat;

import java.util.*;
import java.nio.charset.StandardCharsets;

/** Deterministic lossless encoding. Heuristic: not a proof of globally minimal source length. */
public final class PatOptimizer {
    private PatOptimizer() {}
    private static final String SYMBOLS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789_";
    public static String optimize(String source) {
        if(source.lines().map(s -> s.split("//",2)[0].strip()).filter(s -> !s.isEmpty())
                .findFirst().orElse("").matches("pat\\s+3"))
            throw new IllegalArgumentException("PAT 3 optimization would discard inherited structure. Compile to PNG and import it only if you explicitly want a flat image.");
        if(source.lines().map(s -> s.split("//",2)[0].strip()).filter(s -> !s.isEmpty())
                .findFirst().orElse("").matches("pat\\s+4"))
            throw new IllegalArgumentException("PAT 4 optimization would discard image references. Export a PNG explicitly.");
        PatTexture texture=PatCompiler.compileTexture(source);
        if(texture.animated())return source; // Never flatten a sprite sheet and lose animation metadata.
        PatImage image=texture.sheet();
        if(image.width()*image.height()>65_536)return source;
        String compressed=encode(image);
        // Never increase source byte size, even if hand-written primitives are already shorter.
        return bytes(compressed) < bytes(source) ? compressed : source;
    }
    private static int bytes(String s) { return s.getBytes(StandardCharsets.UTF_8).length; }
    public static String encode(PatImage image) {
        int[] data=image.copyPixels(); int w=image.width(), h=image.height();
        if(data.length>65_536)throw new IllegalArgumentException("optimizer/import limit: 65536 pixels");
        Map<Integer,Integer> counts=new HashMap<>();
        for (int c:data) counts.merge(c,1,Integer::sum);
        List<Integer> colors=new ArrayList<>(counts.keySet());
        colors.sort(Comparator.<Integer>comparingInt(counts::get).reversed().thenComparingInt(Integer::intValue));
        Map<Integer,String> codes=new HashMap<>();
        int k=0;
        for (int c:colors) {
            if (c==0) codes.put(c,".");
            else if (k<SYMBOLS.length()) codes.put(c,String.valueOf(SYMBOLS.charAt(k++)));
            else codes.put(c,hex(c));
        }
        int bg=colors.getFirst();
        StringBuilder head=new StringBuilder("pat 1\nsize ").append(w).append(' ').append(h)
            .append("\nbackground ").append(codes.get(bg)).append('\n');
        if (k>0) {
            head.append("palette\n");
            for (int c:colors) if (c!=0 && codes.get(c).length()==1) head.append(codes.get(c)).append(' ').append(hex(c)).append('\n');
            head.append("end\n");
        }
        StringBuilder matrix=new StringBuilder(head).append("matrix\n");
        boolean compact=colors.size() <= SYMBOLS.length()+(counts.containsKey(0)?1:0);
        for (int y=0;y<h;y++) {
            for (int x=0;x<w;x++) {
                if (!compact && x>0) matrix.append(' ');
                matrix.append(codes.get(data[y*w+x]));
            }
            matrix.append('\n');
        }
        matrix.append("end\n");
        StringBuilder shapes=new StringBuilder(head);
        boolean[] covered=new boolean[data.length];
        for (int y=0;y<h;y++) for (int x=0;x<w;x++) {
            int idx=y*w+x,c=data[idx];
            if (covered[idx] || c==bg) continue;
            int endX=x, endY=y;
            while (endX+1<w && data[y*w+endX+1]==c && !covered[y*w+endX+1]) endX++;
            outer: while (endY+1<h) {
                for (int xx=x;xx<=endX;xx++) if (data[(endY+1)*w+xx]!=c || covered[(endY+1)*w+xx]) break outer;
                endY++;
            }
            for (int yy=y;yy<=endY;yy++) Arrays.fill(covered,yy*w+x,yy*w+endX+1,true);
            if (x==endX && y==endY) shapes.append("pixel ").append(x).append(' ').append(y).append(' ');
            else shapes.append(x==endX || y==endY ? "line " : "rect ").append(x).append(' ').append(y).append(' ').append(endX).append(' ').append(endY).append(' ');
            shapes.append(codes.get(c)).append('\n');
        }
        // Also compare against a no-palette encoding of the same shapes (useful for very simple images).
        String direct=shapes.toString();
        int start=direct.indexOf('\n',direct.indexOf("background "))+1;
        if (k>0) start=direct.indexOf("\nend\n",start-1)+5;
        StringBuilder literals=new StringBuilder("pat 1\nsize ").append(w).append(' ').append(h)
            .append("\nbackground ").append(hex(bg)).append('\n');
        Map<String,String> lookup=new HashMap<>();
        for (int c:colors) lookup.put(codes.get(c),hex(c));
        for (String line:direct.substring(start).split("\n")) if (!line.isEmpty()) {
            int space=line.lastIndexOf(' ');
            literals.append(line,0,space+1).append(lookup.get(line.substring(space+1))).append('\n');
        }
        String result=matrix.toString();
        if (bytes(direct)<bytes(result)) result=direct;
        if (bytes(literals.toString())<bytes(result)) result=literals.toString();
        if (!image.equals(PatCompiler.compile(result))) throw new IllegalStateException("lossless optimizer invariant failed");
        return result;
    }
    private static String hex(int argb) {
        if (argb==0) return "none";
        int a=argb>>>24;
        return a==255 ? String.format(Locale.ROOT,"#%06X",argb&0xffffff)
            : String.format(Locale.ROOT,"#%08X",(argb<<8)|a);
    }
}
