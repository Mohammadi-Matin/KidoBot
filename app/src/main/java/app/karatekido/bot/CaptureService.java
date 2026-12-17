package app.karatekido.bot.platform;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.view.WindowManager;

/**
 * "Fast mode": screen capture through MediaProjection (foreground service, user consent dialog).
 * It delivers a new frame whenever the screen changes (30-60 fps) instead of the ~3 per second that
 * AccessibilityService.takeScreenshot() allows. Frames are only held in memory and probed at a few
 * hundred pixels; nothing is stored or sent anywhere.
 */
public class CaptureService extends Service {
    public static final String ACTION_STOP = "app.karatekido.bot.STOP_CAPTURE";
    public static final String EXTRA_CODE = "code";
    public static final String EXTRA_DATA = "data";

    private static final String CHANNEL = "capture";
    private static final int NOTIFICATION_ID = 42;

    private HandlerThread thread;
    private Handler handler;
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private FastCapture capture;
    private boolean shuttingDown;
    private int width;
    private int height;
    private int dpi;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    @SuppressWarnings("deprecation")
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            shutdown();
            stopSelf();
            return START_NOT_STICKY;
        }
        if (capture != null) {
            return START_NOT_STICKY; // already running
        }
        // Must go to the foreground BEFORE obtaining the projection.
        startInForeground();
        if (intent == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        final int code = intent.getIntExtra(EXTRA_CODE, 0);
        final Intent data = intent.getParcelableExtra(EXTRA_DATA);
        final MediaProjectionManager mpm =
                (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        try {
            projection = (data == null) ? null : mpm.getMediaProjection(code, data);
        } catch (RuntimeException e) {
            BotLog.e("getMediaProjection failed", e);
            projection = null;
        }
        if (projection == null) {
            BotLog.w("Screen capture permission was not granted.");
            shutdown();
            stopSelf();
            return START_NOT_STICKY;
        }

        thread = new HandlerThread("karate-capture");
        thread.start();
        handler = new Handler(thread.getLooper());
        projection.registerCallback(new MediaProjection.Callback() {
            @Override
            public void onStop() {
                BotLog.i("Screen capture stopped by the system or user.");
                shutdown();
                stopSelf();
            }
        }, handler);

        final Rect bounds = getSystemService(WindowManager.class).getMaximumWindowMetrics().getBounds();
        width = bounds.width();
        height = bounds.height();
        dpi = getResources().getConfiguration().densityDpi;
        capture = new FastCapture(width, height);
        reader = newReader(width, height);
        display = projection.createVirtualDisplay("KarateKidoCapture", width, height, dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.getSurface(), null, handler);
        FastCapture.setActive(capture);
        BotLog.i("Fast capture started (" + width + "x" + height + ").");
        return START_NOT_STICKY;
    }

    private ImageReader newReader(int w, int h) {
        final ImageReader r = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 3);
        r.setOnImageAvailableListener(new ImageReader.OnImageAvailableListener() {
            @Override
            public void onImageAvailable(ImageReader source) {
                try {
                    final Image image = source.acquireLatestImage();
                    if (image != null && capture != null) {
                        capture.offer(image);
                    } else if (image != null) {
                        image.close();
                    }
                } catch (IllegalStateException ignored) {
                    // reader closed or too many images; the next frame will recover
                }
            }
        }, handler);
        return r;
    }

    /** Rotation: re-size the virtual display and swap the reader. */
    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        final Handler h = handler;
        if (h != null) {
            h.post(new Runnable() {
                @Override
                public void run() {
                    resizeIfNeeded();
                }
            });
        }
    }

    private void resizeIfNeeded() {
        if (shuttingDown || display == null) {
            return;
        }
        final Rect b = getSystemService(WindowManager.class).getMaximumWindowMetrics().getBounds();
        if (b.width() == width && b.height() == height) {
            return;
        }
        width = b.width();
        height = b.height();
        dpi = getResources().getConfiguration().densityDpi;
        final ImageReader old = reader;
        reader = newReader(width, height);
        display.resize(width, height, dpi);
        display.setSurface(reader.getSurface());
        capture.clear();
        old.close();
        BotLog.i("Fast capture resized to " + width + "x" + height + ".");
    }

    private void startInForeground() {
        final NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Fast screen capture",
                NotificationManager.IMPORTANCE_LOW));
        final Intent open = getPackageManager().getLaunchIntentForPackage(getPackageName());
        final PendingIntent pi = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE);
        final Notification n = new Notification.Builder(this, CHANNEL)
                .setContentTitle("KarateKidoBot fast mode")
                .setContentText("Screen capture is active. Stop it from the app.")
                .setSmallIcon(android.R.drawable.ic_menu_camera)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
        startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
    }

    private void shutdown() {
        if (shuttingDown) {
            return;
        }
        shuttingDown = true;
        FastCapture.setActive(null);
        if (capture != null) {
            capture.clear();
        }
        if (display != null) {
            display.release();
            display = null;
        }
        if (reader != null) {
            reader.close();
            reader = null;
        }
        if (projection != null) {
            projection.stop();
            projection = null;
        }
        if (thread != null) {
            thread.quitSafely();
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        BotLog.i("Fast capture stopped.");
    }

    @Override
    public void onDestroy() {
        shutdown();
        super.onDestroy();
    }
}
