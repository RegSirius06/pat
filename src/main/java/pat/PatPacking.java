package pat;

import java.util.*;

/** Per-frame HUD placement. Occupied rectangles include client supplied exclusion zones. */
public final class PatPacking {
    public record Rect(int x,int y,int width,int height){
        public Rect{if(width<1||height<1)throw new IllegalArgumentException("Empty rectangle");}
        public boolean overlaps(Rect b){
            return (long)x+width>b.x&&(long)b.x+b.width>x&&(long)y+height>b.y&&(long)b.y+b.height>y;
        }
    }
    private final List<Rect> used=new ArrayList<>();
    private final int width,height;
    public PatPacking(int width,int height){this.width=width;this.height=height;}
    public void reserve(Rect area){used.add(Objects.requireNonNull(area));}
    public Optional<Rect> place(int left,int top,int w,int h){
        if(w>width||h>height||used.size()>256)return Optional.empty();
        int x=Math.clamp(left,0,width-w),y=Math.clamp(top,0,height-h);
        var desired=new Rect(x,y,w,h);
        if(used.stream().noneMatch(desired::overlaps)){reserve(desired);return Optional.of(desired);}
        var xs=new TreeSet<Integer>();var ys=new TreeSet<Integer>();
        xs.add(x);ys.add(y);
        for(var r:used){
            xs.add(r.x-w-3);xs.add(r.x+r.width+3);
            ys.add(r.y-h-3);ys.add(r.y+r.height+3);
        }
        Rect best=null;long score=Long.MAX_VALUE;
        for(int a:xs)if(a>=0&&a<=width-w)for(int b:ys)if(b>=0&&b<=height-h){
            long cost=2L*Math.abs(a-x)+Math.abs(b-y);
            if(cost>=score)continue;
            var test=new Rect(a,b,w,h);
            boolean fits=true;
            for(var prior:used)if(test.overlaps(prior)){fits=false;break;}
            if(fits){score=cost;best=test;}
        }
        if(best!=null)reserve(best);
        return Optional.ofNullable(best);
    }
}
