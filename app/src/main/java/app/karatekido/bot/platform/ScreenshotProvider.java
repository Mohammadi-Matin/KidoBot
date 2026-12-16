package app.karatekido.bot.platform;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Bitmap;
import android.hardware.HardwareBuffer;
import android.os.SystemClock;
import android.view.Display;

import java.util.concurrent.Executor;

/**
 * Screenshot acquisition via {@link AccessibilityService#takeScreenshot} (API 30+, no root,
 * no MediaProjection). The hardware-backed result is copied to a CPU bitmap so pixels can be read.
 * Callbacks arrive on the supplied executor (never the main thread when a worker executor is used).
 */
final class ScreenshotProvider {

    /** Local error codes (system codes are small positive ints). */
    static final int ERROR_WRAP_FAILED = -1;
    static final int ERROR_EXCEPTION = -2;
    static final int ERROR_TIMEOUT = -3;

    interface Callback {
        /** Ownership of {@code bitmap} passes to the callee, which must recycle it. */
        void onFrame(Bitmap bitmap, long latencyMs);

        void onError(int code);
    }

    private final AccessibilityService service;

    ScreenshotProvider(AccessibilityService service) {
        this.service = service;
    }

    static boolean isIntervalTooShort(int code) {
        return code == AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT;
    }

    static String describeError(int code) {
        switch (code) {
            case AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERNAL_ERROR:
                return "internal error";
            case AccessibilityService.ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS:
                return "no accessibility access (is canTakeScreenshot enabled?)";
            case AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT:
                return "requested too soon (rate limit)";
            case AccessibilityService.ERROR_TAKE_SCREENSHOT_INVALID_DISPLAY:
                return "invalid display";
            case ERROR_WRAP_FAILED:
                return "could not read screenshot buffer";
            case ERROR_EXCEPTION:
                return "exception while requesting screenshot";
            case ERROR_TIMEOUT:
                return "no answer from system (timeout)";
            default:
                return "code " + code;
        }
    }

    void capture(Executor executor, final Callback callback) {
        final long t0 = SystemClock.uptimeMillis();
        try {
            service.takeScreenshot(Display.DEFAULT_DISPLAY, executor,
                    new AccessibilityService.TakeScreenshotCallback() {
                        @Override
                        public void onSuccess(AccessibilityService.ScreenshotResult result) {
                            final HardwareBuffer buffer = result.getHardwareBuffer();
                            Bitmap hardware = null;
                            Bitmap software = null;
                            try {
                                hardware = Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace());
                                if (hardware != null) {
                                    software = hardware.copy(Bitmap.Config.ARGB_8888, false);
                                }
                            } catch (RuntimeException e) {
                                BotLog.e("Screenshot conversion failed", e);
                            } finally {
                                if (hardware != null) {
                                    hardware.recycle();
                                }
                                buffer.close();
                            }
                            if (software == null) {
                                callback.onError(ERROR_WRAP_FAILED);
                            } else {
                                callback.onFrame(software, SystemClock.uptimeMillis() - t0);
                            }
                        }

                        @Override
                        public void onFailure(int errorCode) {
                            callback.onError(errorCode);
                        }
                    });
        } catch (RuntimeException e) {
            BotLog.e("takeScreenshot threw", e);
            executor.execute(new Runnable() {
                @Override
                public void run() {
                    callback.onError(ERROR_EXCEPTION);
                }
            });
        }
    }
}
