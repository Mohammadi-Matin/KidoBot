package app.karatekido.bot.platform;

import android.media.Image;

/**
 * Latest frame delivered by the MediaProjection screen capture (30-60 fps), shared between the
 * capture thread (producer) and the engine thread (consumer). Always hold {@link #lock} while
 * touching the image.
 */
public final class FastCapture {
    private static volatile FastCapture active;

    /** @return the running fast capture, or null when fast mode is off. */
    public static FastCapture get() {
        return active;
    }

    static void setActive(FastCapture c) {
        active = c;
    }

    final Object lock = new Object();
    private Image image;
    private boolean fresh;
    final int width;
    final int height;

    FastCapture(int width, int height) {
        this.width = width;
        this.height = height;
    }

    /** Producer: replaces the current frame (closing the previous one). */
    void offer(Image next) {
        synchronized (lock) {
            final Image old = image;
            image = next;
            fresh = true;
            if (old != null) {
                old.close();
            }
        }
    }

    /** Call with {@link #lock} held. */
    Image image() {
        return image;
    }

    /** Call with {@link #lock} held. Returns true once per newly arrived frame. */
    boolean takeFresh() {
        final boolean f = fresh;
        fresh = false;
        return f;
    }

    void clear() {
        synchronized (lock) {
            if (image != null) {
                image.close();
                image = null;
            }
            fresh = false;
        }
    }
}
