package app.karatekido.bot.platform;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * Entry point of the Android port. It owns the {@link BotEngine} and provides what only an
 * AccessibilityService can: screenshots, tap gestures and foreground-app detection.
 *
 * <p>Privacy: the service reads only the <i>package name</i> of the active window. It never reads
 * view text, never stores screenshots (apart from one optional calibration frame held in memory),
 * and never sends anything over the network (the app does not even declare the INTERNET permission).
 */
public class BotAccessibilityService extends AccessibilityService implements BotEngine.Host {

    private static volatile BotAccessibilityService instance;

    private BotEngine engine;
    private volatile String lastEventPackage;
    private boolean consumedVolumeDown;

    /** @return the connected service, or null if the user has not enabled it. */
    public static BotAccessibilityService getInstance() {
        return instance;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        if (engine == null) {
            engine = new BotEngine(this, this, new BotSettings(this));
        }
        BotLog.i("Accessibility service connected.");
    }

    @Override
    public boolean onUnbind(Intent intent) {
        teardown("Accessibility service was disabled.");
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        teardown("Accessibility service was destroyed.");
        super.onDestroy();
    }

    private void teardown(String reason) {
        if (instance == this) {
            instance = null;
        }
        if (engine != null) {
            engine.shutdown(reason);
            engine = null;
        }
    }

    @Override
    public void onInterrupt() {
        if (engine != null) {
            engine.stop("Interrupted by the system.");
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            return;
        }
        final CharSequence pkg = event.getPackageName();
        if (pkg != null) {
            lastEventPackage = pkg.toString();
        }
    }

    /** Emergency stop: Volume Down stops a running bot (the key press is swallowed while running). */
    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_VOLUME_DOWN) {
            final BotEngine e = engine;
            if (event.getAction() == KeyEvent.ACTION_DOWN && e != null && e.isRunning()) {
                consumedVolumeDown = true;
                e.stop("Stopped with the Volume Down key.");
                return true;
            }
            if (event.getAction() == KeyEvent.ACTION_UP && consumedVolumeDown) {
                consumedVolumeDown = false;
                return true;
            }
        }
        return super.onKeyEvent(event);
    }

    // ---- BotEngine.Host --------------------------------------------------------------------

    @Override
    @SuppressWarnings("deprecation") // recycle() is a no-op from API 33 but still needed on API 30-32
    public String foregroundPackage() {
        String pkg = null;
        AccessibilityNodeInfo root = null;
        try {
            root = getRootInActiveWindow();
            if (root != null && root.getPackageName() != null) {
                pkg = root.getPackageName().toString();
            }
        } catch (RuntimeException ignored) {
            // fall back to the last window-state event below
        } finally {
            if (root != null) {
                root.recycle();
            }
        }
        return pkg != null ? pkg : lastEventPackage;
    }

    @Override
    public String ownPackage() {
        return getPackageName();
    }

    @Override
    public int[] screenSize() {
        final android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        return new int[]{dm.widthPixels, dm.heightPixels};
    }

    // ---- API for the UI ----------------------------------------------------------------------

    public void startBot() {
        if (engine != null) {
            engine.start();
        }
    }

    public void stopBot(String reason) {
        if (engine != null) {
            engine.stop(reason);
        }
    }

    public boolean isBotRunning() {
        return engine != null && engine.isRunning();
    }

    public void tapTest(long delayMs, DebugFrameListener listener) {
        if (engine != null) {
            engine.tapTest(delayMs, listener);
        } else {
            listener.onResult(false, "Service not ready.");
        }
    }

    public void captureDebugFrame(long delayMs, DebugFrameListener listener) {
        if (engine != null) {
            engine.captureDebugFrame(delayMs, listener);
        } else {
            listener.onResult(false, "Service not ready.");
        }
    }
}
