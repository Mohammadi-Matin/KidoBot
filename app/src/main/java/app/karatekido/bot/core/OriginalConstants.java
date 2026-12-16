package app.karatekido.bot.core;

/**
 * Every magic number from the original {@code BotDriver.java}, unchanged.
 *
 * <p>Pixel coordinates are in the <b>reference frame</b> of the original program:
 * a 1920x1080 desktop screenshot. On Android these are mapped onto the real
 * screenshot by {@link ScreenMapping}; the algorithm itself never sees device pixels.
 */
public final class OriginalConstants {
    private OriginalConstants() {}

    /** Size of the screen the original program was written for ({@code new Rectangle(1920,1080)}). */
    public static final int REF_WIDTH = 1920;
    public static final int REF_HEIGHT = 1080;
    public static final int REF_CENTER_X = REF_WIDTH / 2;

    /** Player side, same encoding as the original {@code state} variable. */
    public static final int SIDE_LEFT = 0;
    public static final int SIDE_RIGHT = 1;

    /** Columns probed for branches: x=920 (left side), x=994 (right side). */
    public static final int LEFT_COLUMN_X = 920;
    public static final int RIGHT_COLUMN_X = 994;

    /**
     * Danger scan: {@code for (i = -40; i < 0; i++) isWood(pixel(x, 623 + i))}
     * i.e. y = 583 .. 622 inclusive.
     */
    public static final int DANGER_BASE_Y = 623;
    public static final int DANGER_FROM = -40;
    public static final int DANGER_TO_EXCLUSIVE = 0;

    /**
     * "Fast" scan: {@code for (i = -50; i < 100; i++) isWood(pixel(x, 486 + i))}
     * i.e. y = 436 .. 585 inclusive.
     */
    public static final int FAST_BASE_Y = 486;
    public static final int FAST_FROM = -50;
    public static final int FAST_TO_EXCLUSIVE = 100;

    /** "Game is running" marker pixel {@code getPixelColor(1000, 133)} and its expected colour. */
    public static final int VALID_X = 1000;
    public static final int VALID_Y = 133;
    public static final int VALID_R = 44;
    public static final int VALID_G = 55;
    public static final int VALID_B = 64;

    /** Branch ("wood") colour: {@code isWood} -> RGB(163, 90, 47). */
    public static final int WOOD_R = 163;
    public static final int WOOD_G = 90;
    public static final int WOOD_B = 47;

    /** A side switch is only allowed if the last switch to the target side was > 250 ms ago. */
    public static final long SWITCH_HYSTERESIS_MS = 250;

    /** Minimum time between key presses: 130 ms normally, 120 ms when {@code fast == 1}. */
    public static final long PERIOD_NORMAL_MS = 130;
    public static final long PERIOD_FAST_MS = 120;

    /** The original held the arrow key for 20 ms ({@code TimeUnit.MILLISECONDS.sleep(20)}). */
    public static final int KEY_HOLD_MS = 20;
}
