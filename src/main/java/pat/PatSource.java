package pat;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.HashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.Set;

/** Expands explicitly named, confined, UTF-8 library files. No network or arbitrary filesystem access. */
final class PatSource {
    private PatSource() {}

    static Path defaultRoot(Path file) {
        Path absolute=file.toAbsolutePath().normalize();
        for(Path p=absolute.getParent();p!=null&&p.getParent()!=null;p=p.getParent()){
            Path parent=p.getParent();if(parent.getFileName()!=null&&parent.getFileName().toString().equals("assets"))return p;
        }
        return absolute.getParent();
    }

    record Origin(Path file,int line) {}
    record Expanded(String text,List<Origin> origins,Set<Path> dependencies) {
        String diagnostic(Path source, String message) {
            var match=Pattern.compile("^PAT(?:M|C)? line (\\d+): (.*)$",Pattern.DOTALL).matcher(message);
            if(match.matches()){
                int n=Integer.parseInt(match.group(1));
                if(n>0&&n<=origins.size()){
                    Origin origin=origins.get(n-1);
                    return origin.file()+":"+origin.line()+": "+match.group(2)
                        +(origin.file().equals(source)?"":" (included by "+source+")");
                }
            }
            return source+": "+message;
        }
    }
    static String read(Path file, Path root) throws IOException {
        return readMapped(file,root).text();
    }
    static Expanded readMapped(Path file,Path root)throws IOException {
        var out=new StringBuilder(); var origins=new ArrayList<Origin>();var dependencies=new HashSet<Path>();
        expand(file.toAbsolutePath().normalize(),root.toAbsolutePath().normalize(),new HashSet<>(),out,origins,dependencies,0,false);
        String result=out.toString(); PatLimits.checkSource(result);
        return new Expanded(result,List.copyOf(origins),Set.copyOf(dependencies));
    }
    private static void append(StringBuilder out,List<Origin> origins,Path file,int line,String text){
        out.append(text).append('\n');origins.add(new Origin(file,line));
        if(origins.size()>PatLimits.MAX_LINES)throw new IllegalArgumentException("PAT expanded line limit exceeded");
    }
    private static void expand(Path file, Path root, Set<Path> active, StringBuilder out,List<Origin> origins,Set<Path> dependencies,int depth,boolean once) throws IOException {
        if (depth > 16) throw new IOException("error [PAT-I001]: Include nesting exceeds 16 levels: " + file
            + "\n  Help: Shorten the chain of libraries.");
        if (!file.startsWith(root)) throw new IOException("error [PAT-I002]: Include leaves its resource namespace: " + file
            + "\n  Help: Keep .patlib files within " + root);
        if (!active.add(file)) throw new IOException("error [PAT-I003]: Cyclic PAT include: " + file
            + "\n  Help: A library cannot include itself, directly or indirectly.");
        try {
            if(once&&dependencies.contains(file))return;
            // Reject links along the path (also on exploded mod resources).
            Path part = root;
            if (Files.isSymbolicLink(part)) throw new IOException("symbolic link in PAT root: " + part);
            for (Path component : root.relativize(file)) {
                part = part.resolve(component);
                if (Files.isSymbolicLink(part)) throw new IOException("symbolic link in PAT source: " + part);
            }
            byte[] data;
            try (var stream = Files.newInputStream(file)) {
                data = stream.readNBytes(PatLimits.SOURCE_BYTES + 1);
            } catch (NoSuchFileException ex) {
                throw new IOException("error [PAT-I004]: Source file does not exist: " + file
                    + "\n  Help: Check the relative path, file name and letter case.", ex);
            }
            if (data.length > PatLimits.SOURCE_BYTES) throw new IOException("PAT source exceeds 2 MiB: " + file);
            String text;
            try { text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data)).toString(); }
            catch (java.nio.charset.CharacterCodingException ex) {
                throw new IOException("error [PAT-I005]: Invalid UTF-8 in " + file
                    + "\n  Help: Save the source file as UTF-8.", ex);
            }
            if(depth==0 || file.toString().endsWith(".pat"))once=text.lines().map(s -> s.split("//",2)[0].strip()).filter(s -> !s.isEmpty())
                .findFirst().orElse("").matches("patm\\s+2|patlib\\s+geometry|pat\\s+3|patlib\\s+3(?:\\s+connected)?|patc\\s+2|variants\\s+1");
            boolean family = depth == 0 && file.toString().endsWith(".patv");
            boolean composition = depth == 0 && (family ? text.lines().dropWhile(s -> !s.split("//",2)[0].strip().equals("source")).skip(1) : text.lines()).map(s -> s.split("//",2)[0].strip())
                .filter(s -> !s.isEmpty()).findFirst().orElse("").matches("pat\\s+4");
            dependencies.add(file);
            int lineNumber=0;
            // Normalize line endings; preserve all non-include lines and make included origins visible.
            for (String line : text.split("\\R", -1)) {
                lineNumber++;
                String clean = line.split("//", 2)[0].strip();
                if (composition && clean.matches("image\\s+\\S+\\s+\\S+")) {
                    String[] args = clean.split("\\s+");
                    if (!args[2].matches("[a-zA-Z0-9_./-]+\\.pat") || args[2].startsWith("/"))
                        throw new IOException(file+":"+lineNumber+": Expected image NAME RELATIVE_PATH.pat");
                    Path target = file.getParent().resolve(args[2]).normalize();
                    append(out,origins,file,lineNumber,"image "+args[1]);
                    // Each image has its own include-once scope (two images may share a PAT 3 library).
                    var local = new HashSet<Path>();
                    try { expand(target,root,active,out,origins,local,depth+1,false); }
                    catch(IOException ex) { throw new IOException(file+":"+lineNumber+": "+ex.getMessage(),ex); }
                    dependencies.addAll(local);
                    append(out,origins,file,lineNumber,"endimage");
                } else if (clean.equals("include") || clean.startsWith("include ") || clean.startsWith("include\t")) {
                    String[] tokens = clean.split("\\s+");
                    if (tokens.length != 2 || !tokens[1].matches("[a-zA-Z0-9_./-]+\\.patlib") || tokens[1].startsWith("/")) {
                        throw new IOException(file+":"+lineNumber+": error [PAT-I006]: invalid PAT include\n  | " + clean
                            + "\n  Help: Expected: include RELATIVE_PATH.patlib. Example: include ../../patlib/shared.patlib");
                    }
                    Path target = file.getParent().resolve(tokens[1]).normalize();
                    append(out,origins,file,lineNumber,"// begin include "+tokens[1]);
                    try{expand(target,root,active,out,origins,dependencies,depth+1,once);}
                    catch(IOException ex){throw new IOException(file+":"+lineNumber+": "+ex.getMessage(),ex);}
                    append(out,origins,file,lineNumber,"// end include "+tokens[1]);
                } else {
                    append(out,origins,file,lineNumber,line);
                }
                if (out.length() > PatLimits.SOURCE_BYTES) throw new IOException("expanded PAT exceeds 2 MiB");
            }
        } finally {
            active.remove(file);
        }
    }
}
