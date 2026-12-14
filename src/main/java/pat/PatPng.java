package pat;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

/** Optional desktop-JDK adapter. PNG I/O; core rasterizer is pure Java. */
public final class PatPng {
    private PatPng() {}
    public static void write(PatImage image, Path output) throws IOException {
        Path parent=output.toAbsolutePath().getParent(); if (parent!=null) Files.createDirectories(parent);
        try (OutputStream stream=Files.newOutputStream(output)) { write(image,stream); }
    }
    public static void write(PatImage image, OutputStream output) throws IOException {
        BufferedImage b=new BufferedImage(image.width(),image.height(),BufferedImage.TYPE_INT_ARGB);
        b.setRGB(0,0,image.width(),image.height(),image.copyPixels(),0,image.width());
        if (!ImageIO.write(b,"png",output)) throw new IOException("PNG writer unavailable");
    }
    public static byte[] encode(PatImage image) throws IOException {
        ByteArrayOutputStream output=new ByteArrayOutputStream();
        write(image,output);
        return output.toByteArray();
    }
    public static PatImage read(Path input) throws IOException {
        try (ImageInputStream stream=ImageIO.createImageInputStream(input.toFile())) {
            if (stream==null) throw new IOException("cannot open " + input);
            var readers=ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) throw new IOException("not a supported image: " + input);
            ImageReader reader=readers.next();
            try {
                if (!reader.getFormatName().equalsIgnoreCase("png")) throw new IOException("not a PNG: " + input);
                reader.setInput(stream);
                int w=reader.getWidth(0), h=reader.getHeight(0); PatImage.checkSize(w,h);
                BufferedImage b=reader.read(0);
                return new PatImage(w,h,b.getRGB(0,0,w,h,null,0,w));
            } finally { reader.dispose(); }
        }
    }
}
