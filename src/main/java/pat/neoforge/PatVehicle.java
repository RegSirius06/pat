package pat.neoforge;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import java.util.*;
import java.util.function.Function;

/** Resolve each frame from the current mount. No cached passenger, camera or world. */
public final class PatVehicle {
    public record Camera(float forward,float up,float right,float pullback){
        public Camera {
            if(!Float.isFinite(forward+up+right+pullback)||pullback<0||pullback>32)
                throw new IllegalArgumentException("Invalid camera");
        }
    }
    public enum Part { HEAD, BODY, ARMS, LEGS }
    /** Visual offsets relative to the authoritative seat, in blocks. Angles in degrees. */
    public record Pose(double x,double y,double z,float pitch,float roll,float arms,float legs,Set<Part> hidden){
        public Pose{
            if(!Double.isFinite(x+y+z+pitch+roll+arms+legs))throw new IllegalArgumentException("Invalid seat");
            hidden=Set.copyOf(hidden);
        }
    }
    private static final Map<ResourceLocation,Function<Entity,Pose>> poses=new LinkedHashMap<>();
    public static void registerPose(ResourceLocation id,Function<Entity,Pose> provider){
        if(poses.putIfAbsent(id,provider)!=null)throw new IllegalArgumentException("Duplicate pose "+id);
    }
    public static Pose pose(Entity rider){
        for(var provider:poses.values()){
            var result=provider.apply(rider);
            if(result!=null)return result;
        }
        return null;
    }
    public record Mount(Camera cabin,Camera exterior){}
    private static final Map<ResourceLocation,Function<Entity,Mount>> bindings=new LinkedHashMap<>();
    public static void register(ResourceLocation name,Function<Entity,Mount> provider){
        if(bindings.putIfAbsent(name,provider)!=null)throw new IllegalArgumentException("Duplicate mount "+name);
    }
    public static Camera resolve(Entity passenger,boolean external){
        var vehicle=passenger.getVehicle();
        if(vehicle==null||vehicle.isRemoved()||vehicle.level()!=passenger.level())return null;
        for(var provider:bindings.values()){
            var mount=provider.apply(vehicle);
            if(mount!=null)return external?mount.exterior:mount.cabin;
        }
        return null;
    }
    private PatVehicle(){}
}
