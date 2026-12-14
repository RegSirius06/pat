package pat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import pat.PatTransform.*;

/** Syntax, hierarchy, external clocks, and build gate for declarative rigs. */
public final class PatRigTests {
    private static int checks;
    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
        checks++;
    }
    private static boolean near(Vec3 a, Vec3 b) { return a.subtract(b).dot(a.subtract(b)) < 1e-14; }
    private static void invalid(String body, String detail) {
        try { PatRig.parse("patrig 1\n" + body); throw new AssertionError("Invalid rig accepted: " + body); }
        catch (PatDiagnostic e) {
            check(e.line() > 0 && e.code().startsWith("PATRIG-") && !e.help().isBlank(), "structured diagnostic");
            check(e.detail().contains(detail), e.getMessage());
        }
    }
    private static String part(String name, String parent, String body) {
        return "part " + name + " " + parent + " fixture:block/shape\n" + body + "end\n";
    }
    private static final String SCENE = """
        patrig 1
        input progress 0.25
        part child base fixture:block/child
            offset 0 10 0
            pivot 0 0 0
            translate 0 1 0 clamp progress
                key 0 0 linear
                key 1 8 linear
            end
            scale x clamp progress
                key 0 1 linear
                key 1 2 linear
            end
        end
        part base root fixture:block/base
            pivot 0 0 0
            rotate 0 0 5 loop time
                key 0 0 linear
                key 40 360 linear
            end
        end
        """;
    public static void main(String[] args) throws IOException {
        var rig = PatRig.parse(SCENE);
        check(rig.rig().parts().getFirst().name().equals("base"), "forward parent resolved");
        check(rig.models().get("child").toString().equals("fixture:block/child"), "explicit model reference");
        check(rig.inputs().equals(Map.of("progress", .25)), "input defaults");
        var pose = rig.evaluate(Affine.IDENTITY, 10, Map.of("progress", .5));
        check(near(pose.get("child").point(Vec3.ZERO), new Vec3(-14,0,0)), "parent rotation and child translation");
        check(near(pose.get("child").point(new Vec3(1,0,0)), new Vec3(-14,1.5,0)), "local scale");
        check(near(rig.evaluate(Affine.IDENTITY, 0, Map.of()).get("child").point(Vec3.ZERO), new Vec3(0,12,0)), "default clock");
        check(near(rig.evaluate(Affine.IDENTITY, 0, Map.of("progress", 3.0)).get("child").point(Vec3.ZERO), new Vec3(0,18,0)), "clamp progress");
        check(rig.evaluate(Affine.IDENTITY, 0, Map.of()).equals(rig.evaluate(Affine.IDENTITY, 40, Map.of())), "loop");
        for (Direction d : Direction.values()) for (int turn=0; turn<4; turn++) {
            var root = new Mount(d, turn).modelTransform();
            var oriented = rig.evaluate(root, 10, Map.of("progress", .5));
            check(near(oriented.get("child").point(Vec3.ZERO), root.point(pose.get("child").point(Vec3.ZERO))), "mount propagates");
        }
        try { rig.evaluate(Affine.IDENTITY, 0, Map.of("typo", 1.0)); throw new AssertionError("unknown input"); }
        catch (IllegalArgumentException e) { check(e.getMessage().contains("Unknown rig input"), "unknown input diagnosed"); }
        try { rig.evaluate(Affine.IDENTITY, 0, Map.of("progress", Double.NaN)); throw new AssertionError("NaN accepted"); }
        catch (IllegalArgumentException e) { check(e.getMessage().contains("finite"), "nonfinite runtime input rejected"); }
        invalid("", "no parts");
        invalid("part x root\n", "requires 3 argument");
        invalid(part("a", "missing", ""), "Unknown parent");
        invalid(part("a", "b", "") + part("b", "a", ""), "Cyclic");
        invalid(part("a", "root", "") + part("a", "root", ""), "duplicate part");
        invalid("input time 1\n" + part("a","root",""), "Reserved");
        invalid(part("a", "root", "rotate 0 1 0 loop typo\nkey 0 0 linear\nend\n"), "Unknown animation input");
        invalid(part("a", "root", "rotate 0 0 0 loop time\nkey 0 0 linear\nend\n"), "must not be zero");
        invalid(part("a", "root", "rotate 1 0 0 nope time\nkey 0 0 linear\nend\n"), "Unknown playback");
        invalid(part("a", "root", "scale w loop time\nkey 0 0 linear\nend\n"), "Unknown scale axis");
        invalid(part("a", "root", "scale x loop time\nkey 0 0 linear\nend\n"), "Scale must be");
        invalid(part("a", "root", "scale x loop time\nkey 0 1 linear\nend\nscale all loop time\nkey 0 1 linear\nend\n"), "same axis");
        invalid(part("a", "root", "translate 0 1 0 clamp time\nkey 1 0 linear\nend\n"), "start at zero");
        invalid(part("a", "root", "translate 0 1 0 clamp time\nkey 0 0 linear\nkey 0 1 linear\nend\n"), "increase strictly");
        invalid(part("a", "root", "rotate 1 0 0 loop time\nkey 0 0 spline\nend\n"), "Unknown interpolation");
        invalid(part("a", "root", "rotate 1 0 0 loop time\nend\n"), "no keyframes");
        invalid("part a root fixture:block/shape\noffset 0 0 0\n", "missing its closing end");
        invalid(part("a", "root", "offset 0 0 0\noffset 0 0 0\n"), "Duplicate offset");
        invalid(part("a", "root", "offset NaN 0 0\n"), "Invalid number");
        invalid("part a root fixture:../escape\nend\n", "Invalid model ID");
        invalid("part a root fixture:block/shape.patm\nend\n", "Invalid model ID");
        StringBuilder deep = new StringBuilder();
        for (int i=0;i<25;i++) deep.append(part("p"+i, i==0?"root":"p"+(i-1), ""));
        invalid(deep.toString(), "hierarchy exceeds");
        try { PatRig.read(new ByteArrayInputStream(new byte[]{(byte)0xff})); throw new AssertionError("invalid UTF-8 accepted"); }
        catch (IOException e) { check(e.getMessage().contains("UTF-8"), "encoding error"); }
        Path tmp = Files.createTempDirectory("pat-rig-validation-");
        try {
            Path file = tmp.resolve("assets/fixture/rigs/test.patrig");
            Files.createDirectories(file.getParent()); Files.writeString(file, SCENE);
            var good = PatValidator.validate(List.of(tmp));
            check(good.ok() && good.rigs()==1, "valid rig in Gradle validator");
            Files.writeString(file,"patrig 1\npart a root fixture:block/shape\nrotate 1 0 0 loop time\nkey 0 0 typo\nend\nend\n");
            var bad = PatValidator.validate(List.of(tmp));
            check(!bad.ok() && bad.errors().size()==1, "invalid rig fails validation");
            check(bad.errors().getFirst().contains(file+":4: error [PATRIG-E008]") && bad.errors().getFirst().contains("Help:"), "physical source line and diagnostic");
            Files.delete(file);
            Path misplaced=tmp.resolve("assets/fixture/textures/test.patrig");
            Files.createDirectories(misplaced.getParent()); Files.writeString(misplaced,SCENE);
            check(!PatValidator.validate(List.of(tmp)).ok(),"wrong resource directory rejected");
        } finally { try(var files=Files.walk(tmp)) { for (var f: files.sorted(Comparator.reverseOrder()).toList()) Files.delete(f); } }
        System.out.println("PASS: " + checks + " declarative rig assertions (inputs, hierarchy, validation, mounts, diagnostics)");
    }
}
