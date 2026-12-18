package pat;

import java.io.IOException;
import java.nio.file.*;

/** Generate editable, transparent profession layers on the 64x64 villager UV map. */
public final class PatUniform {
    private PatUniform() {}
    public static String source(String cloth,String trim,String lens,boolean zombie) {
        for(String color:new String[]{cloth,trim,lens})
            if(!color.matches("#[0-9a-fA-F]{6}")) throw new IllegalArgumentException("Expected #RRGGBB");
        return """
            pat 2
            size 64 64
            background none
            rect 0 44 27 62 %1$s
            rect 0 48 27 49 %2$s
            rect 0 56 27 58 #212B38
            rect 9 56 11 58 %2$s
            rect 7 51 12 54 #213344
            line 8 52 11 52 %3$s
            line 9 45 9 55 #1A2431
            line 6 60 13 60 %2$s
            rect 16 26 43 37 %1$s
            rect 44 26 59 36 %1$s
            rect 44 33 59 34 %2$s
            rect 40 42 63 45 %1$s
            rect 40 43 63 43 %2$s
            rect 0 34 15 37 #243341
            rect 0 8 31 10 %2$s
            rect 0 11 31 11 #233344
            rect 8 12 10 13 %3$s
            rect 13 12 15 13 %3$s
            line 11 12 12 12 #324457
            """.formatted(cloth,trim,lens)+(zombie?"line 7 59 10 62 none\nline 20 46 22 48 none\n":"");
    }
    public static void write(Path root,String id,String cloth,String trim,String lens) throws IOException {
        if(!id.matches("[a-z0-9_-]+:[a-z0-9_-]+")) throw new IllegalArgumentException("Expected mod:profession");
        String[] parts=id.split(":");
        for(String type:new String[]{"villager","zombie_villager"}) {
            String src=source(cloth,trim,lens,type.startsWith("zombie"));
            PatCompiler.compile(src);
            Path out=root.resolve("assets/"+parts[0]+"/textures/entity/"+type+"/profession/"+parts[1]+".pat");
            Files.createDirectories(out.getParent());
            Files.writeString(out,src,StandardOpenOption.CREATE_NEW);
        }
    }
}
