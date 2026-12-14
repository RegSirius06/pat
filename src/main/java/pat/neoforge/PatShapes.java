package pat.neoforge;

import java.io.IOException;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.fml.ModList;
import pat.PatAssets;
import pat.PatCollision;

/** Both physical sides read identical bundled geometry. Cache the result at block registration. */
public final class PatShapes {
    private PatShapes() {}

    public static VoxelShape load(String modId, String model) {
        var key = new PatAssets.Key(modId,model);
        var path = ModList.get().getModFileById(modId).getFile()
                .findResource("assets",modId,"models",model+".patm");
        try { return of(PatCollision.load(path)); }
        catch (IOException ex) { throw new IllegalStateException("Cannot load collision for "+key,ex); }
    }

    public static VoxelShape of(PatCollision collision) {
        var result = Shapes.empty();
        for (var box : collision.boxes()) {
            var a = box.from();
            var b = box.to();
            result = Shapes.or(result,Block.box(a.x(),a.y(),a.z(),b.x(),b.y(),b.z()));
        }
        return result.optimize();
    }
}
