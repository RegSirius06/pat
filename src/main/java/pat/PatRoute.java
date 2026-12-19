package pat;

import pat.PatTransform.Vec3;
import java.util.*;

/** One directed polyline. Forks are multiple routes sharing an endpoint, with independent rates. */
public final class PatRoute {
    public enum Style { PULSE, ARC, PARTICLES, ARROW, BEAM, LIQUID, ROTOR, ITEM, RIBBON }
    public record Sample(Vec3 point,Vec3 tangent,int edge,double local){}
    private final Vec3[] points;
    private final double[] distance;
    public PatRoute(List<Vec3> path){
        if(path.size()<2||path.size()>1024)throw new IllegalArgumentException("Expected 2..1024 points");
        points=path.toArray(Vec3[]::new);
        distance=new double[points.length];
        for(int i=1;i<points.length;i++){
            var d=points[i].subtract(points[i-1]);
            double length=Math.sqrt(d.dot(d));
            if(!(length>1e-8&&length<1e6))throw new IllegalArgumentException("Invalid segment "+i);
            distance[i]=distance[i-1]+length;
        }
    }
    public double length(){return distance[distance.length-1];}
    public double atVertex(int n){return distance[n];}
    public Sample sample(double position){
        if(!Double.isFinite(position))throw new IllegalArgumentException("Non-finite distance");
        double s=Math.clamp(position,0,length());
        int hit=Arrays.binarySearch(distance,s);
        int i=hit>=0?Math.min(hit,points.length-2):-hit-2;
        var d=points[i+1].subtract(points[i]);
        double length=distance[i+1]-distance[i],f=(s-distance[i])/length;
        return new Sample(points[i].add(d.times(f)),d.times(1/length),i,f);
    }
    public static double phase(double seconds,double speed,double period){
        if(!Double.isFinite(seconds*speed)||!(period>0&&Double.isFinite(period)))throw new IllegalArgumentException("Invalid clock");
        double v=seconds*speed%period;
        return v<0?v+period:v;
    }
    public static int mix(int a,int b,double weight){
        int argb=0;
        for(int i=0;i<32;i+=8){
            int x=(a>>>i)&255,y=(b>>>i)&255;
            argb|=(int)Math.round(x+(y-x)*PatLayout.fraction(weight))<<i;
        }
        return argb;
    }
}
