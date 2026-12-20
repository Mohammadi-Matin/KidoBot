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
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;

import app.karatekido.bot.R;
import app.karatekido.bot.platform.BotAccessibilityService;
import app.karatekido.bot.platform.BotLog;
import app.karatekido.bot.platform.BotSettings;
import app.karatekido.bot.platform.BotStatus;
import app.karatekido.bot.platform.CaptureService;
import app.karatekido.bot.platform.FastCapture;
import app.karatekido.bot.platform.TelegramPackages;
import app.karatekido.bot.platform.TraceLog;

/** Start/stop, permission status, live bot state, statistics and log. */
public class MainActivity extends Activity {

    private static final long REFRESH_MS = 400;
    private static final int REQ_CAPTURE = 1001;
    private static final int REQ_NOTIFICATIONS = 7;
    private static final int LOG_LINES_SHOWN = 14;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            render();
            ui.postDelayed(this, REFRESH_MS);
        }
    };

    private BotSettings settings;

    // status card
    private TextView statePill;
    private TextView messageView;
    private TextView hintView;
    private TextView rowService;
    private TextView rowCapture;
    private TextView rowTelegram;
    private TextView rowMarker;
    private TextView rowSide;
    private TextView rowAction;
    private TextView rowPlanner;

    // controls
    private Button startButton;
    private Button stopButton;
    private Button fastButton;
    private Button predictiveButton;

    // statistics card
    private TextView rowRuntime;
    private TextView rowFrames;
    private TextView rowTaps;
    private TextView rowErrors;
    private TextView rowLatency;

    private TextView logView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        settings = new BotSettings(this);

        final LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        buildHeader(col);
        buildStatusCard(col);
        buildControlsCard(col);
        buildToolsCard(col);
        buildStatsCard(col);
        buildLogCard(col);

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_NOTIFICATIONS);
        }

        final ScrollView scroll = new ScrollView(this);
        scroll.addView(col);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        Ui.applySystemBarPadding(scroll, Ui.dp(this, 16));
        setContentView(scroll);
    }

    // ---- layout --------------------------------------------------------------------------

    private void buildHeader(LinearLayout col) {
        col.addView(Ui.text(this, "KarateKidoBot", 28, true));
        col.addView(Ui.muted(this, "Plays Karate Kido inside Telegram. Needs the accessibility service "
                + "(screenshots + taps).", 13), Ui.matchWrap(this, 2));
    }

    private void buildStatusCard(LinearLayout col) {
        final LinearLayout card = Ui.card(this);

        final LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Ui.sectionTitle(this, "Status"),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        statePill = Ui.pill(this);
        head.addView(statePill);
        card.addView(head);

        messageView = Ui.text(this, "", 15, false);
        card.addView(messageView, Ui.matchWrap(this, 10));

        rowService = row(card, "Accessibility", 10);
        rowCapture = row(card, "Capture", 4);
        rowTelegram = row(card, "Telegram", 4);
        rowMarker = row(card, "Game marker", 4);
        rowSide = row(card, "Player side", 4);
        rowAction = row(card, "Last action", 4);
        rowPlanner = row(card, "Planner", 4);

        hintView = Ui.muted(this, "", 13);
        card.addView(hintView, Ui.matchWrap(this, 12));

        col.addView(card, Ui.matchWrap(this, 16));
    }

    private void buildControlsCard(LinearLayout col) {
        final LinearLayout card = Ui.card(this);
        card.addView(Ui.sectionTitle(this, "Controls"));

        startButton = Ui.primaryButton(this, "Start bot", v -> onStartClicked());
        stopButton = Ui.button(this, "Stop bot", v -> {
            final BotAccessibilityService s = BotAccessibilityService.getInstance();
            if (s != null) {
                s.stopBot("Stopped by user.");
            }
        });
        final LinearLayout startStop = new LinearLayout(this);
        startStop.setOrientation(LinearLayout.HORIZONTAL);
        startStop.addView(startButton, Ui.weighted(this, 3));
        startStop.addView(stopButton, Ui.weighted(this, 3));
        card.addView(startStop, Ui.matchWrap(this, 10));

        fastButton = Ui.button(this, "Fast mode", v -> toggleFastMode());
        card.addView(fastButton, Ui.matchWrap(this, 8));

        predictiveButton = Ui.button(this, "Predictive planning",
                v -> settings.setPredictive(!settings.isPredictive()));
        card.addView(predictiveButton, Ui.matchWrap(this, 8));

        col.addView(card, Ui.matchWrap(this, 12));
    }

    private void buildToolsCard(LinearLayout col) {
        final LinearLayout card = Ui.card(this);
        card.addView(Ui.sectionTitle(this, "Setup & tools"));

        card.addView(Ui.button(this, "Calibrate (layout, taps, colours)",
                v -> startActivity(new Intent(this, CalibrationActivity.class))), Ui.matchWrap(this, 10));
        card.addView(Ui.button(this, "Open Telegram", v -> openTelegram()), Ui.matchWrap(this, 8));
        card.addView(Ui.button(this, "Tap test (6 taps in 5 s, bot off)", v -> runTapTest()),
                Ui.matchWrap(this, 8));
        card.addView(Ui.button(this, "Accessibility settings",
                v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))), Ui.matchWrap(this, 8));
        card.addView(Ui.button(this, "App info (\"Allow restricted settings\")",
                v -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName())))), Ui.matchWrap(this, 8));

        final LinearLayout traceRow = new LinearLayout(this);
        traceRow.setOrientation(LinearLayout.HORIZONTAL);
        traceRow.addView(Ui.button(this, "Share trace", v -> shareTrace()), Ui.weighted(this, 3));
        traceRow.addView(Ui.button(this, "Copy trace", v -> copyTrace()), Ui.weighted(this, 3));
        card.addView(traceRow, Ui.matchWrap(this, 8));

        col.addView(card, Ui.matchWrap(this, 12));
    }

    private void buildStatsCard(LinearLayout col) {
        final LinearLayout card = Ui.card(this);
        card.addView(Ui.sectionTitle(this, "Statistics"));
        rowRuntime = row(card, "Run time", 10);
        rowFrames = row(card, "Frames", 4);
        rowTaps = row(card, "Taps", 4);
        rowErrors = row(card, "Errors", 4);
        rowLatency = row(card, "Latency", 4);
        col.addView(card, Ui.matchWrap(this, 12));
    }

    private void buildLogCard(LinearLayout col) {
        final LinearLayout card = Ui.card(this);
        card.addView(Ui.sectionTitle(this, "Log"));
        logView = Ui.text(this, "", 12, false);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setTextColor(Ui.color(this, R.color.ok));
        logView.setBackground(Ui.rounded(this, Ui.color(this, R.color.log_bg), 0, 10));
        final int p = Ui.dp(this, 10);
        logView.setPadding(p, p, p, p);
        card.addView(logView, Ui.matchWrap(this, 10));
        col.addView(card, Ui.matchWrap(this, 12));
    }

    /** One "key  value" line; returns the value view so render() can update it. */
    private TextView row(LinearLayout parent, String key, int topDp) {
        final LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        final TextView k = Ui.muted(this, key, 13);
        line.addView(k, new LinearLayout.LayoutParams(Ui.dp(this, 104), LinearLayout.LayoutParams.WRAP_CONTENT));
        final TextView v = Ui.text(this, "-", 13, false);
        line.addView(v, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        parent.addView(line, Ui.matchWrap(this, topDp));
        return v;
    }

    private void setValue(TextView v, String text, int colorRes) {
        v.setText(text);
        v.setTextColor(Ui.color(this, colorRes));
    }

    // ---- lifecycle -----------------------------------------------------------------------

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

    // ---- actions -------------------------------------------------------------------------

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
        s.tapTest(5000, (ok, message) -> runOnUiThread(
                () -> Toast.makeText(this, message, Toast.LENGTH_LONG).show()));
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

    private void shareTrace() {
        final Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, "KarateKidoBot trace")
                .putExtra(Intent.EXTRA_TEXT, TraceLog.text());
        startActivity(Intent.createChooser(send, "Share trace"));
    }

    private void copyTrace() {
        final ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("KarateKidoBot trace", TraceLog.text()));
        Toast.makeText(this, "Trace copied.", Toast.LENGTH_SHORT).show();
    }

    // ---- rendering -----------------------------------------------------------------------

    private static String sideName(int side) {
        return side == 0 ? "LEFT" : side == 1 ? "RIGHT" : "-";
    }

    private static int stateColor(BotStatus.State state) {
        switch (state) {
            case PLAYING:
                return R.color.ok;
            case WAITING_FOR_TELEGRAM:
            case WAITING_FOR_GAME:
                return R.color.warn;
            default:
                return R.color.text_muted;
        }
    }

    private void render() {
        final BotStatus s = BotStatus.get();
        final boolean serviceUp = BotAccessibilityService.getInstance() != null;
        final boolean fast = FastCapture.get() != null;

        Ui.setPill(statePill, s.state.label, stateColor(s.state));
        messageView.setText(s.message);

        setValue(rowService, serviceUp ? "Enabled" : "NOT enabled", serviceUp ? R.color.ok : R.color.bad);
        setValue(rowCapture, fast ? "Fast (screen capture, 30-60 fps)" : "Slow (screenshots, ~3 per second)",
                R.color.text);
        setValue(rowTelegram, (s.telegramForeground ? "In foreground" : "Not in foreground")
                + "  (" + s.foregroundPackage + ")", s.telegramForeground ? R.color.ok : R.color.text);
        if (s.markerRgb < 0) {
            setValue(rowMarker, "-", R.color.text);
        } else {
            setValue(rowMarker, String.format(Locale.US, "%s  now rgb(%d,%d,%d), needs rgb(%d,%d,%d)",
                    s.gameDetected ? "Detected" : "Not detected",
                    (s.markerRgb >> 16) & 255, (s.markerRgb >> 8) & 255, s.markerRgb & 255,
                    (s.markerExpectedRgb >> 16) & 255, (s.markerExpectedRgb >> 8) & 255,
                    s.markerExpectedRgb & 255), s.gameDetected ? R.color.ok : R.color.warn);
        }
        setValue(rowSide, sideName(s.side) + (s.dangerSeen ? "   (danger seen)" : ""), R.color.text);
        setValue(rowAction, s.lastAction, R.color.text);
        setValue(rowPlanner, s.plan, R.color.text);

        if (!serviceUp) {
            hintView.setText("The service is off. Open Accessibility settings and enable \"KarateKidoBot\". "
                    + "On Android 13+ allow restricted settings first: App info, three-dot menu, "
                    + "\"Allow restricted settings\".");
        } else if (s.isRunning()) {
            hintView.setText("Running. Press Volume Down at any time to stop.");
        } else {
            hintView.setText("Ready. Calibrate once, then press Start bot and open the game in Telegram.");
        }

        fastButton.setText(fast ? "Fast mode: ON (tap to turn off)" : "Fast mode: OFF (tap to turn on)");
        fastButton.setEnabled(!s.isRunning());
        predictiveButton.setText(settings.isPredictive() ? "Predictive planning: ON (tap to turn off)"
                : "Predictive planning: OFF (tap to turn on)");
        predictiveButton.setEnabled(!s.isRunning());
        startButton.setEnabled(!s.isRunning());
        stopButton.setEnabled(s.isRunning());

        final long sec = s.runtimeMs / 1000;
        rowRuntime.setText(String.format(Locale.US, "%d:%02d", sec / 60, sec % 60));
        rowFrames.setText(String.format(Locale.US, "%d analysed  (%.1f per second)", s.frames, s.framesPerSecond));
        rowTaps.setText(String.format(Locale.US, "%d left, %d right  (%d side switches)",
                s.leftTaps, s.rightTaps, s.sideSwitches));
        rowErrors.setText(String.format(Locale.US, "%d screenshot errors (%d back-offs), %d tap failures",
                s.frameErrors, s.backoffs, s.tapFailures));
        rowLatency.setText(String.format(Locale.US, "screenshot %.0f ms (spacing %d ms), analysis %.1f ms",
                s.avgScreenshotMs, s.captureIntervalMs, s.avgAnalysisMs));

        final List<String> lines = BotLog.snapshot();
        final StringBuilder sb = new StringBuilder();
        for (int i = Math.max(0, lines.size() - LOG_LINES_SHOWN); i < lines.size(); i++) {
            sb.append(lines.get(i)).append('\n');
        }
        logView.setText(sb.length() == 0 ? "(empty)" : sb.toString().trim());
    }
}
