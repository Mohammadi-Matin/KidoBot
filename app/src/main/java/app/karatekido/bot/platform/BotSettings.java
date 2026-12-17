package app.karatekido.bot.platform;

import android.content.Context;
import android.content.SharedPreferences;

/** User-configurable values (calibration + tap geometry/timing), persisted in SharedPreferences. */
public final class BotSettings {

    /** Reference-to-screen layout; stored separately for portrait and landscape. */
    public static final class Layout {
        public final int scalePercent;
        public final int offsetXPermille;
        public final int offsetYPermille;

        public Layout(int scalePercent, int offsetXPermille, int offsetYPermille) {
            this.scalePercent = scalePercent;
            this.offsetXPermille = offsetXPermille;
            this.offsetYPermille = offsetYPermille;
        }
    }

    public static final Layout DEFAULT_LAYOUT = new Layout(100, 0, 0);
    public static final int DEFAULT_TAP_LEFT_X_PERCENT = 25;
    public static final int DEFAULT_TAP_RIGHT_X_PERCENT = 75;
    public static final int DEFAULT_TAP_Y_PERCENT = 70;
    /** Per-channel colour tolerance. 0 reproduces the original's exact match. */
    public static final int DEFAULT_TOLERANCE = 10;
    /** The original held its key for 20 ms. */
    public static final int DEFAULT_TAP_DURATION_MS = 20;

    private static final String PREFS = "karate_kido_bot_settings";
    private final SharedPreferences prefs;

    public BotSettings(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String orient(boolean landscape) {
        return landscape ? "land_" : "port_";
    }

    public Layout getLayout(boolean landscape) {
        final String o = orient(landscape);
        return new Layout(
                prefs.getInt(o + "scale", DEFAULT_LAYOUT.scalePercent),
                prefs.getInt(o + "offx", DEFAULT_LAYOUT.offsetXPermille),
                prefs.getInt(o + "offy", DEFAULT_LAYOUT.offsetYPermille));
    }

    public void setLayout(boolean landscape, Layout l) {
        final String o = orient(landscape);
        prefs.edit()
                .putInt(o + "scale", l.scalePercent)
                .putInt(o + "offx", l.offsetXPermille)
                .putInt(o + "offy", l.offsetYPermille)
                .apply();
    }

    public int getTapLeftXPercent() { return prefs.getInt("tap_left_x", DEFAULT_TAP_LEFT_X_PERCENT); }
    public int getTapRightXPercent() { return prefs.getInt("tap_right_x", DEFAULT_TAP_RIGHT_X_PERCENT); }
    public int getTapYPercent() { return prefs.getInt("tap_y", DEFAULT_TAP_Y_PERCENT); }
    /** Tap period as a percentage of the original 120/130 ms (100 = original, lower = faster). */
    public int getSpeedPercent() { return prefs.getInt("speed", 100); }
    public void setSpeedPercent(int p) { prefs.edit().putInt("speed", p).apply(); }
    /** Look-ahead planning (default on). Off = the original reactive logic only. */
    public boolean isPredictive() { return prefs.getBoolean("predictive", true); }
    public void setPredictive(boolean on) { prefs.edit().putBoolean("predictive", on).apply(); }
    public int getTolerance() { return prefs.getInt("tolerance", DEFAULT_TOLERANCE); }
    public int getTapDurationMs() { return prefs.getInt("tap_ms", DEFAULT_TAP_DURATION_MS); }

    public void setTapGeometry(int leftXPercent, int rightXPercent, int yPercent) {
        prefs.edit()
                .putInt("tap_left_x", leftXPercent)
                .putInt("tap_right_x", rightXPercent)
                .putInt("tap_y", yPercent)
                .apply();
    }

    /** Package of a Telegram fork learned during calibration ("" = none). */
    public String getTargetPackage() { return prefs.getString("target_pkg", ""); }
    public void setTargetPackage(String pkg) { prefs.edit().putString("target_pkg", pkg).apply(); }

    public void setTolerance(int tolerance) { prefs.edit().putInt("tolerance", tolerance).apply(); }
    public void setTapDurationMs(int ms) { prefs.edit().putInt("tap_ms", ms).apply(); }

    public void resetAll() {
        prefs.edit().clear().apply();
    }
}
