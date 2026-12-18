package pat;

import java.io.IOException;
import java.nio.file.*;

/** Rasterize a line of monochrome glyphs from a compact row-mask alphabet. */
public final class PatGlyphs {
    private PatGlyphs() {}
    public static void generate(Path root,String name,Path alphabet) throws IOException {
        if(!name.matches("[a-z0-9_-]+:[a-z0-9_-]+")) throw new IllegalArgumentException("Expected mod:font");
        var lines=Files.readAllLines(alphabet);
        if(lines.isEmpty() || lines.size()>256) throw new IllegalArgumentException("Expected 1..256 glyphs");
        String[] id=name.split(":");
        StringBuilder chars=new StringBuilder();
        StringBuilder texture=new StringBuilder("pat 2\nsize "+(8*lines.size())+" 8\nbackground none\n");
        int x=0;
        for(String row:lines) {
            if(!row.matches("[0-9A-Fa-f]{4} [0-9A-Fa-f]{16}")) throw new IllegalArgumentException("Expected XXXX 16hex");
            char c=(char)Integer.parseInt(row.substring(0,4),16);
            if(c<33 || c==34 || c==92 || Character.isSurrogate(c) || chars.indexOf(""+c)>=0)
                throw new IllegalArgumentException("Unsupported/duplicate glyph");
            chars.append(c);
            for(int y=0;y<8;y++) {
                int mask=Integer.parseInt(row.substring(5+2*y,7+2*y),16);
                for(int i=0;i<8;i++) if((mask&(128>>i))!=0)
                    texture.append("pixel ").append(x+i).append(' ').append(y).append(" #FFFFFF\n");
            }
            x+=8;
        }
        PatCompiler.compile(texture.toString());
        var base=root.resolve("assets/"+id[0]);
        var tex=base.resolve("textures/font/"+id[1]+".pat");
        var font=base.resolve("font/"+id[1]+".json");
        Files.createDirectories(tex.getParent());
        Files.createDirectories(font.getParent());
        if(Files.exists(font)||Files.exists(tex)) throw new FileAlreadyExistsException(name);
        Files.writeString(tex,texture,StandardOpenOption.CREATE_NEW);
        Files.writeString(font,"""
            {"providers":[{"type":"bitmap","file":"%s:font/%s.png","ascent":7,"height":8,"chars":["%s"]}]}
            """.formatted(id[0],id[1],chars),StandardOpenOption.CREATE_NEW);
    }
}
