package app.karatekido.bot.platform;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Bitmap;
import android.media.Image;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;

import java.util.concurrent.Executor;

import app.karatekido.bot.core.CaptureBackoff;
import app.karatekido.bot.core.HybridLogic;
import app.karatekido.bot.core.KarateKidoLogic;
import app.karatekido.bot.core.OriginalConstants;
import app.karatekido.bot.core.ScreenMapping;
import app.karatekido.bot.core.TraceSink;

/**
 * Runs the original algorithm and executes its decisions. Two capture modes, same logic:
 *
 * <ul>
 *   <li><b>Fast mode</b> (MediaProjection, see {@link CaptureService}): every fresh screen frame
 *       (30-60 fps) is fed to the original loop body, taps follow the original 120/130 ms periods.
 *       This reproduces the desktop bot's speed.</li>
 *   <li><b>Slow mode</b> (AccessibilityService screenshots, platform-limited to ~3 per second):
 *       one tap per fresh frame, because tapping without new information could let an unseen
 *       branch reach the player.</li>
 * </ul>
 * Everything runs on a private background thread; the main thread is never blocked.
 */
final class BotEngine {

    /** What the engine needs from the surrounding service. */
    interface Host {
        /** Package name of the app in the foreground, or null if unknown. */
        String foregroundPackage();

        String ownPackage();

        /** Current screen size in pixels {width, height}. */
        int[] screenSize();
    }

    // ---- safety timeouts (platform behaviour, not part of the original algorithm) ----------
    static final long TELEGRAM_WAIT_TIMEOUT_MS = 60_000;
    static final long TELEGRAM_LOST_TIMEOUT_MS = 4_000;
    static final long GAME_DETECT_TIMEOUT_MS = 60_000;
    static final long GAME_LOST_TIMEOUT_MS = 3_000;
    static final long SCREENSHOT_WATCHDOG_MS = 2_500;
    static final long TAP_WATCHDOG_MS = 1_500;
    static final long IDLE_POLL_MS = 300;
    static final long SETTLE_AFTER_TAP_MS = 30;
    static final int MAX_CONSECUTIVE_TAP_FAILURES = 10;
    // fast mode
    static final long FAST_TICK_MS = 5;
    static final long FOREGROUND_CHECK_MS = 250;
    static final long STALE_REEVAL_MS = 60;
    static final long PUBLISH_MS = 100;

    private static final int FG_OK = 0;
    private static final int FG_WAIT = 1;
    private static final int FG_STOPPED = 2;

    private final Host host;
    private final BotSettings settings;
    private final ScreenshotProvider screenshots;
    private final TouchExecutor touch;
    private final HandlerThread thread;
    private final Handler handler;
    private final Executor handlerExecutor;
    private final CaptureBackoff backoff = new CaptureBackoff();

    private volatile boolean running;

    // --- state below is only touched on the handler thread ---
    private HybridLogic logic;
    private BotStatus status = new BotStatus();
    private boolean fastMode;
    private long startedAt;
    private long telegramFirstSeenAt;
    private long lastTelegramSeenAt;
    private long lastValidAt;
    private long nextCaptureAllowedAt;
    private long firstFrameAt;
    private boolean telegramSeen;
    private boolean gameSeen;
    private int requestSeq;
    private int pendingRequest;
    private int tapSeq;
    private int pendingTap;
    private int consecutiveTapFailures;
    private long evaluations;
    private long sumScreenshotMs;
    private long sumAnalysisMs;
    private long lastForegroundCheckAt;
    private boolean lastForegroundOk;
    private long lastEvalAt;
    private long lastPublishAt;
    private Runnable screenshotWatchdog;
    private Runnable tapWatchdog;

    private final Runnable cycleRunnable = new Runnable() {
        @Override
        public void run() {
            cycle();
        }
    };
    private final Runnable requestRunnable = new Runnable() {
        @Override
        public void run() {
            requestFrame();
        }
    };
    private final Runnable fastRunnable = new Runnable() {
        @Override
        public void run() {
            fastCycle();
        }
    };

    BotEngine(AccessibilityService service, Host host, BotSettings settings) {
        this.host = host;
        this.settings = settings;
        this.screenshots = new ScreenshotProvider(service);
        this.touch = new TouchExecutor(service);
        this.thread = new HandlerThread("karate-bot");
        this.thread.start();
        this.handler = new Handler(thread.getLooper());
        this.handlerExecutor = new Executor() {
            @Override
            public void execute(Runnable command) {
                handler.post(command);
            }
        };
    }

    boolean isRunning() {
        return running;
    }

    // ---- public control (thread-safe: everything is posted to the engine thread) -----------

    void start() {
        handler.post(new Runnable() {
            @Override
            public void run() {
                startInternal();
            }
        });
    }

    void stop(final String reason) {
        handler.post(new Runnable() {
            @Override
            public void run() {
                stopInternal(reason);
            }
        });
    }

    void shutdown(final String reason) {
        handler.post(new Runnable() {
            @Override
            public void run() {
                stopInternal(reason);
                thread.quitSafely();
            }
        });
    }

    /** Captures one screenshot (after a delay) for the calibration screen. Only while stopped. */
    void captureDebugFrame(long delayMs, final DebugFrameListener listener) {
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (running) {
                    listener.onResult(false, "Stop the bot first.");
                    return;
                }
                screenshots.capture(handlerExecutor, new ScreenshotProvider.Callback() {
                    @Override
                    public void onFrame(Bitmap bitmap, long latencyMs) {
                        DebugFrameStore.set(bitmap);
                        final String pkg = host.foregroundPackage();
                        String learnedMsg = "";
                        if (pkg != null && !pkg.equals(host.ownPackage())
                                && !pkg.equals("com.android.systemui")
                                && !TelegramPackages.isTelegram(pkg)) {
                            settings.setTargetPackage(pkg);
                            learnedMsg = " Learned target app: " + pkg + ".";
                        }
                        listener.onResult(true, "Captured " + bitmap.getWidth() + "x" + bitmap.getHeight()
                                + " (" + latencyMs + " ms)." + learnedMsg);
                    }

                    @Override
                    public void onError(int code) {
                        listener.onResult(false, "Screenshot failed: " + ScreenshotProvider.describeError(code)
                                + ". Wait a second and try again.");
                    }
                });
            }
        }, delayMs);
    }

    /** Diagnostic: after a delay, sends 6 alternating left/right taps (no algorithm involved). */
    void tapTest(long delayMs, final DebugFrameListener listener) {
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (running) {
                    listener.onResult(false, "Stop the bot first.");
                    return;
                }
                final int[] size = host.screenSize();
                runTapTest(size[0], size[1], 0, 6, listener);
            }
        }, delayMs);
    }

    private void runTapTest(final int w, final int h, final int i, final int total,
                            final DebugFrameListener listener) {
        if (i >= total) {
            listener.onResult(true, "Tap test finished: " + total + " taps sent (left/right alternating).");
            return;
        }
        final boolean left = i % 2 == 0;
        final float x = (left ? settings.getTapLeftXPercent() : settings.getTapRightXPercent()) / 100f * w;
        final float y = settings.getTapYPercent() / 100f * h;
        BotLog.i("Tap test " + (i + 1) + "/" + total + (left ? " LEFT" : " RIGHT")
                + " at " + Math.round(x) + "," + Math.round(y));
        final boolean accepted = touch.tap(x, y, settings.getTapDurationMs(), handler, new TouchExecutor.Result() {
            @Override
            public void onDone(boolean completed) {
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        runTapTest(w, h, i + 1, total, listener);
                    }
                }, 500);
            }
        });
        if (!accepted) {
            listener.onResult(false, "The system rejected the tap gesture.");
        }
    }

    /** Telegram (official clients) or the app learned during calibration. */
    private boolean isTarget(String pkg) {
        if (pkg == null) {
            return false;
        }
        if (TelegramPackages.isTelegram(pkg)) {
            return true;
        }
        final String learned = settings.getTargetPackage();
        return !learned.isEmpty() && learned.equals(pkg);
    }

    // ---- lifecycle -----------------------------------------------------------------------

    private void startInternal() {
        if (running) {
            return;
        }
        handler.removeCallbacksAndMessages(null);
        final long now = SystemClock.uptimeMillis();
        running = true;
        fastMode = FastCapture.get() != null;
        startedAt = now;
        telegramSeen = false;
        gameSeen = false;
        telegramFirstSeenAt = 0;
        lastTelegramSeenAt = 0;
        lastValidAt = 0;
        nextCaptureAllowedAt = 0;
        firstFrameAt = 0;
        pendingRequest = 0;
        pendingTap = 0;
        consecutiveTapFailures = 0;
        evaluations = 0;
        sumScreenshotMs = 0;
        sumAnalysisMs = 0;
        lastForegroundCheckAt = 0;
        lastForegroundOk = false;
        lastEvalAt = 0;
        lastPublishAt = 0;
        backoff.reset();
        logic = new HybridLogic(settings.getTolerance(), settings.isPredictive());
        logic.setPeriodScalePercent(settings.getSpeedPercent());
        logic.reset(now);
        logic.setTraceSink(new TraceSink() {
            @Override
            public void line(String text) {
                TraceLog.add(text);
            }
        });

        TraceLog.clear();
        final BotSettings.Layout lp = settings.getLayout(false);
        final BotSettings.Layout ll = settings.getLayout(true);
        TraceLog.add("START mode=" + (fastMode ? "fast" : "slow") + " predictive=" + settings.isPredictive()
                + " tol=" + settings.getTolerance() + " speed=" + settings.getSpeedPercent() + "%"
                + " tapMs=" + settings.getTapDurationMs() + " taps(L%,R%,Y%)=" + settings.getTapLeftXPercent()
                + "," + settings.getTapRightXPercent() + "," + settings.getTapYPercent()
                + " layoutPortrait(scale%,offX,offY)=" + lp.scalePercent + "," + lp.offsetXPermille + ","
                + lp.offsetYPermille + " layoutLandscape=" + ll.scalePercent + "," + ll.offsetXPermille + ","
                + ll.offsetYPermille + " uptimeMs=" + now);

        status = new BotStatus();
        status.captureIntervalMs = backoff.intervalMs();
        setState(BotStatus.State.WAITING_FOR_TELEGRAM, "Open Telegram and the Karate Kido game.");
        BotLog.i("Bot started in " + (fastMode ? "FAST (screen capture)" : "slow (screenshot)")
                + (settings.isPredictive() ? ", predictive planning" : ", reactive only")
                + " mode, tolerance " + settings.getTolerance() + ", period " + settings.getSpeedPercent() + "%.");
        publish(now);
        handler.post(fastMode ? fastRunnable : cycleRunnable);
    }

    private void stopInternal(String reason) {
        if (!running) {
            return;
        }
        running = false;
        pendingRequest = 0;
        pendingTap = 0;
        handler.removeCallbacksAndMessages(null);
        final long now = SystemClock.uptimeMillis();
        status.runtimeMs = now - startedAt;
        setState(BotStatus.State.STOPPED, reason);
        status.gameDetected = false;
        BotLog.i("Bot stopped: " + reason);
        BotStatus.publish(status.copy());
    }

    // ---- shared pieces -------------------------------------------------------------------

    /** Foreground bookkeeping. FG_WAIT: paused (status already updated). FG_STOPPED: bot stopped. */
    private int checkForeground(long now) {
        final String fgPkg = host.foregroundPackage();
        final boolean telegram = isTarget(fgPkg);
        status.telegramForeground = telegram;
        status.foregroundPackage = fgPkg == null ? "unknown" : fgPkg;

        if (!telegram) {
            status.gameDetected = false;
            if (telegramSeen) {
                if (now - lastTelegramSeenAt > TELEGRAM_LOST_TIMEOUT_MS) {
                    stopInternal("Telegram left the foreground.");
                    return FG_STOPPED;
                }
                setState(BotStatus.State.WAITING_FOR_TELEGRAM, "Telegram is in the background - paused.");
            } else {
                if (now - startedAt > TELEGRAM_WAIT_TIMEOUT_MS) {
                    stopInternal("Telegram was not opened within 60 s.");
                    return FG_STOPPED;
                }
                setState(BotStatus.State.WAITING_FOR_TELEGRAM, "Foreground app \"" + status.foregroundPackage
                        + "\" is not a known Telegram. Open the game in Telegram; if you use a Telegram "
                        + "fork, run Calibrate > Capture while inside it so the app learns its name.");
            }
            publish(now);
            return FG_WAIT;
        }
        if (!telegramSeen) {
            telegramSeen = true;
            telegramFirstSeenAt = now;
            BotLog.i("Telegram detected in the foreground.");
        }
        lastTelegramSeenAt = now;
        return FG_OK;
    }

    /** Status/timeouts from a decision. @return false if the bot stopped. */
    private boolean applyDecision(KarateKidoLogic.Decision d, long now) {
        status.side = d.side;
        status.dangerSeen = d.dangerSeen;
        status.gameDetected = d.valid;
        if (d.switched) {
            status.sideSwitches++;
        }
        if (d.valid) {
            gameSeen = true;
            lastValidAt = now;
            setState(BotStatus.State.PLAYING, "Playing.");
        } else if (gameSeen && now - lastValidAt > GAME_LOST_TIMEOUT_MS) {
            publish(now);
            stopInternal("Game ended or the game screen was lost.");
            return false;
        } else if (!gameSeen && now - telegramFirstSeenAt > GAME_DETECT_TIMEOUT_MS) {
            publish(now);
            stopInternal("Game screen not detected - check the calibration.");
            return false;
        } else {
            setState(BotStatus.State.WAITING_FOR_GAME, gameSeen
                    ? "Game marker lost - holding taps."
                    : "Waiting for the game marker pixel to match.");
        }
        return true;
    }

    private BotSettings.Layout layoutFor(int w, int h) {
        return settings.getLayout(w > h);
    }

    private static int expectedMarkerRgb() {
        return (OriginalConstants.VALID_R << 16) | (OriginalConstants.VALID_G << 8) | OriginalConstants.VALID_B;
    }

    // ---- FAST mode -----------------------------------------------------------------------

    private void fastCycle() {
        if (!running) {
            return;
        }
        final long now = SystemClock.uptimeMillis();

        if (!lastForegroundOk || now - lastForegroundCheckAt >= FOREGROUND_CHECK_MS) {
            lastForegroundCheckAt = now;
            final int fg = checkForeground(now);
            if (fg == FG_STOPPED) {
                return;
            }
            if (fg == FG_WAIT) {
                lastForegroundOk = false;
                handler.postDelayed(fastRunnable, IDLE_POLL_MS);
                return;
            }
            lastForegroundOk = true;
        }

        final FastCapture cap = FastCapture.get();
        if (cap == null) {
            stopInternal("Fast screen capture ended.");
            return;
        }

        KarateKidoLogic.Decision d = null;
        int w = 0;
        int h = 0;
        synchronized (cap.lock) {
            final Image img = cap.image();
            if (img != null) {
                final boolean fresh = cap.takeFresh();
                if (fresh || now - lastEvalAt >= STALE_REEVAL_MS) {
                    w = img.getWidth();
                    h = img.getHeight();
                    final BotSettings.Layout layout = layoutFor(w, h);
                    final ScreenMapping mapping = new ScreenMapping(
                            w, h, layout.scalePercent, layout.offsetXPermille, layout.offsetYPermille);
                    final ImagePixelSource src = new ImagePixelSource(img, mapping);
                    // The unchanged original algorithm runs here, on every fresh frame.
                    d = logic.step(src, now, fresh);
                    status.plan = logic.describe();
                    status.markerRgb = src.getRgb(OriginalConstants.VALID_X, OriginalConstants.VALID_Y);
                    status.markerExpectedRgb = expectedMarkerRgb();
                    lastEvalAt = now;
                    if (fresh) {
                        status.frames++;
                        if (firstFrameAt == 0) {
                            firstFrameAt = now;
                        }
                    }
                }
            }
        }

        if (d != null) {
            final long done = SystemClock.uptimeMillis();
            evaluations++;
            sumAnalysisMs += done - now;
            if (!applyDecision(d, done)) {
                return;
            }
            if (d.action != KarateKidoLogic.Action.NONE) {
                fastTap(d.action, w, h);
            }
            if (done - lastPublishAt >= PUBLISH_MS) {
                lastPublishAt = done;
                publish(done);
            }
        }
        handler.postDelayed(fastRunnable, FAST_TICK_MS);
    }

    /** Fire-and-forget tap: the original period (>=120 ms) guarantees taps never overlap. */
    private void fastTap(KarateKidoLogic.Action action, int w, int h) {
        final boolean left = action == KarateKidoLogic.Action.TAP_LEFT;
        final float x = (left ? settings.getTapLeftXPercent() : settings.getTapRightXPercent()) / 100f * w;
        final float y = settings.getTapYPercent() / 100f * h;
        status.lastAction = left ? "Tap LEFT" : "Tap RIGHT";
        final boolean accepted = touch.tap(x, y, settings.getTapDurationMs(), handler, new TouchExecutor.Result() {
            @Override
            public void onDone(boolean completed) {
                if (!running) {
                    return;
                }
                if (completed) {
                    consecutiveTapFailures = 0;
                    if (left) {
                        status.leftTaps++;
                    } else {
                        status.rightTaps++;
                    }
                } else {
                    registerTapFailure("Tap gesture was cancelled.");
                }
            }
        });
        if (!accepted) {
            registerTapFailure("The system rejected the tap gesture.");
        }
    }

    // ---- SLOW mode (accessibility screenshots) ---------------------------------------------

    private void cycle() {
        if (!running) {
            return;
        }
        final int fg = checkForeground(SystemClock.uptimeMillis());
        if (fg == FG_STOPPED) {
            return;
        }
        if (fg == FG_WAIT) {
            handler.postDelayed(cycleRunnable, IDLE_POLL_MS);
            return;
        }
        requestFrame();
    }

    private void requestFrame() {
        if (!running) {
            return;
        }
        final long now = SystemClock.uptimeMillis();
        final long wait = nextCaptureAllowedAt - now;
        if (wait > 0) {
            handler.removeCallbacks(requestRunnable);
            handler.postDelayed(requestRunnable, wait);
            return;
        }
        final int id = ++requestSeq;
        pendingRequest = id;
        nextCaptureAllowedAt = now + backoff.intervalMs();

        if (screenshotWatchdog != null) {
            handler.removeCallbacks(screenshotWatchdog);
        }
        screenshotWatchdog = new Runnable() {
            @Override
            public void run() {
                handleError(id, ScreenshotProvider.ERROR_TIMEOUT);
            }
        };
        handler.postDelayed(screenshotWatchdog, SCREENSHOT_WATCHDOG_MS);

        screenshots.capture(handlerExecutor, new ScreenshotProvider.Callback() {
            @Override
            public void onFrame(Bitmap bitmap, long latencyMs) {
                handleFrame(id, bitmap, latencyMs);
            }

            @Override
            public void onError(int code) {
                handleError(id, code);
            }
        });
    }

    private void handleError(int id, int code) {
        if (!running || id != pendingRequest) {
            return; // stale or late answer
        }
        pendingRequest = 0;
        if (screenshotWatchdog != null) {
            handler.removeCallbacks(screenshotWatchdog);
        }
        status.frameErrors++;
        if (ScreenshotProvider.isIntervalTooShort(code)) {
            backoff.onIntervalTooShort();
            status.backoffs++;
        } else {
            backoff.onOtherError();
        }
        status.captureIntervalMs = backoff.intervalMs();
        final String desc = ScreenshotProvider.describeError(code);
        BotLog.w("Screenshot failed: " + desc + " - spacing now " + backoff.intervalMs() + " ms.");

        if (backoff.shouldGiveUp()) {
            stopInternal("Screenshots keep failing (" + desc + ").");
            return;
        }
        final long now = SystemClock.uptimeMillis();
        nextCaptureAllowedAt = Math.max(nextCaptureAllowedAt, now + backoff.retryDelayMs());
        publish(now);
        handler.post(cycleRunnable);
    }

    private void handleFrame(int id, Bitmap bitmap, long latencyMs) {
        if (!running || id != pendingRequest) {
            bitmap.recycle();
            return;
        }
        pendingRequest = 0;
        if (screenshotWatchdog != null) {
            handler.removeCallbacks(screenshotWatchdog);
        }
        backoff.onSuccess();
        status.captureIntervalMs = backoff.intervalMs();
        status.frames++;
        sumScreenshotMs += latencyMs;

        // Telegram may have left while the screenshot was in flight: never act on a stale scene.
        if (!isTarget(host.foregroundPackage())) {
            bitmap.recycle();
            status.telegramForeground = false;
            handler.post(cycleRunnable);
            return;
        }

        final long t0 = SystemClock.uptimeMillis();
        if (firstFrameAt == 0) {
            firstFrameAt = t0;
        }
        final int w = bitmap.getWidth();
        final int h = bitmap.getHeight();
        final BotSettings.Layout layout = layoutFor(w, h);
        final ScreenMapping mapping = new ScreenMapping(
                w, h, layout.scalePercent, layout.offsetXPermille, layout.offsetYPermille);

        // The unchanged original algorithm runs here.
        final BitmapPixelSource source = new BitmapPixelSource(bitmap, mapping);
        final KarateKidoLogic.Decision d = logic.step(source, t0, true);
        status.plan = logic.describe();
        status.markerRgb = source.getRgb(OriginalConstants.VALID_X, OriginalConstants.VALID_Y) & 0xFFFFFF;
        status.markerExpectedRgb = expectedMarkerRgb();
        bitmap.recycle();

        final long now = SystemClock.uptimeMillis();
        evaluations++;
        sumAnalysisMs += now - t0;
        if (!applyDecision(d, now)) {
            return;
        }
        if (d.action == KarateKidoLogic.Action.NONE) {
            publish(now);
            handler.post(cycleRunnable);
            return;
        }
        performTap(d.action, w, h, now);
    }

    private void performTap(final KarateKidoLogic.Action action, int w, int h, long now) {
        final boolean left = action == KarateKidoLogic.Action.TAP_LEFT;
        final float x = (left ? settings.getTapLeftXPercent() : settings.getTapRightXPercent()) / 100f * w;
        final float y = settings.getTapYPercent() / 100f * h;
        final int token = ++tapSeq;
        pendingTap = token;
        status.lastAction = left ? "Tap LEFT" : "Tap RIGHT";

        final boolean accepted = touch.tap(x, y, settings.getTapDurationMs(), handler, new TouchExecutor.Result() {
            @Override
            public void onDone(boolean completed) {
                onTapDone(token, left, completed);
            }
        });
        if (!accepted) {
            pendingTap = 0;
            registerTapFailure("The system rejected the tap gesture.");
            if (running) {
                publish(now);
                handler.postDelayed(cycleRunnable, 100);
            }
            return;
        }
        if (tapWatchdog != null) {
            handler.removeCallbacks(tapWatchdog);
        }
        tapWatchdog = new Runnable() {
            @Override
            public void run() {
                onTapDone(token, left, false);
            }
        };
        handler.postDelayed(tapWatchdog, TAP_WATCHDOG_MS);
        publish(now);
    }

    private void onTapDone(int token, boolean left, boolean completed) {
        if (!running || token != pendingTap) {
            return;
        }
        pendingTap = 0;
        if (tapWatchdog != null) {
            handler.removeCallbacks(tapWatchdog);
        }
        if (completed) {
            consecutiveTapFailures = 0;
            if (left) {
                status.leftTaps++;
            } else {
                status.rightTaps++;
            }
        } else {
            registerTapFailure("Tap gesture was cancelled.");
            if (!running) {
                return;
            }
        }
        publish(SystemClock.uptimeMillis());
        handler.postDelayed(cycleRunnable, SETTLE_AFTER_TAP_MS);
    }

    private void registerTapFailure(String why) {
        status.tapFailures++;
        consecutiveTapFailures++;
        BotLog.w(why);
        if (consecutiveTapFailures >= MAX_CONSECUTIVE_TAP_FAILURES) {
            stopInternal("Touch gestures keep failing.");
        }
    }

    // ---- status helpers ------------------------------------------------------------------

    private void setState(BotStatus.State state, String message) {
        if (status.state != state) {
            BotLog.i(state.label + ": " + message);
        }
        status.state = state;
        status.message = message;
    }

    private void publish(long now) {
        if (running) {
            status.runtimeMs = now - startedAt;
        }
        status.avgScreenshotMs = status.frames > 0 ? sumScreenshotMs / (double) status.frames : 0;
        status.avgAnalysisMs = evaluations > 0 ? sumAnalysisMs / (double) evaluations : 0;
        status.framesPerSecond = (firstFrameAt > 0 && now > firstFrameAt)
                ? status.frames * 1000.0 / (now - firstFrameAt) : 0;
        BotStatus.publish(status.copy());
    }
}
