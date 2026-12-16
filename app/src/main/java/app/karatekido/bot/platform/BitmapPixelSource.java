package app.karatekido.bot.platform;

import android.graphics.Bitmap;

import app.karatekido.bot.core.PixelSource;
import app.karatekido.bot.core.ScreenMapping;

/**
 * Adapter: gives the original algorithm its {@code getPixelColor(x, y)} on top of an Android
 * screenshot. Reference (1920x1080) coordinates are mapped to the real bitmap; reads outside the
 * bitmap return 0 (black), which can never match wood or the game marker.
 */
public final class BitmapPixelSource implements PixelSource {
    private final Bitmap bitmap;
    private final ScreenMapping mapping;

    public BitmapPixelSource(Bitmap bitmap, ScreenMapping mapping) {
        this.bitmap = bitmap;
        this.mapping = mapping;
    }

    @Override
    public int getRgb(int refX, int refY) {
        return getScreenRgb(mapping.mapX(refX), mapping.mapY(refY));
    }

    public int getScreenRgb(int x, int y) {
        if (x < 0 || y < 0 || x >= bitmap.getWidth() || y >= bitmap.getHeight()) {
            return 0;
        }
        return bitmap.getPixel(x, y); // sRGB ARGB; alpha is ignored by the matcher
    }
}
