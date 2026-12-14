package pat;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import pat.PatTransform.Mount;
import pat.PatTransform.Vec3;

/** Static, opt-in collision geometry in model units. Only the exported PATM model contributes. */
public record PatCollision(List<Box> boxes) {
    public PatCollision { boxes = List.copyOf(boxes); }

    public record Box(Vec3 from, Vec3 to) {
        public Box {
            if (from.x()<0 || from.y()<0 || from.z()<0 || to.x()>16 || to.y()>16 || to.z()>16
                    || from.x()>=to.x() || from.y()>=to.y() || from.z()>=to.z())
                throw new IllegalArgumentException("Collision needs positive volume within 0..16 on all three axes");
        }
        Box mounted(Mount mount) {
            // A cardinal mount is a signed permutation, so two opposite corners suffice.
            var transform = mount.modelTransform();
            Vec3 a = transform.point(from), b = transform.point(to);
            return new Box(new Vec3(Math.min(a.x(),b.x()),Math.min(a.y(),b.y()),Math.min(a.z(),b.z())),
                    new Vec3(Math.max(a.x(),b.x()),Math.max(a.y(),b.y()),Math.max(a.z(),b.z())));
        }
    }

    static Box parse(PatModel.Line line) {
        var a = line.a();
        try {
            return new Box(new Vec3(Double.parseDouble(a[1]),Double.parseDouble(a[2]),Double.parseDouble(a[3])),
                    new Vec3(Double.parseDouble(a[4]),Double.parseDouble(a[5]),Double.parseDouble(a[6])));
        } catch (IllegalArgumentException ex) { throw line.error(ex.getMessage()); }
    }

    public PatCollision mounted(Mount mount) {
        return new PatCollision(boxes.stream().map(box -> box.mounted(mount)).toList());
    }

    public static PatCollision compile(String program) {
        var boxes = new ArrayList<Box>();
        PatModel.compile(program,false,boxes);
        return new PatCollision(boxes);
    }

    public static PatCollision load(Path file) throws IOException {
        var source = PatSource.readMapped(file,PatSource.defaultRoot(file));
        try { return compile(source.text()); }
        catch (IllegalArgumentException ex) { throw new IllegalArgumentException(source.diagnostic(file,ex.getMessage()),ex); }
    }
}
