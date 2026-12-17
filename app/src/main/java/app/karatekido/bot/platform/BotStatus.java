package app.karatekido.bot.platform;

/**
 * Immutable-by-convention status published by the engine thread and polled by the UI.
 * A fresh instance is published on every change, so readers never see a half-updated state.
 */
public final class BotStatus {

    public enum State {
        IDLE("Idle"),
        WAITING_FOR_TELEGRAM("Waiting for Telegram"),
        WAITING_FOR_GAME("Waiting for game"),
        PLAYING("Playing"),
        STOPPED("Stopped");

        public final String label;

        State(String label) {
            this.label = label;
        }
    }

    public State state = State.IDLE;
    public String message = "Not running.";
    public boolean telegramForeground;
    /** Package name of the app currently in the foreground, as the bot sees it. */
    public String foregroundPackage = "-";
    /** Colour (0xRRGGBB) at the game-marker probe in the last frame, -1 if none yet. */
    public int markerRgb = -1;
    /** Colour the marker pixel must have. */
    public int markerExpectedRgb = -1;
    public boolean gameDetected;
    /** -1 unknown, 0 left, 1 right (the original's {@code state} variable). */
    public int side = -1;
    public boolean dangerSeen;
    public String lastAction = "-";
    /** What the look-ahead planner currently knows (see TreePlanner#describe). */
    public String plan = "-";

    public long runtimeMs;
    public long frames;
    public long frameErrors;
    public long backoffs;
    public long captureIntervalMs;
    public double avgScreenshotMs;
    public double avgAnalysisMs;
    public double framesPerSecond;
    public long leftTaps;
    public long rightTaps;
    public long sideSwitches;
    public long tapFailures;

    public boolean isRunning() {
        return state == State.WAITING_FOR_TELEGRAM
                || state == State.WAITING_FOR_GAME
                || state == State.PLAYING;
    }

    // ---- shared holder -------------------------------------------------------------------

    private static volatile BotStatus current = new BotStatus();

    public static BotStatus get() {
        return current;
    }

    static void publish(BotStatus s) {
        current = s;
    }

    BotStatus copy() {
        final BotStatus c = new BotStatus();
        c.state = state;
        c.message = message;
        c.telegramForeground = telegramForeground;
        c.foregroundPackage = foregroundPackage;
        c.markerRgb = markerRgb;
        c.markerExpectedRgb = markerExpectedRgb;
        c.gameDetected = gameDetected;
        c.side = side;
        c.dangerSeen = dangerSeen;
        c.lastAction = lastAction;
        c.plan = plan;
        c.runtimeMs = runtimeMs;
        c.frames = frames;
        c.frameErrors = frameErrors;
        c.backoffs = backoffs;
        c.captureIntervalMs = captureIntervalMs;
        c.avgScreenshotMs = avgScreenshotMs;
        c.avgAnalysisMs = avgAnalysisMs;
        c.framesPerSecond = framesPerSecond;
        c.leftTaps = leftTaps;
        c.rightTaps = rightTaps;
        c.sideSwitches = sideSwitches;
        c.tapFailures = tapFailures;
        return c;
    }
}
