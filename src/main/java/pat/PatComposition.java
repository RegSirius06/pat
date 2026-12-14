package pat;

import java.util.*;

/** PAT 4 assembles bounded, separately rendered PAT 1..3 images. */
final class PatComposition {
    private record Line(int number, String[] a) {
        PatDiagnostic error(String message) { return PatDiagnostic.error("PAT",number,a,message); }
        String at(int index) {
            if (index >= a.length) throw error("Missing argument after " + a[a.length-1]);
            return a[index];
        }
        int number(int index, int low, int high) {
            try {
                int n = Integer.parseInt(at(index));
                if (n >= low && n <= high) return n;
            } catch (NumberFormatException ignored) {}
            throw error("Expected integer " + low + ".." + high + ", found " + at(index));
        }
    }

    private final PatLimits limits = new PatLimits();
    private final Map<String,PatTexture> images = new HashMap<>();
    private int width, height, frames = 1, ticks = 1;
    private boolean interpolate;
    private int[] pixels;

    static PatTexture compile(String source, PatRaster.Backend backend) {
        return new PatComposition().run(source, backend);
    }

    private static String clean(String line) { return line.split("//",2)[0].strip(); }

    private PatTexture run(String source, PatRaster.Backend backend) {
        String[] raw = source.split("\\R",-1);
        if (raw.length > PatLimits.MAX_LINES) throw new IllegalArgumentException("PAT line limit exceeded");
        boolean header = false, background = false, animation = false;
        int color = 0;
        long stored = 0;
        for (int i = 0; i < raw.length; i++) {
            String text = clean(raw[i]);
            if (text.isEmpty()) continue;
            if (!header) { header = true; continue; }
            String[] a = text.split("\\s+");
            Line l = new Line(i+1,a);
            if (width == 0 && !a[0].equals("size")) throw l.error("expected size WIDTH HEIGHT");
            switch (a[0]) {
                case "size" -> {
                    if (a.length != 3 || width != 0) throw l.error("Declare size WIDTH HEIGHT once");
                    width = l.number(1,1,PatImage.MAX_SIDE);
                    height = l.number(2,1,PatImage.MAX_SIDE);
                }
                case "background" -> {
                    if (pixels != null || background || a.length != 2 || !a[1].matches("none|#[a-fA-F0-9]{6}([a-fA-F0-9]{2})?"))
                        throw l.error("Use background none, #RRGGBB or #RRGGBBAA once before drawing");
                    background = true;
                    if (!a[1].equals("none")) {
                        int n = Integer.parseUnsignedInt(a[1].substring(1),16);
                        color = a[1].length()==7 ? 0xff000000|n : Integer.rotateRight(n,8);
                    }
                }
                case "animation" -> {
                    if (pixels != null || animation || !(a.length==3 || (a.length==4 && a[3].equals("interpolate"))))
                        throw l.error("Declare animation FRAMES TICKS [interpolate] once before drawing");
                    animation = true;
                    frames = l.number(1,1,PatLimits.MAX_FRAMES);
                    ticks = l.number(2,1,Integer.MAX_VALUE);
                    interpolate = a.length==4;
                }
                case "image" -> {
                    if (a.length != 2 || !a[1].matches("[A-Za-z_][A-Za-z0-9_]{0,63}"))
                        throw l.error("Expected image NAME followed by a PAT program and endimage, or image NAME PATH.pat");
                    if (images.size() >= 64 || images.containsKey(a[1])) throw l.error("Duplicate image name or more than 64 images");
                    int start = ++i;
                    while (i < raw.length && !clean(raw[i]).equals("endimage")) i++;
                    if (i == raw.length) throw l.error("Missing endimage for " + a[1]);
                    String body = String.join("\n",Arrays.copyOfRange(raw,start,i));
                    String first = body.lines().map(PatComposition::clean).filter(s -> !s.isEmpty()).findFirst().orElse("");
                    if (!first.matches("pat\\s+[123]")) throw l.error("Use a PAT 1, 2 or 3 source for image " + a[1]);
                    PatTexture image;
                    try { image = PatCompiler.renderImage(body,backend,limits); }
                    catch (PatDiagnostic d) { throw d.remap(start+d.line(),d.source()); }
                    catch (IllegalArgumentException ex) { throw l.error(ex.getMessage()); }
                    stored += (long)image.sheet().width() * image.sheet().height();
                    if (stored > 2L * PatImage.MAX_PIXELS) throw l.error("Combined input images exceed 8388608 pixels");
                    images.put(a[1],image);
                }
                case "paste" -> {
                    if (pixels == null) {
                        try { PatImage.checkSize(width,height*frames); }
                        catch (IllegalArgumentException e) { throw l.error(e.getMessage()); }
                        pixels = new int[width*height*frames];
                        Arrays.fill(pixels,color);
                    }
                    paste(l);
                }
                default -> throw l.error("Expected image NAME, paste NAME X Y, background or animation");
            }
        }
        if (pixels == null) throw PatDiagnostic.error("PAT",1,new String[]{"pat","4"},"Composition needs at least one paste NAME X Y");
        return new PatTexture(new PatImage(width,height*frames,pixels),height,ticks,interpolate);
    }

    private PatTexture image(Line l, String name) {
        var image = images.get(name);
        if (image == null) throw l.error("Unknown image " + name + ". Declare it before paste.");
        if (image.animated() && image.frames() != frames) throw l.error("Image " + name + " needs animation " + image.frames() + " TICKS");
        return image;
    }

    private static int pixel(PatTexture source, int x, int y, int frame) {
        return source.sheet().argb(x,y+(source.animated() ? frame*source.frameHeight() : 0));
    }

    private void paste(Line l) {
        PatTexture source = image(l,l.at(1)), mask = null;
        int x0 = l.number(2,0,width-1), y0 = l.number(3,0,height-1);
        int sx = 0, sy = 0, w = source.sheet().width(), h = source.frameHeight();
        int scale = 1, angle = 0, opacity = 255;
        boolean flipX = false, flipY = false, replace = false;
        var seen = new HashSet<String>();
        for (int i = 4; i < l.a.length;) {
            String option = l.at(i++);
            if (!seen.add(option)) throw l.error("Duplicate paste option " + option);
            switch (option) {
                case "crop" -> {
                    sx = l.number(i++,0,w-1); sy = l.number(i++,0,h-1);
                    w = l.number(i++,1,w-sx); h = l.number(i++,1,h-sy);
                }
                case "scale" -> scale = l.number(i++,1,PatImage.MAX_SIDE);
                case "rotate" -> {
                    angle = l.number(i++,0,270);
                    if (angle%90 != 0) throw l.error("Use rotate 0, 90, 180 or 270");
                }
                case "flip" -> {
                    String axes = l.at(i++);
                    if (!Set.of("x","y","xy").contains(axes)) throw l.error("Use flip x, y or xy");
                    flipX = axes.contains("x"); flipY = axes.contains("y");
                }
                case "mask" -> {
                    mask = image(l,l.at(i++));
                    if (mask.sheet().width()!=source.sheet().width() || mask.frameHeight()!=source.frameHeight())
                        throw l.error("Mask must match the uncropped image dimensions");
                }
                case "opacity" -> opacity = l.number(i++,0,255);
                case "replace" -> replace = true;
                default -> throw l.error("Unknown paste option " + option + ". Use crop, rotate, scale, flip, mask, opacity or replace.");
            }
        }
        boolean swap = angle%180 != 0;
        int outW = (swap?h:w)*scale, outH = (swap?w:h)*scale;
        if (x0 + outW > width || y0 + outH > height) throw l.error("Pasted image extends past the canvas. Move it or crop it first.");
        try { limits.spend((long)outW*outH*frames); }
        catch (IllegalArgumentException ex) { throw l.error(ex.getMessage()); }
        for (int f=0; f<frames; f++) for (int y=0; y<outH; y++) for (int x=0; x<outW; x++) {
            int u=x/scale, v=y/scale;
            int ix=switch(angle) { case 90 -> v; case 180 -> w-1-u; case 270 -> w-1-v; default -> u; };
            int iy=switch(angle) { case 90 -> h-1-u; case 180 -> h-1-v; case 270 -> u; default -> v; };
            ix = sx + (flipX ? w-1-ix : ix);
            iy = sy + (flipY ? h-1-iy : iy);
            int c = pixel(source,ix,iy,f);
            int alpha = ((c>>>24)*opacity*(mask == null ? 255 : pixel(mask,ix,iy,f)>>>24)+32512)/65025;
            c = alpha<<24 | (c&0xffffff);
            int dst = ((f*height+y0+y)*width+x0+x);
            pixels[dst] = replace ? c : PatRaster.sourceOver(c,pixels[dst]);
        }
    }
}
