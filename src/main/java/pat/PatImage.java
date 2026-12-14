package pat;

import java.util.Arrays;

/** Immutable straight-alpha ARGB raster. Coordinates: top-left origin. */
public final class PatImage {
    public static final int MAX_SIDE = 4096;
    public static final int MAX_PIXELS = 4_194_304;
    private final int width, height;
    private final int[] pixels;

    public PatImage(int width, int height, int[] argb) {
        checkSize(width, height);
        if (argb.length != width * height) throw new IllegalArgumentException("wrong pixel count");
        this.width = width;
        this.height = height;
        this.pixels = argb.clone();
    }
    public static void checkSize(int width, int height) {
        if (width <= 0 || height <= 0 || width > MAX_SIDE || height > MAX_SIDE
                || (long) width * height > MAX_PIXELS)
            throw new IllegalArgumentException("invalid or excessive image size: " + width + "x" + height);
    }
    public int width() { return width; }
    public int height() { return height; }
    public int argb(int x, int y) {
        if (x < 0 || y < 0 || x >= width || y >= height) throw new IndexOutOfBoundsException(x + "," + y);
        return pixels[y * width + x];
    }
    public int[] copyPixels() { return pixels.clone(); }
    @Override public boolean equals(Object obj) {
        return obj instanceof PatImage other && width == other.width && height == other.height
            && Arrays.equals(pixels, other.pixels);
    }
    @Override public int hashCode() { return 31 * (31 * width + height) + Arrays.hashCode(pixels); }
}
