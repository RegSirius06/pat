package pat;

import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

/** Common code. Load from the same mod JAR on both sides, never from a client resource pack. */
public record PatLayout(int width, int height, int accent, List<Cell> cells) {
    public enum Kind { INPUT, OUTPUT, FUEL, INVENTORY, BAR, TANK, BUTTON, LABEL, ICON, ART, GRAPH }
    public record Cell(Kind kind, String key, int x, int y, int w, int h, int slot, String skin) {
        public Cell(Kind kind,String key,int x,int y,int w,int h,int slot) { this(kind,key,x,y,w,h,slot,""); }
        public boolean contains(double u, double v) {
            return u >= x && v >= y && u < x+w && v < y+h;
        }
    }
    public PatLayout { cells = List.copyOf(cells); }
    public List<Cell> slots() { return cells.stream().filter(c -> c.slot >= 0).toList(); }
    public Cell cell(String key) {
        return cells.stream().filter(c -> c.key.equals(key)).findFirst().orElseThrow();
    }
    public static PatLayout load(Class<?> mod, String path) {
        try (var stream = Objects.requireNonNull(mod.getResourceAsStream(path), path)) {
            byte[] bytes=stream.readNBytes(8193);
            if(bytes.length>8192) throw new IllegalArgumentException("Layout too large");
            return parse(new String(bytes, StandardCharsets.UTF_8));
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }
    public static float fraction(double n) {
        return Double.isFinite(n) ? (float)Math.max(0, Math.min(1, n)) : 0;
    }
    private record Part(Kind kind,String key,int w,int h,int cols,int rows) {}
    private static Part part(String token) {
        String[] a = token.split(":",-1);
        if (a.length < 2 || !a[1].matches("[a-z][a-z0-9_.-]{0,47}"))
            throw new IllegalArgumentException("Expected kind:key");
        Kind k = Kind.valueOf(a[0].toUpperCase(Locale.ROOT));
        int cols=1, rows=1;
        if (k == Kind.INVENTORY) throw new IllegalArgumentException("Use inventory on its own line");
        boolean item = k==Kind.INPUT || k==Kind.OUTPUT || k==Kind.FUEL;
        if (a.length == 3 && item && a[2].matches("[1-9]x[1-5]")) {
            cols=a[2].charAt(0)-48;
            rows=a[2].charAt(2)-48;
        } else if (a.length != 2) throw new IllegalArgumentException("Invalid grid");
        int w=switch(k) {
            case GRAPH -> 96;
            case LABEL -> 100;
            case BUTTON -> 72;
            case BAR -> 62;
            default -> 18*cols;
        };
        return new Part(k,a[1],w,k==Kind.TANK ? 54 : k==Kind.GRAPH ? 36 : 18*rows,cols,rows);
    }
    public static PatLayout parse(String source) {
        if (source.length()>8192) throw new IllegalArgumentException("PatLayout exceeds 8192 characters");
        if (source.lines().map(String::strip).filter(t->!t.isEmpty() && !t.startsWith("//")).findFirst().orElse("").startsWith("patgui 2 ")) return custom(source);
        int accent=0xff4edaca, width=176, line=0;
        boolean inventory=false, header=false;
        List<List<Part>> rows=new ArrayList<>();
        for (String raw:source.lines().toList()) {
            line++;
            String s=raw.strip();
            if (s.isEmpty() || s.startsWith("//")) continue;
            try {
                if (!header && s.matches("patgui 1 #[a-fA-F0-9]{6}")) {
                    header=true;
                    accent=0xff000000|Integer.parseInt(s.substring(10),16);
                } else if (!header || inventory) throw new IllegalArgumentException("Expected header or unexpected line after inventory");
                else if (s.equals("inventory")) inventory=true;
                else if (s.startsWith("row ")) {
                    var r=Arrays.stream(s.substring(4).strip().split("\\s+")).map(PatLayout::part).toList();
                    if(r.stream().anyMatch(p->p.kind==Kind.ART)) throw new IllegalArgumentException("Art requires v2");
                    rows.add(r);
                    width=Math.max(width,14+span(r));
                } else throw new IllegalArgumentException("Unknown command");
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException("PATGUI line "+line+": "+ex.getMessage(),ex);
            }
        }
        if (rows.isEmpty() || width>306) throw new IllegalArgumentException("Empty or too wide");
        List<Cell> cells=new ArrayList<>();
        int y=19,index=0;
        for(var row:rows) {
            int x=(width-span(row))/2, h=row.stream().mapToInt(Part::h).max().orElseThrow();
            for(var p:row) {
                int top=y+(h-p.h)/2;
                switch(p.kind) {
                    case INPUT,OUTPUT,FUEL -> {
                        for(int i=0;i<p.cols*p.rows;i++) {
                            String key=p.key+(p.cols*p.rows==1 ? "" : "."+i);
                            cells.add(new Cell(p.kind,key,x+18*(i%p.cols),top+18*(i/p.cols),18,18,index++));
                        }
                    }
                    default -> cells.add(new Cell(p.kind,p.key,x,top,p.w,p.h,-1));
                }
                x+=6+p.w;
            }
            y+=h+5;
        }
        if (inventory) {
            y+=12;
            for(int i=0;i<36;i++) {
                int inv=(i+9)%36;
                cells.add(new Cell(Kind.INVENTORY,"inv."+inv,(width-162)/2+18*(i%9),
                    y+18*(i/9)+(i>=27?4:0),18,18,index++));
            }
            y+=76;
        }
        if (y+7>232 || cells.size()>128) throw new IllegalArgumentException("Too tall or too many cells");
        Set<String> keys=new HashSet<>();
        for(var c:cells) if (!keys.add(c.key)) throw new IllegalArgumentException("Duplicate "+c.key);
        return new PatLayout(width,y+7,accent,cells);
    }
    // Fixed canvas. Slot order follows declaration order, independent of coordinates.
    private static PatLayout custom(String source) {
        int width=0,height=0,accent=0,index=0,line=0;
        List<Cell> cells=new ArrayList<>();
        Set<String> keys=new HashSet<>();
        boolean inventory=false;
        for(String raw:source.lines().toList()) {
            line++;
            String text=raw.strip();
            if(text.isEmpty() || text.startsWith("//")) continue;
            String[] a=text.split("\\s+");
            try {
                if(width==0) {
                    if(a.length!=5 || !a[2].matches("#[a-fA-F0-9]{6}")) throw new IllegalArgumentException("Expected patgui 2 #RRGGBB W H");
                    accent=0xff000000|Integer.parseInt(a[2].substring(1),16);
                    width=Integer.parseInt(a[3]); height=Integer.parseInt(a[4]);
                    if(width<40 || height<24 || width>320 || height>240) throw new IllegalArgumentException("Canvas outside 40x24..320x240");
                    continue;
                }
                if(a[0].equals("inventory") && a.length==3 && !inventory) {
                    inventory=true;
                    int x=Integer.parseInt(a[1]), y=Integer.parseInt(a[2]);
                    if(y<12) throw new IllegalArgumentException("No space for inventory label");
                    for(int i=0;i<36;i++) cells.add(new Cell(Kind.INVENTORY,"inv."+((i+9)%36),
                        x+18*(i%9),y+18*(i/9)+(i>=27?4:0),18,18,index++));
                } else {
                    if(a.length<5 || a.length>6) throw new IllegalArgumentException("Expected type:key X Y W H [skin]");
                    Part p=part(a[0]);
                    if(p.rows*p.cols!=1 || a[0].split(":").length!=2) throw new IllegalArgumentException("Use individual cells");
                    int x=Integer.parseInt(a[1]), y=Integer.parseInt(a[2]),w=Integer.parseInt(a[3]),h=Integer.parseInt(a[4]);
                    String skin=a.length==6?a[5]:"";
                    if(!skin.isEmpty() && (!skin.matches("[a-z0-9_.-]+:[a-z0-9_./-]+") || skin.contains("..")))
                        throw new IllegalArgumentException("Bad texture identifier");
                    boolean slot=p.kind==Kind.INPUT || p.kind==Kind.FUEL || p.kind==Kind.OUTPUT;
                    if((slot||p.kind==Kind.ICON) && (w!=18||h!=18)) throw new IllegalArgumentException("Slots and icons require 18x18");
                    if(p.kind==Kind.ART && skin.isEmpty()) throw new IllegalArgumentException("Art needs a texture");
                    if(!skin.isEmpty() && !slot && p.kind!=Kind.BUTTON && p.kind!=Kind.ART)
                        throw new IllegalArgumentException("Skin only for art, buttons and slots");
                    if((p.kind==Kind.LABEL || p.kind==Kind.BUTTON) && h<12) throw new IllegalArgumentException("Label too short");
                    cells.add(new Cell(p.kind,p.key,x,y,w,h,slot?index++:-1,skin));
                }
                if(cells.size()>128) throw new IllegalArgumentException("Too many cells");
            } catch(IllegalArgumentException ex) {
                throw new IllegalArgumentException("PATGUI line "+line+": "+ex.getMessage(),ex);
            }
        }
        if(cells.isEmpty()) throw new IllegalArgumentException("Empty layout");
        List<Cell> solid=new ArrayList<>();
        for(Cell c:cells) {
            if(!keys.add(c.key)) throw new IllegalArgumentException("Duplicate "+c.key);
            int min=c.kind==Kind.ART ? 1:6;
            if(c.w<min || c.h<min || c.x<0 || c.y<0 || c.x>width-c.w || c.y>height-c.h)
                throw new IllegalArgumentException("Out of bounds: "+c.key);
            if(c.kind==Kind.ART) continue;
            for(Cell d:solid) if(c.x<d.x+d.w && c.x+c.w>d.x && c.y<d.y+d.h && c.y+c.h>d.y)
                throw new IllegalArgumentException("Overlap: "+c.key+" and "+d.key);
            solid.add(c);
        }
        return new PatLayout(width,height,accent,cells);
    }
    private static int span(List<Part> parts) {
        return parts.stream().mapToInt(p->p.w+6).sum()-6;
    }
}
