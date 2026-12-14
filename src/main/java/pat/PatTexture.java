package pat;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

/** A static image or a vertical sprite sheet with equally sized animation frames. */
public record PatTexture(PatImage sheet, int frameHeight, int frameTime, boolean interpolate) {
    public PatTexture {
        Objects.requireNonNull(sheet);
        if (frameHeight < 1 || sheet.height() % frameHeight != 0 || frameTime < 1) {
            throw new IllegalArgumentException("invalid animation dimensions or duration");
        }
        if (sheet.height() / frameHeight > 256) throw new IllegalArgumentException("too many frames");
    }

    public static PatTexture still(PatImage image) { return new PatTexture(image, image.height(), 1, false); }
    public int frames() { return sheet.height() / frameHeight; }
    public boolean animated() { return frames() > 1; }
    public PatImage frame(int index) {
        Objects.checkIndex(index, frames());
        if (frames() == 1) return sheet;
        int size = sheet.width() * frameHeight;
        int[] pixels = new int[size];
        for (int y = 0; y < frameHeight; y++) {
            for (int x = 0; x < sheet.width(); x++) pixels[y * sheet.width() + x] = sheet.argb(x, index * frameHeight + y);
        }
        return new PatImage(sheet.width(), frameHeight, pixels);
    }

    /** Standard Minecraft sprite animation metadata, or null for a still. */
    public byte[] metadata() {
        if (!animated()) return null;
        return ("{\"animation\":{\"width\":" + sheet.width() + ",\"height\":" + frameHeight
                + ",\"frametime\":" + frameTime + ",\"interpolate\":" + interpolate + "}}\n")
                .getBytes(StandardCharsets.UTF_8);
    }
}
