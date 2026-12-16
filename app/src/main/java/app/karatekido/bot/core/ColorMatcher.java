package app.karatekido.bot.core;

/** Colour comparison. With tolerance 0 this is the exact match the original used. */
public final class ColorMatcher {
    private ColorMatcher() {}

    public static boolean matches(int rgb, int r, int g, int b, int tolerance) {
        final int pr = (rgb >> 16) & 0xFF;
        final int pg = (rgb >> 8) & 0xFF;
        final int pb = rgb & 0xFF;
        return Math.abs(pr - r) <= tolerance
                && Math.abs(pg - g) <= tolerance
                && Math.abs(pb - b) <= tolerance;
    }
}
