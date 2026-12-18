package app.karatekido.bot.ui;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.projection.MediaProjectionConfig;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;

import app.karatekido.bot.platform.BotAccessibilityService;
import app.karatekido.bot.platform.BotLog;
import app.karatekido.bot.platform.BotStatus;
import app.karatekido.bot.platform.CaptureService;
import app.karatekido.bot.platform.FastCapture;
import app.karatekido.bot.platform.TraceLog;
import app.karatekido.bot.platform.DebugFrameListener;
import app.karatekido.bot.platform.TelegramPackages;

/** Start/stop, permission status, live bot state, statistics and log. */
public class MainActivity extends Activity {

    private static final long REFRESH_MS = 400;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private TextView statusView;
    private TextView statsView;
    private TextView logView;
    private TextView hintView;
    private Button startButton;
    private Button stopButton;
    private Button fastButton;
    private Button predictiveButton;
    private static final int REQ_CAPTURE = 1001;

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            render();
            ui.postDelayed(this, REFRESH_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final int pad = Ui.dp(this, 16);

        final LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        col.addView(Ui.text(this, "KarateKidoBot", 24, true));
        col.addView(Ui.text(this, "Plays Karate Kido inside Telegram using the original KarateKidoBot "
                + "algorithm. Needs the accessibility service (screenshots + taps).", 13, false),
                Ui.matchWrap(this, 4));

        statusView = Ui.text(this, "", 15, false);
        col.addView(statusView, Ui.matchWrap(this, 16));

        hintView = Ui.text(this, "", 13, false);
        col.addView(hintView, Ui.matchWrap(this, 8));

        startButton = Ui.button(this, "Start Bot", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onStartClicked();
            }
        });
        stopButton = Ui.button(this, "Stop Bot", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final BotAccessibilityService s = BotAccessibilityService.getInstance();
                if (s != null) {
                    s.stopBot("Stopped by user.");
                }
            }
        });
        final LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        final LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        row.addView(startButton, half);
        row.addView(stopButton, half);
        col.addView(row, Ui.matchWrap(this, 8));

        fastButton = Ui.button(this, "Fast mode", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleFastMode();
            }
        });
        col.addView(fastButton, Ui.matchWrap(this, 0));
        predictiveButton = Ui.button(this, "Predictive planning", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final app.karatekido.bot.platform.BotSettings st =
                        new app.karatekido.bot.platform.BotSettings(MainActivity.this);
                st.setPredictive(!st.isPredictive());
            }
        });
        col.addView(predictiveButton, Ui.matchWrap(this, 0));
        col.addView(Ui.button(this, "Open Telegram", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openTelegram();
            }
        }), Ui.matchWrap(this, 0));
        col.addView(Ui.button(this, "Tap test (6 taps in 5 s, bot off)", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                runTapTest();
            }
        }), Ui.matchWrap(this, 0));
        col.addView(Ui.button(this, "Calibrate (layout, taps, colours)", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, CalibrationActivity.class));
            }
        }), Ui.matchWrap(this, 0));
        col.addView(Ui.button(this, "Accessibility settings", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            }
        }), Ui.matchWrap(this, 0));
        col.addView(Ui.button(this, "App info (\"Allow restricted settings\")", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName())));
            }
        }), Ui.matchWrap(this, 0));

        final LinearLayout traceRow = new LinearLayout(this);
        traceRow.setOrientation(LinearLayout.HORIZONTAL);
        traceRow.addView(Ui.button(this, "Share trace", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, "KarateKidoBot trace")
                        .putExtra(Intent.EXTRA_TEXT, TraceLog.text());
                startActivity(Intent.createChooser(send, "Share trace"));
            }
        }), half);
        traceRow.addView(Ui.button(this, "Copy trace", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("KarateKidoBot trace", TraceLog.text()));
                Toast.makeText(MainActivity.this, "Trace copied.", Toast.LENGTH_SHORT).show();
            }
        }), half);
        col.addView(traceRow, Ui.matchWrap(this, 0));

        col.addView(Ui.text(this, "Statistics", 16, true), Ui.matchWrap(this, 16));
        statsView = Ui.text(this, "", 14, false);
        col.addView(statsView, Ui.matchWrap(this, 4));

        col.addView(Ui.text(this, "Log", 16, true), Ui.matchWrap(this, 16));
        logView = Ui.text(this, "", 12, false);
        logView.setTypeface(android.graphics.Typeface.MONOSPACE);
        col.addView(logView, Ui.matchWrap(this, 4));

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 7);
        }

        final ScrollView scroll = new ScrollView(this);
        scroll.addView(col);
        scroll.setFillViewport(true);
        Ui.applySystemBarPadding(scroll, pad);
        scroll.setClipToPadding(false);
        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        ui.post(refresh);
    }

    @Override
    protected void onPause() {
        ui.removeCallbacks(refresh);
        super.onPause();
    }

    private void onStartClicked() {
        final BotAccessibilityService s = BotAccessibilityService.getInstance();
        if (s == null) {
            Toast.makeText(this, "Enable the KarateKidoBot accessibility service first.",
                    Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            return;
        }
        s.startBot();
        Toast.makeText(this, "Bot armed. Switch to Telegram and open the game.", Toast.LENGTH_LONG).show();
    }

    /** Fast mode = MediaProjection screen capture (30-60 fps) instead of ~3 screenshots per second. */
    private void toggleFastMode() {
        if (FastCapture.get() != null) {
            startService(new Intent(this, CaptureService.class).setAction(CaptureService.ACTION_STOP));
            return;
        }
        final MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        final Intent ask = Build.VERSION.SDK_INT >= 34
                ? mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
                : mpm.createScreenCaptureIntent();
        startActivityForResult(ask, REQ_CAPTURE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_CAPTURE) {
            return;
        }
        if (resultCode == RESULT_OK && data != null) {
            startForegroundService(new Intent(this, CaptureService.class)
                    .putExtra(CaptureService.EXTRA_CODE, resultCode)
                    .putExtra(CaptureService.EXTRA_DATA, data));
        } else {
            Toast.makeText(this, "Screen capture permission was denied - staying in slow mode.",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void runTapTest() {
        final BotAccessibilityService s = BotAccessibilityService.getInstance();
        if (s == null) {
            Toast.makeText(this, "Enable the accessibility service first.", Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(this, "Open the game in Telegram now. 6 taps start in 5 s.", Toast.LENGTH_LONG).show();
        s.tapTest(5000, new DebugFrameListener() {
            @Override
            public void onResult(final boolean ok, final String message) {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    private void openTelegram() {
        final PackageManager pm = getPackageManager();
        for (String pkg : TelegramPackages.PACKAGES) {
            final Intent i = pm.getLaunchIntentForPackage(pkg);
            if (i != null) {
                startActivity(i);
                return;
            }
        }
        Toast.makeText(this, "No supported Telegram app found.", Toast.LENGTH_LONG).show();
    }

    private static String sideName(int side) {
        return side == 0 ? "LEFT" : side == 1 ? "RIGHT" : "-";
    }

    private static String yesNo(boolean b) {
        return b ? "yes" : "no";
    }

    private void render() {
        final BotStatus s = BotStatus.get();
        final boolean serviceUp = BotAccessibilityService.getInstance() != null;

        statusView.setText(String.format(Locale.US,
                "Accessibility service: %s\n"
                        + "Capture mode: %s\n"
                        + "Screenshot API: Android %s (API %d) - %s\n"
                        + "Telegram in foreground: %s   (app seen: %s)\n"
                        + "Bot state: %s\n"
                        + "Game marker detected: %s\n"
                        + "Player side (bot state): %s   Danger seen: %s\n"
                        + "Last action: %s\n"
                        + "Planner: %s\n"
                        + "Message: %s",
                serviceUp ? "ENABLED" : "NOT ENABLED",
                FastCapture.get() != null ? "FAST (screen capture, 30-60 fps)" : "slow (screenshots, ~3 per second)",
                Build.VERSION.RELEASE, Build.VERSION.SDK_INT, "supported",
                yesNo(s.telegramForeground), s.foregroundPackage,
                s.state.label,
                yesNo(s.gameDetected) + (s.markerRgb < 0 ? "" : String.format(Locale.US,
                        "  (marker now rgb(%d,%d,%d), needs rgb(%d,%d,%d))",
                        (s.markerRgb >> 16) & 255, (s.markerRgb >> 8) & 255, s.markerRgb & 255,
                        (s.markerExpectedRgb >> 16) & 255, (s.markerExpectedRgb >> 8) & 255,
                        s.markerExpectedRgb & 255)),
                sideName(s.side), yesNo(s.dangerSeen),
                s.lastAction,
                s.plan,
                s.message));

        if (!serviceUp) {
            hintView.setText("The service is off. Open Accessibility settings and enable \"KarateKidoBot\". "
                    + "On Android 13+ you must first allow restricted settings: App info, then the "
                    + "three-dot menu, then \"Allow restricted settings\".");
        } else if (s.isRunning()) {
            hintView.setText("Running. Press Volume Down at any time to stop.");
        } else {
            hintView.setText("Ready. Calibrate once, then press Start Bot and open the game in Telegram.");
        }

        final boolean fast = FastCapture.get() != null;
        fastButton.setText(fast ? "Fast mode: ON (tap to turn off)" : "Fast mode: OFF (tap to turn on)");
        fastButton.setEnabled(!s.isRunning());
        final boolean predictive = new app.karatekido.bot.platform.BotSettings(this).isPredictive();
        predictiveButton.setText(predictive ? "Predictive planning: ON (tap to turn off)"
                : "Predictive planning: OFF (tap to turn on)");
        predictiveButton.setEnabled(!s.isRunning());
        startButton.setEnabled(!s.isRunning());
        stopButton.setEnabled(s.isRunning());

        final long sec = s.runtimeMs / 1000;
        statsView.setText(String.format(Locale.US,
                "Run time: %d:%02d\n"
                        + "Frames analysed: %d   (%.1f per second)\n"
                        + "Screenshot errors: %d   (rate-limit back-offs: %d)\n"
                        + "Screenshot spacing: %d ms\n"
                        + "Avg screenshot latency: %.0f ms   Avg analysis: %.1f ms\n"
                        + "Taps: %d left, %d right   Side switches: %d\n"
                        + "Tap failures: %d",
                sec / 60, sec % 60,
                s.frames, s.framesPerSecond,
                s.frameErrors, s.backoffs,
                s.captureIntervalMs,
                s.avgScreenshotMs, s.avgAnalysisMs,
                s.leftTaps, s.rightTaps, s.sideSwitches,
                s.tapFailures));

        final List<String> lines = BotLog.snapshot();
        final StringBuilder sb = new StringBuilder();
        final int from = Math.max(0, lines.size() - 14);
        for (int i = from; i < lines.size(); i++) {
            sb.append(lines.get(i)).append('\n');
        }
        logView.setText(sb.length() == 0 ? "(empty)" : sb.toString().trim());
    }
}
