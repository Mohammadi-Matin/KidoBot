package app.karatekido.bot.core;

/**
 * Adaptive screenshot pacing.
 *
 * <p>{@code AccessibilityService.takeScreenshot()} is rate limited by the platform (about one
 * request per 333 ms; faster requests fail with ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT).
 * We start slightly above that limit, back off further when the system still rejects a request,
 * creep back down after successes, and give up after too many consecutive failures.
 */
public final class CaptureBackoff {
    public static final long MIN_INTERVAL_MS = 340;
    public static final long MAX_INTERVAL_MS = 1000;
    public static final long STEP_UP_MS = 40;
    public static final long STEP_DOWN_MS = 5;
    public static final int MAX_CONSECUTIVE_ERRORS = 20;

    private long intervalMs = MIN_INTERVAL_MS;
    private int consecutiveErrors = 0;

    public void reset() {
        intervalMs = MIN_INTERVAL_MS;
        consecutiveErrors = 0;
    }

    /** Minimum spacing between two screenshot requests. */
    public long intervalMs() {
        return intervalMs;
    }

    public int consecutiveErrors() {
        return consecutiveErrors;
    }

    public void onSuccess() {
        consecutiveErrors = 0;
        intervalMs = Math.max(MIN_INTERVAL_MS, intervalMs - STEP_DOWN_MS);
    }

    /** The system said "too soon": widen the spacing. */
    public void onIntervalTooShort() {
        consecutiveErrors++;
        intervalMs = Math.min(MAX_INTERVAL_MS, intervalMs + STEP_UP_MS);
    }

    /** Any other failure: keep spacing, count it. */
    public void onOtherError() {
        consecutiveErrors++;
    }

    /** Extra wait before retrying after an error: 150, 300, 600, 1200, then 2000 ms. */
    public long retryDelayMs() {
        if (consecutiveErrors <= 0) {
            return 0;
        }
        final int shift = Math.min(consecutiveErrors - 1, 4);
        return Math.min(2000, 150L << shift);
    }

    public boolean shouldGiveUp() {
        return consecutiveErrors >= MAX_CONSECUTIVE_ERRORS;
    }
}
