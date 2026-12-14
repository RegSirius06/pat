package pat;

import java.util.*;
import java.nio.file.*;
import java.io.IOException;

/** PAT source to immutable pixel raster. No Minecraft or graphics dependencies. */
public final class PatCompiler {
    private PatCompiler() {}
    public static PatImage compile(Path path) throws IOException {
        return compileTexture(path).sheet();
    }
    /** Returns the sprite sheet (including all frames for an animation). */
    public static PatImage compile(String source) { return compileTexture(source).sheet(); }
    public static PatTexture compileTexture(Path path) throws IOException {
        Path absolute = path.toAbsolutePath().normalize();
        return compileTexture(absolute, PatSource.defaultRoot(absolute));
    }
    /** Resolve includes relative to the source, confined to the given resource root. */
    public static PatTexture compileTexture(Path path, Path root) throws IOException {
        var expanded=PatSource.readMapped(path,root);
        try { return compileTexture(expanded.text()); }
        catch(IllegalArgumentException ex) { throw new IllegalArgumentException(expanded.diagnostic(path.toAbsolutePath().normalize(),String.valueOf(ex.getMessage())),ex); }
    }
    public static PatTexture compileTexture(String source) { return compileTexture(source, PatRaster.CPU); }
    public static PatTexture compileTexture(String source, PatRaster.Backend backend) {
        PatLimits.checkSource(source);
        return renderImage(source,backend,new PatLimits());
    }
    static PatTexture renderImage(String source, PatRaster.Backend backend, PatLimits limits) {
        String header = source.lines().map(s -> s.split("//", 2)[0].strip())
                .filter(s -> !s.isEmpty()).findFirst().orElse("");
        if (header.matches("pat\\s+4")) return PatComposition.compile(source, backend);
        if (header.matches("pat\\s+3")) return PatObjects.compileConnected(source, backend, Map.of(), limits);
        if (header.matches("pat\\s+2")) return PatLanguage.compileConnected(source, backend, Map.of(), limits);
        return PatTexture.still(new Parser(source, backend, limits).parse());
    }

    private record Line(int number, String text) {
        String[] tokens() { return text.split("\\s+"); }
        IllegalArgumentException error(String message) {
            return PatDiagnostic.error("PAT", number, tokens(), message);
        }
    }
    private static final class Parser {
        final List<Line> lines = new ArrayList<>();
        final Map<String,Integer> palette = new HashMap<>();
        int next, w, h;
        PatRaster.Canvas canvas;
        final PatRaster.Backend backend;
        final PatLimits limits;
        Parser(String source, PatRaster.Backend backend, PatLimits limits) {
            this.limits = limits;
            this.backend=backend;
            String[] raw = source.split("\\R", -1);
            if (raw.length > PatLimits.MAX_LINES) throw new IllegalArgumentException("PAT line limit exceeded");
            for (int i = 0; i < raw.length; i++) {
                String s = raw[i];
                int comment = s.indexOf("//");
                if (comment >= 0) s = s.substring(0, comment);
                s = s.strip();
                if (!s.isEmpty()) lines.add(new Line(i + 1, s));
            }
        }
        Line take() {
            if (next == lines.size()) throw PatDiagnostic.eof("PAT", lines.isEmpty()?1:lines.getLast().number(), lines.isEmpty()?new String[0]:lines.getLast().tokens(), "Expected another declaration, matrix row or end.");
            return lines.get(next++);
        }
        boolean peek(String token) {
            return next < lines.size() && lines.get(next).tokens()[0].equals(token);
        }
        int number(Line line, String s) {
            try { return Integer.parseInt(s); }
            catch (NumberFormatException e) { throw line.error("expected integer: " + s); }
        }
        void count(Line line, String[] a, int n) {
            if (a.length != n) throw PatDiagnostic.arity("PAT",line.number(),a,a[0],n,a.length);
        }
        int color(Line line, String s) {
            if (s.equals("none") || s.equals(".")) return 0;
            if (s.startsWith("#")) {
                if (!s.matches("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")) throw line.error("expected #RRGGBB or #RRGGBBAA");
                long n = Long.parseLong(s.substring(1), 16);
                return s.length() == 7 ? (int)(0xff000000L | n) : (int)((n >>> 8) | ((n & 255) << 24));
            }
            Integer c = palette.get(s);
            if (c == null) throw line.error("unknown color: " + s);
            return c;
        }
        void point(Line l, int x, int y) {
            if (x < 0 || x >= w || y < 0 || y >= h) throw l.error("point out of bounds: (" + x + "," + y + ") on a " + w + "x" + h + " canvas");
        }
        void put(int x, int y, int c) { canvas.pixel(x,y,c); }
        void rect(int x0, int y0, int x1, int y1, int c) { canvas.rect(x0,y0,x1,y1,c); }
        void line(int x0, int y0, int x1, int y1, int c) { canvas.line(x0,y0,x1,y1,c); }
        PatImage parse() {
            Line header = take();
            if (!header.text().equals("pat 1") && !Arrays.equals(header.tokens(), new String[]{"pat","1"}))
                throw header.error("expected pat 1, pat 2 or pat 3");
            Line size = take(); String[] sz = size.tokens(); count(size,sz,3);
            if (!sz[0].equals("size")) throw size.error("expected size WIDTH HEIGHT");
            w = number(size,sz[1]); h = number(size,sz[2]);
            try { PatImage.checkSize(w,h); } catch (IllegalArgumentException e) { throw size.error(e.getMessage()); }
            Line bg = size; String bgName = "none";
            if (peek("background")) { bg = take(); String[] a=bg.tokens(); count(bg,a,2); bgName=a[1]; }
            if (peek("palette")) {
                Line p=take(); count(p,p.tokens(),1);
                while (!peek("end")) {
                    if(next>=lines.size())throw PatDiagnostic.eof("PAT",p.number(),p.tokens(),"The palette block is missing its closing end.");
                    Line l=take(); String[] a=l.tokens(); if(a.length!=2)throw PatDiagnostic.arity("PAT",l.number(),a,"palette-entry",2,a.length);
                    if (!a[0].matches("[A-Za-z0-9_][A-Za-z0-9_-]*") || a[0].equals("none") || a[0].equals("end"))
                        throw l.error("invalid palette name: " + a[0]);
                    if (!a[1].startsWith("#") && !a[1].equals("none")) throw l.error("palette value must be a literal color");
                    if (palette.putIfAbsent(a[0],color(l,a[1])) != null) throw l.error("duplicate palette name: " + a[0]);
                }
                Line end=take(); count(end,end.tokens(),1);
            }
            canvas = new PatRaster.Canvas(w,h,color(bg,bgName),backend,limits);
            while (next < lines.size()) {
                limits.spend(1);
                Line l = take(); String[] a=l.tokens();
                switch (a[0]) {
                    case "pixel" -> {
                        count(l,a,4); int x=number(l,a[1]), y=number(l,a[2]); point(l,x,y); put(x,y,color(l,a[3]));
                    }
                    case "line", "rect", "outline" -> {
                        count(l,a,6); int x=number(l,a[1]), y=number(l,a[2]), u=number(l,a[3]), v=number(l,a[4]);
                        point(l,x,y); point(l,u,v); int c=color(l,a[5]);
                        switch (a[0]) {
                            case "line" -> line(x,y,u,v,c);
                            case "rect" -> rect(x,y,u,v,c);
                            case "outline" -> { line(x,y,u,y,c); line(u,y,u,v,c); line(u,v,x,v,c); line(x,v,x,y,c); }
                        }
                    }
                    case "matrix" -> matrix(l,a);
                    default -> throw PatDiagnostic.unknown("PAT",l.number(),a,List.of("pixel","line","rect","outline","matrix"),"texture");
                }
            }
            return canvas.finish();
        }
        void matrix(Line l, String[] a) {
            int x=0,y=0,mw=w,mh=h;
            if (a.length != 1) {
                count(l,a,5); x=number(l,a[1]); y=number(l,a[2]); mw=number(l,a[3]); mh=number(l,a[4]);
                if (mw<=0 || mh<=0 || (long)x+mw>w || (long)y+mh>h) throw l.error("matrix dimensions out of bounds");
                point(l,x,y);
            }
            for (int row=0; row<mh; row++) {
                Line r=take(); if(r.text().equals("end"))throw r.error("matrix row missing: expected "+mh+" rows, found "+row); String[] cells=r.tokens();
                if (cells.length == 1 && cells[0].length() == mw && mw>1) cells=cells[0].split("");
                if (cells.length != mw) throw r.error("matrix row must have " + mw + " pixels, but found " + cells.length);
                for (int col=0; col<mw; col++) put(x+col,y+row,color(r,cells[col]));
            }
            Line end=take(); if (!end.text().equals("end")) throw end.error("expected end after matrix");
        }
    }
}
