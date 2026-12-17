package android.graphics;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import javax.imageio.ImageIO;

/** Desktop version of android.graphics.BitmapRegionDecoder: decodes the whole image once, then crops. */
public final class BitmapRegionDecoder {
    private BufferedImage image;

    private BitmapRegionDecoder(BufferedImage image) {
        this.image = image;
    }

    public static BitmapRegionDecoder newInstance(InputStream is) throws IOException {
        BufferedImage image = ImageIO.read(is);
        if (image == null) throw new IOException("Image format not supported");
        return new BitmapRegionDecoder(image);
    }

    @Deprecated
    public static BitmapRegionDecoder newInstance(InputStream is, boolean isShareable) throws IOException {
        return newInstance(is);
    }

    public static BitmapRegionDecoder newInstance(byte[] data, int offset, int length) throws IOException {
        return newInstance(new ByteArrayInputStream(data, offset, length));
    }

    @Deprecated
    public static BitmapRegionDecoder newInstance(byte[] data, int offset, int length, boolean isShareable) throws IOException {
        return newInstance(data, offset, length);
    }

    public Bitmap decodeRegion(Rect rect, BitmapFactory.Options options) {
        if (image == null) throw new IllegalStateException("decodeRegion called on recycled region decoder");
        int left = Math.max(0, rect.left);
        int top = Math.max(0, rect.top);
        int right = Math.min(image.getWidth(), rect.right);
        int bottom = Math.min(image.getHeight(), rect.bottom);
        if (right <= left || bottom <= top) throw new IllegalArgumentException("rectangle is outside the image");
        return Bitmap.createBitmap(new Bitmap(image), left, top, right - left, bottom - top);
    }

    public int getWidth() {
        return image.getWidth();
    }

    public int getHeight() {
        return image.getHeight();
    }

    public void recycle() {
        image = null;
    }

    public boolean isRecycled() {
        return image == null;
    }
}
