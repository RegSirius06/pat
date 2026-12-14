package pat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import pat.PatAssets.Key;
import pat.PatTransform.Direction;

/** Connected full-cube visual assets. No world, GPU or gameplay dependency. */
public final class PatConnected {
    public static final int MASK_COUNT = 64;
    public static final int FACE_VARIANTS = 16;
    private static final String PREFIX = "pat_connected/";
    private PatConnected() {}

    /** Bits follow the public PAT direction order DOWN, UP, NORTH, SOUTH, WEST, EAST. */
    public static int bit(Direction direction) { return 1 << direction.ordinal(); }
    public static boolean joined(int mask, Direction direction) {
        checkMask(mask);
        return (mask & bit(direction)) != 0;
    }

    /** A named family lets visually compatible but differently skinned blocks connect. */
    public static String validateFamily(String family) {
        if (family == null || !family.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"))
            throw new IllegalArgumentException("Connection family must be a namespaced ID such as example:metal_casings");
        return family;
    }

    /** Null families never connect across distinct block types; same-block connections remain valid. */
    public static boolean sameFamily(String first, String second) {
        return first != null && second != null && first.equals(second);
    }

    /** Face-local texture axes as used by vanilla cube UVs. Bits: left,right,top,bottom. */
    public static int faceMask(int mask, Direction face) {
        checkMask(mask);
        Direction[] edges = switch (face) {
            case DOWN -> new Direction[]{Direction.WEST, Direction.EAST, Direction.SOUTH, Direction.NORTH};
            case UP -> new Direction[]{Direction.WEST, Direction.EAST, Direction.NORTH, Direction.SOUTH};
            case NORTH -> new Direction[]{Direction.EAST, Direction.WEST, Direction.UP, Direction.DOWN};
            case SOUTH -> new Direction[]{Direction.WEST, Direction.EAST, Direction.UP, Direction.DOWN};
            case WEST -> new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.UP, Direction.DOWN};
            case EAST -> new Direction[]{Direction.SOUTH, Direction.NORTH, Direction.UP, Direction.DOWN};
        };
        int result = 0;
        for (int i=0; i<4; i++) if (joined(mask,edges[i])) result |= 1<<i;
        return result;
    }

    private static void checkMask(int mask) {
        if (mask < 0 || mask >= MASK_COUNT) throw new IllegalArgumentException("Connection mask must be 0..63");
    }
    private static String name(Direction direction) { return direction.name().toLowerCase(Locale.ROOT); }

    /** A descriptor occupies blockstates/<block_path>.patc. Generated keys are deterministic. */
    public static Set<Key> outputKeys(Key blockstate) {
        String base = base(blockstate);
        var keys = new java.util.TreeSet<Key>();
        keys.add(blockstate);
        keys.add(new Key(blockstate.namespace(), "models/item/" + base + ".json"));
        for(int m=0;m<MASK_COUNT;m++) keys.add(modelKey(blockstate,m));
        for(int m=0;m<FACE_VARIANTS;m++) keys.add(textureKey(blockstate,m));
        return Collections.unmodifiableSet(keys);
    }

    public static String stateVariant(int mask) {
        checkMask(mask);
        var properties = new java.util.ArrayList<String>();
        // Match vanilla's lexicographically sorted property keys.
        for(Direction dir:Direction.values()) properties.add(name(dir)+"="+joined(mask,dir));
        Collections.sort(properties);
        return String.join(",",properties);
    }

    public static String modelId(Key blockstate, int mask) {
        checkMask(mask);
        return blockstate.namespace()+":block/"+PREFIX+base(blockstate)+"/"+mask;
    }

    static Key modelKey(Key blockstate,int mask) {
        return new Key(blockstate.namespace(),"models/block/"+PREFIX+base(blockstate)+"/"+mask+".json");
    }
    static Key textureKey(Key blockstate,int mask) {
        return new Key(blockstate.namespace(),"textures/block/"+PREFIX+base(blockstate)+"/"+mask+".png");
    }
    private static String textureId(Key blockstate,int mask) {
        return blockstate.namespace()+":block/"+PREFIX+base(blockstate)+"/"+mask;
    }
    private static String base(Key blockstate) {
        String p=blockstate.path();
        if(!p.startsWith("blockstates/") || !p.endsWith(".json") || p.length()<=17)
            throw new IllegalArgumentException("PATC belongs at assets/<namespace>/blockstates/<block>.patc");
        return p.substring(12,p.length()-5);
    }

    /** Compiles sixteen images, once per face mask. Cube models use the same atlas sprites.
     * The expanded source keeps original line numbers: only the header is substituted.
     */
    public static Map<Key,byte[]> compile(Key blockstate,String source,PatRaster.Backend backend) throws IOException {
        PatLimits.checkSource(source);
        String[] lines=source.split("\\R",-1);
        int header=0;
        while(header<lines.length && lines[header].split("//",2)[0].isBlank()) header++;
        if(header==lines.length || !lines[header].split("//",2)[0].strip().matches("patc\\s+[12]"))
            throw PatDiagnostic.error("PATC",header+1,new String[]{"patc"},"Start with patc 1 for PAT 2 drawing commands, or patc 2 for PAT 3 inherited layers and materials");
        boolean objects=lines[header].split("//",2)[0].strip().matches("patc\\s+2");
        lines[header]=objects?"pat 3":"pat 2";
        String program=String.join("\n",lines);
        var resources=new TreeMap<Key,byte[]>();
        PatLimits limits=new PatLimits();
        for(int m=0;m<FACE_VARIANTS;m++) {
            var inputs=Map.of("joined_left",m&1,"joined_right",(m>>1)&1,"joined_top",(m>>2)&1,"joined_bottom",(m>>3)&1);
            PatTexture texture;
            try { texture=objects?PatObjects.compileConnected(program,backend,inputs,limits):PatLanguage.compileConnected(program,backend,inputs,limits); }
            catch(IllegalArgumentException | ArithmeticException ex) {
                throw new IllegalArgumentException(ex.getMessage()+"\n  Connected face mask "+m+" ("+inputs+")",ex);
            }
            for(int pixel:texture.sheet().copyPixels()) if((pixel>>>24)!=255)
                throw new IllegalArgumentException("PATC surfaces must be opaque full-cube textures; use PATM render_type for glass or cutouts (variant "+m+")");
            resources.put(textureKey(blockstate,m),PatPng.encode(texture.sheet()));
        }
        var variants=new LinkedHashMap<String,String>();
        for(int mask=0;mask<MASK_COUNT;mask++) {
            variants.put(stateVariant(mask),"{\"model\":\""+modelId(blockstate,mask)+"\"}");
            resources.put(modelKey(blockstate,mask),utf8(modelJson(blockstate,mask)));
        }
        resources.put(blockstate,utf8("{\"variants\":"+object(variants)+"}\n"));
        resources.put(new Key(blockstate.namespace(),"models/item/"+base(blockstate)+".json"),
            utf8("{\"parent\":\""+modelId(blockstate,0)+"\"}\n"));
        return Collections.unmodifiableMap(resources);
    }

    private static String modelJson(Key id,int mask) {
        var faces=new LinkedHashMap<String,String>();
        var textures=new LinkedHashMap<String,String>();
        textures.put("particle","\""+textureId(id,0)+"\"");
        for(Direction face:Direction.values()) {
            if(joined(mask,face)) continue;
            String n=name(face);
            int m=faceMask(mask,face);
            textures.put(n,"\""+textureId(id,m)+"\"");
            faces.put(n,"{\"texture\":\"#"+n+"\",\"uv\":[0,0,16,16],\"cullface\":\""+n+"\"}");
        }
        // Parent supplies ordinary item display transforms. Explicitly empty geometry for an interior cube.
        return "{\"parent\":\"minecraft:block/block\",\"textures\":"+object(textures)+",\"elements\":"
                +(faces.isEmpty()?"[]":"[{\"from\":[0,0,0],\"to\":[16,16,16],\"faces\":"+object(faces)+"}]")+"}\n";
    }
    private static String object(Map<String,String> fields) {
        var items=new java.util.ArrayList<String>();
        fields.forEach((k,v)->items.add("\""+k+"\":"+v));
        return "{"+String.join(",",items)+"}";
    }
    private static byte[] utf8(String text) { return text.getBytes(StandardCharsets.UTF_8); }
}
