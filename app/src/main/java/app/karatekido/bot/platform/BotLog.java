package app.karatekido.bot.platform;

import android.util.Log;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Logcat + a small in-memory ring buffer that the UI shows. */
public final class BotLog {
    private static final String TAG = "KarateKidoBot";
    private static final int MAX_LINES = 40;
    private static final ArrayDeque<String> LINES = new ArrayDeque<>();
    private static final long T0 = System.currentTimeMillis();

    private BotLog() {}

    public static void i(String msg) {
        Log.i(TAG, msg);
        add(msg);
    }

    public static void w(String msg) {
        Log.w(TAG, msg);
        add("! " + msg);
    }

    public static void e(String msg, Throwable t) {
        Log.e(TAG, msg, t);
        add("!! " + msg + (t != null ? " (" + t.getClass().getSimpleName() + ")" : ""));
    }

    private static synchronized void add(String msg) {
        final long s = (System.currentTimeMillis() - T0) / 1000;
        final String stamped = String.format(Locale.US, "[%d:%02d] %s", s / 60, s % 60, msg);
        LINES.addLast(stamped);
        TraceLog.add(stamped);
        while (LINES.size() > MAX_LINES) {
            LINES.removeFirst();
        }
    }

    public static synchronized List<String> snapshot() {
        return new ArrayList<>(LINES);
    }
}
