package pat;

import java.io.IOException;
import java.nio.file.*;
import java.util.List;

/** Command-line front end; Minecraft is not required. */
public final class PatCli {
    private PatCli() {}
    public static void main(String[] args) {
        try {
            if(args.length==7 && args[0].equals("family")){
                var family=new PatFamily(Integer.decode(args[1]),Integer.decode(args[2]),Integer.decode(args[3]),Long.parseLong(args[4]),java.util.Map.of());
                var root=Files.createDirectories(Path.of(args[6]));
                for(var shape:PatFamily.Shape.values()){
                    Path out=root.resolve(shape.name().toLowerCase(java.util.Locale.ROOT)+".pat");
                    Files.writeString(out,PatOptimizer.encode(family.generate(shape,Integer.parseInt(args[5]))),StandardOpenOption.CREATE_NEW);
                }
                return;
            }
            if(args.length==2 && args[0].equals("inspect")){
                String src=Files.readString(Path.of(args[1]));
                if(args[1].endsWith(".patscene"))System.out.println(PatTimeline.parse(src).length());
                else if(args[1].endsWith(".patplan"))System.out.println(PatBlueprint.parse(src).cells().size());
                else throw new IllegalArgumentException("Expected .patscene or .patplan");
                return;
            }
            if(args.length==4 && args[0].equals("font")) { PatGlyphs.generate(Path.of(args[3]),args[1],Path.of(args[2]));return; }
            if(args.length==6 && args[0].equals("uniform")) {
                PatUniform.write(Path.of(args[2]),args[1],args[3],args[4],args[5]);
                return;
            }
            if(args.length==2 && args[0].equals("layout")) {
                var layout=PatLayout.parse(Files.readString(Path.of(args[1])));
                System.out.println(layout.width()+"x"+layout.height());
                for(var c:layout.cells()) System.out.printf("%s %s %d %d %d %d slot=%d%n",c.kind(),c.key(),c.x(),c.y(),c.w(),c.h(),c.slot());
                return;
            }
            if(args.length>=3 && args[0].equals("preview") && !args[2].startsWith("--")) {
                Path file=Path.of(args[1]).toAbsolutePath().normalize(), output=Path.of(args[2]).toAbsolutePath().normalize();
                if (!output.toString().endsWith(".html") || Files.exists(output)) throw new IllegalArgumentException("Choose a new .html file");
                var page=PatHtml.render(file,java.util.Arrays.copyOfRange(args,3,args.length));
                Files.createDirectories(output.getParent());
                Files.writeString(output,page,StandardOpenOption.CREATE_NEW);
                return;
            }
            if(args.length>0 && java.util.Set.of("preview","render","export").contains(args[0])) { PatPreview.run(args);return; }
            if(args.length>=1 && args[0].equals("validate")) {
                var roots=java.util.Arrays.stream(args).skip(1).map(Path::of).toList();
                var result=PatValidator.validate(roots);
                result.errors().forEach(System.err::println);
                System.out.println(result.summary());
                if(!result.ok())System.exit(2);
                return;
            }
            if(args.length!=3)throw new IllegalArgumentException("Usage: pat <compile|model|optimize|import|batch> INPUT OUTPUT; pat validate RESOURCE_ROOT [ROOT ...]; pat <preview|render|export> INPUT [--output FILE] [--format glb|gltf] [--duration TICKS] [--set NAME=VALUE]");
            Path in=Path.of(args[1]).toAbsolutePath().normalize(),out=Path.of(args[2]).toAbsolutePath().normalize();
            if(in.equals(out))throw new IllegalArgumentException("input and output must differ");
            switch(args[0]){
                case "compile" -> {
                    PatTexture texture=PatCompiler.compileTexture(in);PatPng.write(texture.sheet(),out);
                    Path meta=out.resolveSibling(out.getFileName()+".mcmeta");
                    if(texture.metadata()!=null)Files.write(meta,texture.metadata());
                    else if(Files.exists(meta))System.err.println("Note: existing metadata left untouched: "+meta);
                }
                case "model" -> write(out,sourceOperation(in, PatModel::compile));
                case "optimize" -> write(out,sourceOperation(in, PatOptimizer::optimize));
                case "import" -> write(out,PatOptimizer.encode(PatPng.read(in)));
                case "batch" -> batch(in,out);
                default -> throw new IllegalArgumentException("unknown command "+args[0]);
            }
        }catch(IOException|IllegalArgumentException e){System.err.println(e.getMessage());System.exit(2);}
    }
    private static String sourceOperation(Path in, java.util.function.Function<String,String> operation) throws IOException {
        var expanded = PatSource.readMapped(in, PatSource.defaultRoot(in));
        try { return operation.apply(expanded.text()); }
        catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(expanded.diagnostic(in, String.valueOf(ex.getMessage())), ex);
        }
    }
    private static void write(Path path,String text)throws IOException{Files.createDirectories(path.getParent());Files.writeString(path,text);}
    private static void batch(Path input,Path output)throws IOException{
        Path assets=input.resolve("assets");if(!Files.isDirectory(assets))throw new IOException("missing assets directory: "+assets);
        if(output.startsWith(assets))throw new IOException("output must not be inside input assets");
        var snapshot=PatAssets.compile(List.of(new PatAssets.AssetRoot("CLI",assets)),new PatAssets.Cache(32L*1024*1024),System.err::println);
        if(snapshot.failures()>0)throw new IOException("batch aborted: "+snapshot.failures()+" errors");
        if(snapshot.keys().isEmpty())throw new IOException("no PAT sources");
        int textures=0;
        for(var key:snapshot.keys()){
            Path path=output.resolve("assets").resolve(key.namespace()).resolve(key.path());
            Files.createDirectories(path.getParent());try(var stream=snapshot.open(key)){Files.copy(stream,path,StandardCopyOption.REPLACE_EXISTING);}
            if(key.path().endsWith(".png"))textures++;
        }
        System.out.println("Compiled "+textures+" texture(s), "+snapshot.keys().size()+" resources");
    }
}
