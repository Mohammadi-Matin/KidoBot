package app.karatekido.bot.core;

/**
 * Replacement for the original's {@code BufferedImage b} + {@code getPixelColor(x, y)}.
 *
 * <p>Coordinates are in the 1920x1080 <b>reference frame</b> of the original program.
 * Implementations translate them to whatever the real image is (see {@link ScreenMapping}).
 * Out-of-range reads must return a colour that is neither wood nor the marker colour
 * (e.g. 0 = black), so that probing outside the image can never trigger an action.
 */
public interface PixelSource {
    /** @return colour as 0xAARRGGBB or 0xRRGGBB; the alpha byte is ignored. */
    int getRgb(int refX, int refY);
}
