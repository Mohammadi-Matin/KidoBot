package app.karatekido.bot.platform;

import android.graphics.Bitmap;

/** Holds the last screenshot captured for calibration, handed from the service to the UI. */
public final class DebugFrameStore {
    private static volatile Bitmap frame;

    private DebugFrameStore() {}

    public static Bitmap get() {
        return frame;
    }

    static void set(Bitmap b) {
        frame = b;
    }
}
