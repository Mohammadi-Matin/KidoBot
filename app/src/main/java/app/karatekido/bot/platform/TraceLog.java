package app.karatekido.bot.platform;

import android.os.Build;

import java.util.ArrayDeque;

/**
 * Compact record of the last ~500 events: every tap (side, mode, what the planner expected,
 * what the danger window saw) and notable planner events. The user shares it from the main screen
 * so a lost game can be analysed from facts. It stays in memory and is only shared on request.
 */
public final class TraceLog {
    private static final int MAX_LINES = 500;
    private static final ArrayDeque<String> LINES = new ArrayDeque<>();

    private TraceLog() {}

    public static synchronized void add(String line) {
        LINES.addLast(line);
        while (LINES.size() > MAX_LINES) {
            LINES.removeFirst();
        }
    }

    public static synchronized void clear() {
        LINES.clear();
    }

    public static synchronized String text() {
        final StringBuilder sb = new StringBuilder();
        sb.append("KarateKidoBot trace | device ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(" | Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT)
                .append(")\n");
        sb.append("T=tap  E=event  [m:ss]=app log.  Tap line: T uptimeMs mode(ORIG|PLAN) #treeIndex side "
                + "sw=switched fast window=what the danger window saw, then planner state\n");
        for (String l : LINES) {
            sb.append(l).append('\n');
        }
        return sb.toString();
    }
}
