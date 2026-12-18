package pat;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;

/** Discovers PAT assets in exploded or archive-backed mod resources, without game APIs. */
public final class PatAssets {
    private static final String CACHE_VERSION = "pat-1.2.0";
    private static final int MAX_FILES = 16384;
    static final int MAX_RESOURCES = 65536;
    static final long MAX_PACK_BYTES = 128L * 1024 * 1024;
    public record AssetRoot(String owner, Path assets) {}
    public record Key(String namespace, String path) implements Comparable<Key> {
        public Key {
            if (!namespace.matches("[a-z0-9_.-]+") || namespace.equals(".") || namespace.equals("..") || !path.matches("[a-z0-9_./-]+")) throw new IllegalArgumentException("invalid resource ID: " + namespace + ":" + path);
            for (String part : path.split("/",-1)) if (part.isEmpty() || part.equals(".") || part.equals("..")) throw new IllegalArgumentException("invalid path: " + path);
        }
        @Override public int compareTo(Key k) { int n=namespace.compareTo(k.namespace); return n==0?path.compareTo(k.path):n; }
        @Override public String toString() { return namespace+":"+path; }
    }
    /** Immutable resource snapshot; streams cannot modify its bytes. */
    public static final class Snapshot {
        private final NavigableMap<Key,byte[]> entries;
        private final Set<String> namespaces;
        private final int hits, compiled, failures;
        private Snapshot(NavigableMap<Key,byte[]> entries,int hits,int compiled,int failures) {
            this.entries=Collections.unmodifiableNavigableMap(new TreeMap<>(entries));
            TreeSet<String> names=new TreeSet<>(); entries.keySet().forEach(k->names.add(k.namespace()));
            this.namespaces=Collections.unmodifiableSet(names); this.hits=hits; this.compiled=compiled; this.failures=failures;
        }
        public Set<Key> keys() { return entries.navigableKeySet(); }
        public Set<String> namespaces() { return namespaces; }
        public InputStream open(Key key) { byte[] b=entries.get(key); return b==null?null:new ByteArrayInputStream(b); }
        public int cacheHits() { return hits; }
        public int compiled() { return compiled; }
        public int failures() { return failures; }
    }
    /** Bounded content-addressed resource cache, with optional persistent storage. */
    public static final class Cache {
        private final long capacity;
        private long bytes;
        private final LinkedHashMap<String,byte[]> entries=new LinkedHashMap<>(16,0.75f,true);
        private final PatCache disk;
        public Cache(long capacity) { this(capacity,null,0); }
        public Cache(long capacity, Path directory, long diskCapacity) {
            if(capacity<0||diskCapacity<0)throw new IllegalArgumentException("negative cache capacity");
            this.capacity=capacity;this.disk=directory==null?null:new PatCache(directory,diskCapacity);
        }
        private byte[] get(String hash) {
            byte[] data=entries.get(hash);
            if(data==null&&disk!=null){data=disk.get(hash);if(data!=null)remember(hash,data);}
            return data;
        }
        private void put(String hash,byte[] png){remember(hash,png);if(disk!=null)disk.put(hash,png);}
        private void prune(){if(disk!=null)disk.prune();}
        private void remember(String hash, byte[] png) {
            if(png.length>capacity) return;
            byte[] old=entries.put(hash,png); bytes+=png.length-(old==null?0:old.length);
            while(bytes>capacity || entries.size()>MAX_FILES) { var it=entries.values().iterator(); bytes-=it.next().length; it.remove(); }
        }
    }
    private record Source(String owner,Path file,Path namespaceRoot, PatVariants.Entry variant,
                          PatSource.Expanded family) {
        @Override public String toString() { return owner+": "+file; }
    }
    private record Generated(byte[] payload,byte[] metadata){
        byte[] pack() throws IOException {
            var bytes=new ByteArrayOutputStream();try(var out=new DataOutputStream(bytes)){out.writeInt(payload.length);out.write(payload);out.writeInt(metadata==null?0:metadata.length);if(metadata!=null)out.write(metadata);}return bytes.toByteArray();
        }
        static Generated unpack(byte[] encoded) throws IOException {
            try(var in=new DataInputStream(new ByteArrayInputStream(encoded))){int n=in.readInt();if(n<8||n>encoded.length-8)throw new IOException("bad cached resource length");byte[] png=in.readNBytes(n);int m=in.readInt();if(m<0||m>1024||m!=in.available())throw new IOException("bad cached metadata length");return new Generated(png,m==0?null:in.readNBytes(m));}
        }
    }
    private static byte[] packGroup(Map<Key,byte[]> group) throws IOException {
        var bytes=new ByteArrayOutputStream();
        try(var out=new DataOutputStream(bytes)) {
            for(Key key:new TreeSet<>(group.keySet())) { byte[] value=group.get(key); out.writeInt(value.length); out.write(value); }
        }
        return bytes.toByteArray();
    }
    private static Map<Key,byte[]> unpackGroup(Set<Key> keys,byte[] data) throws IOException {
        var result=new TreeMap<Key,byte[]>();
        try(var in=new DataInputStream(new ByteArrayInputStream(data))) {
            for(Key key:new TreeSet<>(keys)) {
                int n=in.readInt();
                if(n<1||n>in.available()) throw new IOException("Invalid cached connected resource length");
                result.put(key,in.readNBytes(n));
            }
            if(in.available()!=0) throw new IOException("Trailing connected cache bytes");
        }
        return result;
    }
    private PatAssets() {}
    public static Snapshot empty() { return new Snapshot(new TreeMap<>(),0,0,0); }
    public static Snapshot compile(Collection<AssetRoot> roots, Cache cache, Consumer<String> errors) {
        return compile(roots,cache,errors,PatRaster.CPU);
    }
    public static Snapshot compile(Collection<AssetRoot> roots, Cache cache, Consumer<String> errors, PatRaster.Backend backend) {
        Objects.requireNonNull(cache);Objects.requireNonNull(backend); Objects.requireNonNull(errors);
        var sources=new TreeMap<Key,List<Source>>(); int failures=0, seen=0;
        long familyBytes=0;
        for (AssetRoot root:roots) {
            if (!Files.isDirectory(root.assets())) continue;
            try (var namespaces=Files.list(root.assets())) {
                for (Path ns:namespaces.filter(Files::isDirectory).sorted().toList()) {
                    String name=ns.getFileName().toString();
                    for (String folder:List.of("textures","pat","models","blockstates")) {
                        Path dir=ns.resolve(folder); if (!Files.isDirectory(dir)) continue;
                        boolean model=folder.equals("models");
                        String extension=folder.equals("blockstates")?".patc":model?".patm":".pat";
                        try (var paths=Files.walk(dir)) {
                            var iter=paths.filter(p->Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)).filter(p->p.getFileName().toString().endsWith(extension)||p.toString().endsWith(".patv")).iterator();
                            while(iter.hasNext()) {
                                Path p=iter.next();
                                if(++seen>MAX_FILES) { errors.accept("PAT source-count limit exceeded; skipping generated pack"); return new Snapshot(new TreeMap<>(),0,0,failures+1); }
                                try {
                                    String rel=String.join("/",java.util.stream.StreamSupport.stream(dir.relativize(p).spliterator(),false).map(Path::toString).toList());
                                    if(rel.endsWith(".patv")) {
                                        var expanded=PatSource.readMapped(p,ns);
                                        var family=PatVariants.parse(name,folder,rel,expanded.text());
                                        // Keep one shared expansion per family, never a copy per sibling.
                                        familyBytes+=PatVariants.estimatedBytes(expanded);
                                        if(familyBytes>MAX_PACK_BYTES) {
                                            errors.accept("PAT family source budget exceeded; skipping generated pack");
                                            return new Snapshot(new TreeMap<>(),0,0,failures+1);
                                        }
                                        seen+=family.size()-1;
                                        if(seen>MAX_FILES) {
                                            errors.accept("PAT source-count limit exceeded; skipping generated pack");
                                            return new Snapshot(new TreeMap<>(),0,0,failures+1);
                                        }
                                        for(var v:family) sources.computeIfAbsent(v.key(),k->new ArrayList<>())
                                                .add(new Source(root.owner(),p,ns,v,expanded));
                                        continue;
                                    }
                                    boolean blockstate=folder.equals("blockstates");
                                    if(blockstate)new Key(name,rel.substring(0,rel.length()-extension.length()));
                                    Key key=new Key(name,(blockstate?"blockstates/":model?"models/":"textures/")+rel.substring(0,rel.length()-extension.length())+(model||blockstate?".json":".png"));
                                    sources.computeIfAbsent(key,k->new ArrayList<>()).add(new Source(root.owner(),p,ns,null,null));
                                } catch(IOException|IllegalArgumentException ex) { failures++; errors.accept(root.owner()+": "+p+": "+ex.getMessage()); }
                            }
                        }
                    }
                }
            } catch(IOException|UncheckedIOException ex) { failures++; errors.accept(root.owner()+": cannot scan assets: "+ex); }
        }
        // Reserve all outputs, including multi-output PATC resources, before compilation.
        var owners=new TreeMap<Key,Key>();
        var conflicts=new HashSet<Key>();
        for (Key key:sources.keySet()) {
            Set<Key> keys=key.path().startsWith("blockstates/")
                    ?PatConnected.outputKeys(key)
                    :Set.of(key);
            for (Key out:keys) {
                Key previous=owners.putIfAbsent(out,key);
                if(previous!=null&&!previous.equals(key)) {
                    conflicts.add(previous); conflicts.add(key);
                    errors.accept("duplicate PAT resource "+out+" generated by "+previous+" and "+key);
                }
            }
            if(owners.size()>MAX_RESOURCES) {
                errors.accept("PAT generated resource limit exceeded; skipping generated pack");
                return new Snapshot(new TreeMap<>(),0,0,failures+1);
            }
        }
        var entries=new TreeMap<Key,byte[]>(); int hits=0, compiled=0; long bytes=0;
        synchronized(cache) {
            for(var entry:sources.entrySet()) {
                Key key=entry.getKey(); List<Source> candidates=entry.getValue();
                if(conflicts.contains(key)) { failures++; continue; }
                if(candidates.size()!=1) { failures++; errors.accept("duplicate PAT resource "+key+" in "+candidates+"; omitted"); continue; }
                Source source=candidates.getFirst();
                PatSource.Expanded expanded=null;
                try {
                    expanded=source.family()!=null ? source.family() : PatSource.readMapped(source.file(),source.namespaceRoot());
                    String text=source.variant()==null ? expanded.text() : source.variant().render(expanded.text());
                    if(key.path().startsWith("blockstates/")) {
                        Set<Key> outputKeys=PatConnected.outputKeys(key);
                        String hash=HexFormat.of().formatHex(PatCache.digest((CACHE_VERSION+"/connected/"+key+"\n"+text).getBytes(StandardCharsets.UTF_8)));
                        byte[] data=cache.get(hash);
                        Map<Key,byte[]> group=null;
                        if(data!=null) try { group=unpackGroup(outputKeys,data); } catch(IOException ignored) {}
                        boolean hit=group!=null;
                        if(!hit) group=PatConnected.compile(key,text,backend);
                        long length=group.values().stream().mapToLong(a->a.length).sum();
                        if(bytes+length>MAX_PACK_BYTES || entries.size()+group.size()>MAX_RESOURCES)
                            throw new IOException("generated pack exceeds resource limits");
                        if(hit) hits++; else { cache.put(hash,packGroup(group)); compiled++; }
                        entries.putAll(group); bytes+=length;
                        continue;
                    }
                    boolean model=key.path().endsWith(".json");
                    String hash=HexFormat.of().formatHex(PatCache.digest((CACHE_VERSION+(model?"/model":"/texture")+"\n"+text).getBytes(StandardCharsets.UTF_8)));
                    byte[] encoded=cache.get(hash);
                    Generated generated;
                    if(encoded!=null){
                        try{generated=Generated.unpack(encoded);}catch(IOException e){generated=null;}
                    }else generated=null;
                    if(generated==null){
                        if(model)generated=new Generated(PatModel.compile(text).getBytes(StandardCharsets.UTF_8),null);
                        else {PatTexture texture=PatCompiler.compileTexture(text,backend);generated=new Generated(PatPng.encode(texture.sheet()),texture.metadata());}
                        if(bytes+generated.payload.length+(generated.metadata==null?0:generated.metadata.length)>MAX_PACK_BYTES)throw new IOException("generated pack exceeds 128 MiB");
                        cache.put(hash,generated.pack());compiled++;
                    }else hits++;
                    int length=generated.payload.length+(generated.metadata==null?0:generated.metadata.length);
                    if(bytes+length>MAX_PACK_BYTES || entries.size()+(generated.metadata==null?1:2)>MAX_RESOURCES)throw new IOException("generated pack exceeds resource limits");
                    entries.put(key,generated.payload);
                    if(generated.metadata!=null)entries.put(new Key(key.namespace,key.path+".mcmeta"),generated.metadata);
                    bytes+=length;
                } catch(IOException|IllegalArgumentException|ArithmeticException ex) { failures++; errors.accept(source.owner()+": "+key+": "+(expanded==null?source.file()+": "+ex.getMessage():expanded.diagnostic(source.file(),String.valueOf(ex.getMessage())))); }

            }
            cache.prune();
        }
        return new Snapshot(entries,hits,compiled,failures);
    }
}
