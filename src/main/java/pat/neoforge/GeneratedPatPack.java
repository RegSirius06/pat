package pat.neoforge;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.*;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;
import net.neoforged.fml.ModList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import pat.PatAssets;
import net.neoforged.fml.loading.FMLPaths;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;

/** A required, low-priority virtual pack. Ordinary PNG packs retain precedence. */
final class GeneratedPatPack extends AbstractPackResources {
    private static final Logger LOG=LoggerFactory.getLogger("PAT");
    private static final long MIB=1024L*1024L;
    private static final boolean CACHING=!"false".equalsIgnoreCase(System.getProperty("pat.cache","true"));
    private static final PatAssets.Cache CACHE=new PatAssets.Cache(CACHING?32*MIB:0,
            CACHING?FMLPaths.GAMEDIR.get().resolve("cache/pat-v3"):null,CACHING?256*MIB:0);
    private static final byte[] META="{\"pack\":{\"pack_format\":34,\"description\":\"PAT generated textures\"}}".getBytes(StandardCharsets.UTF_8);
    private final PatAssets.Snapshot snapshot;
    private GeneratedPatPack(PackLocationInfo location, PatAssets.Snapshot snapshot) { super(location); this.snapshot=snapshot; }
    static void register(Consumer<Pack> output) {
        PackLocationInfo location=new PackLocationInfo("pat:generated",Component.literal("PAT generated textures"),PackSource.BUILT_IN,Optional.empty());
        Pack pack=Pack.readMetaAndCreate(location,new Pack.ResourcesSupplier() {
            @Override public PackResources openPrimary(PackLocationInfo info) { return new GeneratedPatPack(info,PatAssets.empty()); }
            @Override public PackResources openFull(PackLocationInfo info, Pack.Metadata metadata) { return new GeneratedPatPack(info,load()); }
        },PackType.CLIENT_RESOURCES,new PackSelectionConfig(true,Pack.Position.BOTTOM,true));
        if(pack==null) throw new IllegalStateException("PAT could not register its generated resource pack");
        output.accept(pack);
    }
    private static PatAssets.Snapshot load() {
        var roots=new ArrayList<PatAssets.AssetRoot>();
        for(var file:ModList.get().getModFiles()) {
            var modFile=file.getFile();
            roots.add(new PatAssets.AssetRoot(modFile.toString(),modFile.findResource("assets")));
        }
        String mode=System.getProperty("pat.backend","auto").toLowerCase(Locale.ROOT);
        if(!Set.of("auto","cpu","gpu").contains(mode)){LOG.warn("PAT: unknown backend {}, using CPU",mode);mode="cpu";}
        try(var backend=new GlRasterBackend(mode)){
            var result=PatAssets.compile(roots,CACHE,message->LOG.error("{}",message),mode.equals("cpu")?pat.PatRaster.CPU:backend);
            LOG.info("PAT: {} resources, {} compiled, {} cache hits, {} errors; GL compute frames={}, CPU fallback frames (recorded)={}, mode={}",result.keys().size(),result.compiled(),result.cacheHits(),result.failures(),backend.gpuImages(),backend.cpuImages(),mode);
            return result;
        }
    }
    @Override public IoSupplier<InputStream> getRootResource(String... elements) {
        return elements.length==1 && elements[0].equals("pack.mcmeta")?()->new ByteArrayInputStream(META):null;
    }
    @Override public IoSupplier<InputStream> getResource(PackType type,ResourceLocation id) {
        if(type!=PackType.CLIENT_RESOURCES) return null;
        PatAssets.Key key;
        try { key=new PatAssets.Key(id.getNamespace(),id.getPath()); } catch(IllegalArgumentException ex) { return null; }
        return snapshot.keys().contains(key)?()->snapshot.open(key):null;
    }
    @Override public void listResources(PackType type,String namespace,String path,PackResources.ResourceOutput output) {
        if(type!=PackType.CLIENT_RESOURCES) return;
        String prefix=path.isEmpty()?"":path.endsWith("/")?path:path+"/";
        for(var key:snapshot.keys()) if(key.namespace().equals(namespace)&&key.path().startsWith(prefix)) {
            output.accept(ResourceLocation.fromNamespaceAndPath(key.namespace(),key.path()),()->snapshot.open(key));
        }
    }
    @Override public Set<String> getNamespaces(PackType type) { return type==PackType.CLIENT_RESOURCES?snapshot.namespaces():Set.of(); }
    @Override public void close() {}
}
