package app.karatekido.bot.core;

import static app.karatekido.bot.core.OriginalConstants.*;

/**
 * Maps the original 1920x1080 reference coordinates onto a real screenshot.
 *
 * <p>Default mapping ("fit height"): reference y=1080 maps to the screen bottom, reference
 * x=960 maps to the screen's horizontal centre, uniform scale = screenHeight / 1080.
 * The user can then adjust scale and offsets in the calibration screen, because the game's
 * on-screen position on a phone differs from the author's desktop layout.
 *
 * <pre>
 * screenX = W/2 + offsetX*W + (refX - 960) * scale
 * screenY =       offsetY*H +  refY        * scale
 * scale   = H/1080 * scalePercent/100
 * </pre>
 */
public final class ScreenMapping {
    private final double scale;
    private final double originX;
    private final double originY;

    /**
     * @param offsetXPermille horizontal shift in 1/1000 of the screen width
     * @param offsetYPermille vertical shift in 1/1000 of the screen height
     */
    public ScreenMapping(int screenWidth, int screenHeight, int scalePercent,
                         int offsetXPermille, int offsetYPermille) {
        this.scale = (screenHeight / (double) REF_HEIGHT) * (scalePercent / 100.0);
        this.originX = screenWidth / 2.0 + (offsetXPermille / 1000.0) * screenWidth;
        this.originY = (offsetYPermille / 1000.0) * screenHeight;
    }

    public int mapX(int refX) {
        return (int) Math.round(originX + (refX - REF_CENTER_X) * scale);
    }

    public int mapY(int refY) {
        return (int) Math.round(originY + refY * scale);
    }

    public double getScale() {
        return scale;
    }
}
