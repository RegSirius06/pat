package pat;

import java.nio.file.*;
import java.util.*;
import pat.PatAssets.*;
import pat.PatTransform.*;

public final class PatReleaseTests {
    private static int checks;
    private static void check(boolean ok,String message) {
        checks++;
        if(!ok) throw new AssertionError(message);
    }

    private static final String GEOMETRY = """
            patm 2
            model Parent
                texture shell sample:block/@material@
                element solid 1 0 2 15 3 14
                    collision true
                    faces #shell
                end
                element cap 3 3 3 12 4 12
                    collision false
                    faces #shell
                end
            end
            model Child extends Parent
                remove element cap
            end
            export Child
            """;

    private static void collision() {
        String model = GEOMETRY.replace("@material@","steel");
        var shape = PatCollision.compile(model);
        check(shape.boxes().size()==1,"only the exported solid is collidable");
        check(PatCollision.compile(model.replace("remove element cap","remove element solid")).boxes().isEmpty(),"removed solid");
        check(PatModel.compile(model).equals(PatModel.compile(model.replace("collision true",""))),"JSON unchanged");
        for(var d:Direction.values()) for(int r=0;r<4;r++) {
            var b=shape.mounted(new Mount(d,r)).boxes().getFirst();
            var size=b.to().subtract(b.from());
            check(size.x()*size.y()*size.z()==504,"mounted volume");
            check(switch(d) {
                case UP -> b.to().y()==16;
                case DOWN -> b.from().y()==0;
                case WEST -> b.from().x()==0;
                case EAST -> b.to().x()==16;
                case NORTH -> b.from().z()==0;
                case SOUTH -> b.to().z()==16;
            },"base touches support");
        }
        for(var invalid:List.of(model.replace("true","yes"),model.replace("true","true\ncollision false"),
                model.replace("true","true\nrotation 8 8 8 y 22.5 false"),
                model.replace("15 3 14","17 3 14"),model.replace("15 3 14","1 3 14"))) {
            try { PatModel.compile(invalid); throw new AssertionError("Invalid collision accepted"); }
            catch(IllegalArgumentException ex) { check(ex.getMessage().contains("line"),"source location"); }
        }
    }

    private static void families(Path root) throws Exception {
        Path assets=root.resolve("assets");
        var model=Files.createDirectories(assets.resolve("sample/models/block")).resolve("shells.patv");
        var texture=Files.createDirectories(assets.resolve("sample/textures/block")).resolve("skins.patv");
        String header="variants 1\nvariant steel steel\nvariant copper copper\nsource\n";
        Files.writeString(model,header+GEOMETRY);
        String skins="variants 1\nvariant steel AABBCC\nvariant copper BC8042\nsource\npat 1\nsize 8 8\nbackground #@material@\n";
        Files.writeString(texture,skins);
        var valid=PatValidator.validate(List.of(root));
        check(valid.ok() && valid.textures()==2 && valid.models()==2,valid.toString());
        var cache=new Cache(1<<20);
        var roots=List.of(new AssetRoot("sample",assets));
        var pack=PatAssets.compile(roots,cache,s->{throw new AssertionError(s);});
        check(pack.keys().size()==4 && pack.compiled()==4,"four generated siblings");
        for(String id:List.of("steel","copper")) {
            try(var in=pack.open(new Key("sample","models/block/"+id+".json"))) {
                check(new String(in.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8).contains("sample:block/"+id),"per-model skin");
            }
        }
        Files.writeString(texture,skins.replace("BC8042","112233"));
        check(PatAssets.compile(roots,cache,s->{throw new AssertionError(s);}).cacheHits()==3,"selective invalidation");
        Files.writeString(texture,skins.replace("BC8042","broken"));
        var result=PatValidator.validate(List.of(root));
        check(!result.ok() && result.errors().getFirst().contains("skins.patv:7:") &&
                result.errors().getFirst().contains("variant copper"),result.toString());
        for(String bad:List.of(skins.replace("copper","steel"),skins.replace("copper","../x"),
                skins.replace("source",""),skins.replace("BC8042","bad@value"),
                skins.replace("source",java.util.stream.IntStream.range(0,63).mapToObj(i->"variant v"+i+" C\n").collect(java.util.stream.Collectors.joining())+"source"))) {
            Files.writeString(texture,bad);
            check(!PatValidator.validate(List.of(root)).ok(),"invalid variant");
        }
        Files.writeString(texture,skins);
        Files.writeString(texture.resolveSibling("steel.pat"),"pat 1\nsize 1 1\nbackground none\n");
        check(!PatValidator.validate(List.of(root)).ok(),"explicit output conflict");
        var conflict=PatAssets.compile(roots,cache,s->{});
        check(conflict.failures()==1 && !conflict.keys().contains(new Key("sample","textures/block/steel.png")),"conflicting output omitted");
    }

    public static void main(String[] args) throws Exception {
        collision();
        var dir=Files.createTempDirectory("pat-test-");
        try { families(dir); }
        finally { try(var paths=Files.walk(dir)) { for(var p:paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p); } }
        System.out.println("PASS: "+checks+" release assertions (variants, diagnostics, collisions, mounts, cache)");
    }
}
