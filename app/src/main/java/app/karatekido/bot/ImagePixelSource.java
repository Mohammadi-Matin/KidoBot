package app.karatekido.bot.platform;

import android.media.Image;

import java.nio.ByteBuffer;

import app.karatekido.bot.core.PixelSource;
import app.karatekido.bot.core.ScreenMapping;

/**
 * Reads pixels straight out of an RGBA_8888 {@link Image} from the screen-capture ImageReader:
 * no bitmap copy, so each probe costs a few nanoseconds. Only valid while the image is open
 * (the engine holds {@link FastCapture#lock} while using it).
 */
final class ImagePixelSource implements PixelSource {
    private final ByteBuffer buffer;
    private final int rowStride;
    private final int pixelStride;
    private final int width;
    private final int height;
    private final ScreenMapping mapping;

    ImagePixelSource(Image image, ScreenMapping mapping) {
        final Image.Plane plane = image.getPlanes()[0];
        this.buffer = plane.getBuffer();
        this.rowStride = plane.getRowStride();
        this.pixelStride = plane.getPixelStride();
        this.width = image.getWidth();
        this.height = image.getHeight();
        this.mapping = mapping;
    }

    @Override
    public int getRgb(int refX, int refY) {
        return getScreenRgb(mapping.mapX(refX), mapping.mapY(refY));
    }

    int getScreenRgb(int x, int y) {
        if (x < 0 || y < 0 || x >= width || y >= height) {
            return 0;
        }
        final int off = y * rowStride + x * pixelStride;
        if (off + 2 >= buffer.limit()) {
            return 0;
        }
        return ((buffer.get(off) & 0xFF) << 16) | ((buffer.get(off + 1) & 0xFF) << 8) | (buffer.get(off + 2) & 0xFF);
    }
}
