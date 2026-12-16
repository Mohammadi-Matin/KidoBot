package app.karatekido.bot.platform;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.Handler;

/** Touch execution via {@link AccessibilityService#dispatchGesture} (no root). */
final class TouchExecutor {

    interface Result {
        /** @param completed true if the gesture finished, false if it was cancelled or rejected */
        void onDone(boolean completed);
    }

    private final AccessibilityService service;

    TouchExecutor(AccessibilityService service) {
        this.service = service;
    }

    /**
     * Dispatches a single-finger tap.
     *
     * @return false if the system refused the gesture (callback will not be invoked)
     */
    boolean tap(float x, float y, int durationMs, Handler handler, final Result result) {
        final Path path = new Path();
        path.moveTo(x, y);
        final int duration = Math.max(1, durationMs);
        final GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, duration))
                .build();
        try {
            return service.dispatchGesture(gesture, new AccessibilityService.GestureResultCallback() {
                @Override
                public void onCompleted(GestureDescription gestureDescription) {
                    result.onDone(true);
                }

                @Override
                public void onCancelled(GestureDescription gestureDescription) {
                    result.onDone(false);
                }
            }, handler);
        } catch (RuntimeException e) {
            BotLog.e("dispatchGesture threw", e);
            return false;
        }
    }
}
