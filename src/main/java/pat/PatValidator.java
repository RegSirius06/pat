package pat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** Build-time validation. Uses the real CPU compiler, never a cache or a graphics context. */
public final class PatValidator {
    private static final int MAX_FILES = 16_384;
    private PatValidator() {}

    public record Result(int textures, int models, int libraries, int rigs, int connected, List<String> errors) {
        public Result { errors = List.copyOf(errors); }
        public Result(int textures, int models, int libraries, List<String> errors) {
            this(textures, models, libraries, 0, 0, errors);
        }
        public Result(int textures, int models, int libraries, int rigs, List<String> errors) {
            this(textures, models, libraries, rigs, 0, errors);
        }
        public boolean ok() { return errors.isEmpty(); }
        public String summary() {
            return "PAT validation: " + textures + " texture(s), " + models + " model(s), "
                + libraries + " library file(s), " + rigs + " rig(s), " + connected + " connected surface(s), "
                + errors.size() + " error(s)";
        }
    }

    public static Result validate(Collection<Path> resourceRoots) {
        List<String> errors = new ArrayList<>();
        Map<PatAssets.Key, Path> outputs = new TreeMap<>();
        Set<Path> libraries = new TreeSet<>(), included = new HashSet<>(), seen = new HashSet<>();
        Set<Path> roots = new TreeSet<>();
        for (Path root : resourceRoots) roots.add(root.toAbsolutePath().normalize());
        long familyBytes = 0;
        int additional = 0, textures = 0, models = 0, rigs = 0, connected = 0;
        for (Path root : roots) {
            if (Files.notExists(root)) continue; // Conventional empty source sets are fine.
            if (!Files.isDirectory(root) || Files.isSymbolicLink(root)) {
                errors.add(root + ": expected a real resource directory");
                continue;
            }
            try (var paths = Files.walk(root)) {
                var iterator = paths.filter(p -> !Files.isDirectory(p) || Files.isSymbolicLink(p))
                    .filter(PatValidator::isPat).sorted().iterator();
                while (iterator.hasNext()) {
                    Path file = iterator.next();
                    if (!seen.add(file)) continue;
                    if (seen.size() + additional > MAX_FILES) {
                        errors.add("PAT validation: source-count limit exceeded");
                        return new Result(textures, models, libraries.size(), rigs, connected, errors);
                    }
                    if (!Files.isRegularFile(file) || Files.isSymbolicLink(file)) {
                        errors.add(file + ": expected a regular PAT source, not a link");
                        continue;
                    }
                    Path relative = root.relativize(file);
                    String name = file.getFileName().toString();
                    boolean library = name.endsWith(".patlib"), model = name.endsWith(".patm"), rig = name.endsWith(".patrig"), surface = name.endsWith(".patc");
                    if (relative.getNameCount() < (library ? 3 : 4)
                            || !relative.getName(0).toString().equals("assets")) {
                        errors.add(file + ": expected assets/<namespace>/... resource path");
                        continue;
                    }
                    String namespace = relative.getName(1).toString();
                    Path nsRoot = root.resolve(relative.subpath(0, 2));
                    PatSource.Expanded source = null;
                    try {
                        new PatAssets.Key(namespace, "validation");
                        if (library) { libraries.add(file); continue; }
                        String folder = relative.getName(2).toString();
                        if (name.endsWith(".patplan")) {
                            if(!folder.equals("plans")||Files.size(file)>8388608)throw new IllegalArgumentException("Expected plans/*.patplan up to 8 MiB");
                            PatBlueprint.parse(Files.readString(file));
                            continue;
                        }
                        if (name.endsWith(".patscene")) {
                            if (!folder.equals("scenes") || Files.size(file)>262144) throw new IllegalArgumentException("Expected scenes/*.patscene up to 256 KiB");
                            PatTimeline.parse(Files.readString(file));
                            continue;
                        }
                        if (name.endsWith(".patgui")) {
                            if (!folder.equals("gui") || Files.size(file)>8192)
                                throw new IllegalArgumentException("Expected gui/*.patgui up to 8192 bytes");
                            PatLayout.parse(Files.readString(file));
                            continue;
                        }
                        if (name.endsWith(".pate") || name.endsWith(".patfx")) {
                            if (!folder.equals("visuals")) throw new IllegalArgumentException("PATE and PATFX belong in visuals/");
                            var key=new PatAssets.Key(namespace,relative.subpath(2,relative.getNameCount()).toString().replace(file.getFileSystem().getSeparator(),"/"));
                            if(outputs.putIfAbsent(key,file)!=null) throw new IllegalArgumentException("duplicate visual "+key);
                            try(var stream=Files.newInputStream(file)) { PatScene.read(stream); }
                            rigs++;
                            continue;
                        }
                        if (name.endsWith(".patv")) {
                            source=PatSource.readMapped(file,nsRoot);
                            included.addAll(source.dependencies());
                            String rel=nsRoot.resolve(folder).relativize(file).toString().replace(file.getFileSystem().getSeparator(),"/");
                            var family=PatVariants.parse(namespace,folder,rel,source.text());
                            familyBytes+=PatVariants.estimatedBytes(source);
                            if(familyBytes>PatAssets.MAX_PACK_BYTES) throw new IllegalArgumentException("PAT family source budget exceeded");
                            additional+=family.size()-1;
                            if(seen.size()+additional>MAX_FILES) throw new IllegalArgumentException("PAT source-count limit exceeded");
                            for(var variant:family) {
                                var key=variant.key();
                                var keys=folder.equals("blockstates") ? PatConnected.outputKeys(key) : Set.of(key);
                                for(var out:keys) {
                                    Path previous=outputs.putIfAbsent(out,file);
                                    if(previous!=null) errors.add(file+": duplicate generated resource "+out+" (also "+previous+")");
                                }
                                try {
                                    String program=variant.render(source.text());
                                    switch(folder) {
                                        case "models" -> { PatModel.compile(program); models++; }
                                        case "blockstates" -> { PatConnected.compile(key,program,PatRaster.CPU); connected++; }
                                        default -> { PatCompiler.compileTexture(program); textures++; }
                                    }
                                } catch(IllegalArgumentException|ArithmeticException ex) {
                                    errors.add("[variant "+variant.id()+"] "+source.diagnostic(file,String.valueOf(ex.getMessage())));
                                }
                            }
                            continue;
                        }
                        if (surface) {
                            if (!folder.equals("blockstates")) throw new IllegalArgumentException("PATC belongs in blockstates/");
                            String path=relative.subpath(3, relative.getNameCount()).toString().replace(file.getFileSystem().getSeparator(), "/");
                            var key=new PatAssets.Key(namespace,"blockstates/"+path.substring(0,path.length()-5)+".json");
                            Set<PatAssets.Key> generated=PatConnected.outputKeys(key);
                            for(var out:generated) {
                                Path previous=outputs.putIfAbsent(out,file);
                                if(previous!=null) errors.add(file+": duplicate generated resource "+out+" (also "+previous+")");
                            }
                            source=PatSource.readMapped(file,nsRoot);
                            included.addAll(source.dependencies());
                            PatConnected.compile(key,source.text(),PatRaster.CPU);connected++;
                            continue;
                        }
                        if (rig) {
                            if (!folder.equals("rigs")) throw new IllegalArgumentException("PATRIG belongs in rigs/");
                            String relativeRig = relative.subpath(2, relative.getNameCount()).toString()
                                .replace(file.getFileSystem().getSeparator(), "/");
                            var key = new PatAssets.Key(namespace, relativeRig);
                            Path previous = outputs.putIfAbsent(key, file);
                            if (previous != null) errors.add(file + ": duplicate rig resource " + key + " (also " + previous + ")");
                            try (var stream = Files.newInputStream(file)) { PatRig.read(stream); }
                            rigs++;
                            continue;
                        }
                        if (model ? !folder.equals("models") : !Set.of("textures", "pat").contains(folder)) {
                            throw new IllegalArgumentException(model ? "PATM belongs in models/" : "PAT belongs in textures/ or pat/");
                        }
                        String path = relative.subpath(3, relative.getNameCount()).toString()
                            .replace(file.getFileSystem().getSeparator(), "/");
                        int suffixLength = model ? 5 : 4;
                        var key = new PatAssets.Key(namespace, (model ? "models/" : "textures/")
                            + path.substring(0, path.length() - suffixLength) + (model ? ".json" : ".png"));
                        Path previous = outputs.putIfAbsent(key, file);
                        if (previous != null) errors.add(file + ": duplicate generated resource " + key + " (also " + previous + ")");
                        source = PatSource.readMapped(file, nsRoot);
                        included.addAll(source.dependencies());
                        if (model) { PatModel.compile(source.text()); models++; }
                        else { PatCompiler.compileTexture(source.text()); textures++; }
                    } catch (IOException | IllegalArgumentException | ArithmeticException ex) {
                        String message = String.valueOf(ex.getMessage());
                        errors.add(source == null ? (ex instanceof PatDiagnostic d ? d.at(file.toString(), d.line()) : file + ": " + message)
                            : source.diagnostic(file, message));
                    }
                }
            } catch (IOException | UncheckedIOException ex) {
                errors.add(root + ": cannot scan resources: " + ex.getMessage());
            }
        }
        if (outputs.size()>PatAssets.MAX_RESOURCES) errors.add("Too many generated PAT resources");
        for (Path library : libraries) {
            if (included.contains(library)) continue;
            PatSource.Expanded source=null;
            try {
                source=PatSource.readMapped(library,PatSource.defaultRoot(library));
                String first = source.text().lines().map(l -> l.split("//",2)[0].strip())
                    .filter(l -> !l.isEmpty()).findFirst().orElse("");
                if (first.matches("patlib\\s+geometry")) {
                    PatModel.compile(source.text(),true);
                    continue;
                }
                if(!PatObjects.libraryHeader(source.text())) {
                    errors.add(library + ": library is not included by any PAT/PATM source; add a consuming source or use a standalone patlib 3 or patlib geometry library");
                    continue;
                }
                PatObjects.validateLibrary(source.text());
            } catch(IOException|IllegalArgumentException|ArithmeticException ex) {
                String message=String.valueOf(ex.getMessage());
                errors.add(source==null?library+": "+message:source.diagnostic(library,message));
            }
        }
        return new Result(textures, models, libraries.size(), rigs, connected, errors);
    }

    private static boolean isPat(Path file) {
        String name = file.getFileName().toString();
        return name.endsWith(".patplan") || name.endsWith(".patscene") || name.endsWith(".patgui") || name.endsWith(".pate") || name.endsWith(".patfx") || name.endsWith(".pat") || name.endsWith(".patm") || name.endsWith(".patlib") || name.endsWith(".patrig") || name.endsWith(".patc") || name.endsWith(".patv");
    }
}
