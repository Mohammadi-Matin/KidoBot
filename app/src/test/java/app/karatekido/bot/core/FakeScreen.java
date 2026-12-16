package app.karatekido.bot.core;

import java.util.HashMap;
import java.util.Map;

/** Synthetic 1920x1080 reference frame: black everywhere except what a test paints. */
final class FakeScreen implements PixelSource {
    static final int WOOD = (163 << 16) | (90 << 8) | 47;
    static final int MARKER = (44 << 16) | (55 << 8) | 64;

    private final Map<Long, Integer> pixels = new HashMap<>();

    private static long key(int x, int y) {
        return ((long) x << 32) | (y & 0xFFFFFFFFL);
    }

    FakeScreen set(int x, int y, int rgb) {
        pixels.put(key(x, y), rgb);
        return this;
    }

    FakeScreen wood(int x, int y) {
        return set(x, y, WOOD);
    }

    FakeScreen woodRange(int x, int yFrom, int yToInclusive) {
        for (int y = yFrom; y <= yToInclusive; y++) {
            wood(x, y);
        }
        return this;
    }

    FakeScreen gameRunning() {
        return set(OriginalConstants.VALID_X, OriginalConstants.VALID_Y, MARKER);
    }

    @Override
    public int getRgb(int refX, int refY) {
        final Integer v = pixels.get(key(refX, refY));
        return v == null ? 0 : v;
    }
}
