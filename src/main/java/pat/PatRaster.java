package pat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/** Ordered, inclusive rectangles. The last writer wins, including transparent pixels. */
public final class PatRaster {
    private PatRaster() {}
    public record Rect(int x0, int y0, int x1, int y1, int argb) {}
    @FunctionalInterface public interface Backend {
        PatImage render(int width, int height, int background, List<Rect> rectangles);
    }
    public static final Backend CPU = (width, height, background, rectangles) -> {
        int[] pixels = new int[width * height];
        Arrays.fill(pixels, background);
        for (Rect r : rectangles) {
            for (int y = r.y0; y <= r.y1; y++) {
                Arrays.fill(pixels, y * width + r.x0, y * width + r.x1 + 1, r.argb);
            }
        }
        return new PatImage(width, height, pixels);
    };
    // Integer straight-alpha source-over, rounded to nearest. All intermediates fit in int.
    static int sourceOver(int src,int dst) {
        int a=src>>>24,b=dst>>>24;
        if(a==0)return dst;
        if(a==255||b==0)return src;
        int denom=a*255+b*(255-a);
        int out=((denom+127)/255)<<24;
        for(int shift=0;shift<=16;shift+=8) {
            int c=(src>>>shift)&255,d=(dst>>>shift)&255;
            out|=((c*a*255+d*b*(255-a)+denom/2)/denom)<<shift;
        }
        return out;
    }
    /** Bounded recording; pathological sources switch to direct CPU rendering. */
    static final class Canvas {
        private static final int MAX_RECTS = 65_536;
        final int width, height, background;
        final Backend backend;
        final PatLimits limits;
        private final List<Rect> commands = new ArrayList<>();
        private int[] direct;
        Canvas(int width, int height, int background, Backend backend, PatLimits limits) {
            PatImage.checkSize(width, height);
            this.width=width; this.height=height; this.background=background;
            this.backend=Objects.requireNonNull(backend); this.limits=limits;
            limits.spend((long)width*height);
            if (backend == CPU) switchToDirect();
        }
        private void switchToDirect() {
            direct = new int[width * height]; Arrays.fill(direct, background);
            for (Rect r: commands) paint(r);
            commands.clear();
        }
        private void paint(Rect r) {
            for (int y=r.y0; y<=r.y1; y++) Arrays.fill(direct,y*width+r.x0,y*width+r.x1+1,r.argb);
        }
        void point(int x,int y) {
            if(x<0||y<0||x>=width||y>=height) throw new IllegalArgumentException("point out of bounds: "+x+","+y);
        }
        void rect(int x,int y,int u,int v,int color) {
            point(x,y); point(u,v);
            Rect r=new Rect(Math.min(x,u),Math.min(y,v),Math.max(x,u),Math.max(y,v),color);
            limits.spend((long)(r.x1-r.x0+1)*(r.y1-r.y0+1));
            if(direct==null && commands.size()>=MAX_RECTS) switchToDirect();
            if(direct==null) commands.add(r); else paint(r);
        }
        void pixel(int x,int y,int c) {rect(x,y,x,y,c);}
        void line(int x,int y,int u,int v,int c) {
            point(x,y); point(u,v);
            if(x==u||y==v){rect(x,y,u,v,c);return;}
            int dx=Math.abs(u-x),dy=-Math.abs(v-y),sx=x<u?1:-1,sy=y<v?1:-1,err=dx+dy;
            while(true){pixel(x,y,c);if(x==u&&y==v)break;int e=2*err;if(e>=dy){err+=dy;x+=sx;}if(e<=dx){err+=dx;y+=sy;}}
        }
        /** Straight-alpha source-over. Transparent source pixels leave the destination unchanged. */
        void over(PatImage source) {
            if(source.width()!=width||source.height()!=height)throw new IllegalArgumentException("layer size mismatch");
            limits.spend((long)width*height);
            if(direct==null) {
                direct=finish().copyPixels();
                commands.clear();
            }
            for(int y=0;y<height;y++)for(int x=0;x<width;x++) {
                int i=y*width+x;
                direct[i]=sourceOver(source.argb(x,y),direct[i]);
            }
        }
        PatImage finish() {
            if(direct!=null)return new PatImage(width,height,direct);
            PatImage result=backend.render(width,height,background,List.copyOf(commands));
            if(result.width()!=width||result.height()!=height)throw new IllegalStateException("backend returned wrong dimensions");
            return result;
        }
    }
}
