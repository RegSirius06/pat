package pat;

import pat.PatTransform.*;
import java.util.*;

/** One pixel space for drawing and picking. Coordinates are in blocks relative to an anchor. */
public record PatSurface(Affine transform,List<Control> controls) {
    public record Control(String action,int x,int y,int width,int height,boolean enabled) {
        public Control {
            if(width<=0||height<=0||action.isBlank())throw new IllegalArgumentException("Invalid control");
        }
        boolean contains(Vec3 p){return p.x()>=x&&p.x()<x+width&&p.y()>=y&&p.y()<y+height;}
    }
    public PatSurface {controls=List.copyOf(controls);transform.inverse();}
    public static PatSurface face(Direction normal,int resolution,List<Control> buttons){
        if(resolution<1||resolution>4096)throw new IllegalArgumentException("Invalid resolution");
        Vec3 n=normal.vector(),down=n.y()==0?Direction.DOWN.vector():Direction.SOUTH.vector().times(n.y());
        Vec3 right=n.cross(down);
        var origin=new Vec3(.5,.5,.5).add(n.times(.5)).subtract(right.add(down).times(.5));
        return new PatSurface(Affine.translation(origin).multiply(Affine.basis(
                right.times(1d/resolution),down.times(1d/resolution),n.times(-1d/resolution))),buttons);
    }
    public Optional<Control> hit(Vec3 position,double tolerance){
        Vec3 p=transform.inverse().point(position);
        if(Math.abs(p.z())>tolerance)return Optional.empty();
        return controls.reversed().stream().filter(c->c.contains(p)).findFirst();
    }
    public Optional<Control> ray(Vec3 eye,Vec3 direction,double reach){
        var inverse=transform.inverse();
        var o=inverse.point(eye);var d=inverse.vector(direction.normalized());
        if(Math.abs(d.z())<1e-10)return Optional.empty();
        double t=-o.z()/d.z();
        if(!(t>=0&&t<=reach))return Optional.empty();
        var p=o.add(d.times(t));
        return controls.reversed().stream().filter(c->c.contains(p)).findFirst();
    }
}
