package pat;

import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;

/** Verify the actual Markdown the reader copies. All example resources stay in temporary storage. */
public final class PatDocumentationTests {
    private static final Pattern FILE = Pattern.compile(
            "(?m)^```pat (assets/[a-z0-9_./-]+)\\R([\\s\\S]*?)^```\\s*$");

    public static void main(String[] args) throws Exception {
        Path root=Files.createTempDirectory("pat-docs-");
        try {
            var matches=FILE.matcher(Files.readString(Path.of("docs/RECIPES.md")));
            int n=0;
            while(matches.find()) {
                Path file=root.resolve(matches.group(1)).normalize();
                if(!file.startsWith(root) || Files.exists(file)) throw new AssertionError(matches.group(1));
                Files.createDirectories(file.getParent());
                Files.writeString(file,matches.group(2));
                n++;
            }
            if(n!=7) throw new AssertionError("Expected 7 documented sources, found "+n);
            var result=PatValidator.validate(List.of(root));
            if(!result.ok()) throw new AssertionError(result.errors());
            var pack=PatAssets.compile(List.of(new PatAssets.AssetRoot("factory",root.resolve("assets"))),
                    new PatAssets.Cache(1<<20),s->{throw new AssertionError(s);});
            for(String path : List.of("textures/item/meter.png","textures/item/meter.png.mcmeta",
                    "models/block/motor.json","textures/block/steel.png","textures/block/copper.png",
                    "textures/block/iron.png","blockstates/steel_casing.json","blockstates/copper_casing.json",
                    "textures/item/status.png")) {
                if(!pack.keys().contains(new PatAssets.Key("factory",path))) throw new AssertionError(path);
            }
            if(PatCollision.load(root.resolve("assets/factory/models/block/motor.patm")).boxes().size()!=1)
                throw new AssertionError("Expected one solid element");
            System.out.println("PASS: "+n+" documented sources, "+pack.keys().size()+" generated resources");
        } finally {
            try(var paths=Files.walk(root)) {
                for(var path:paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }
}
