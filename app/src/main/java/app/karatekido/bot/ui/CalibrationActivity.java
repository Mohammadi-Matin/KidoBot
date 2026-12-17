package app.karatekido.bot.ui;

import static app.karatekido.bot.core.OriginalConstants.*;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

import app.karatekido.bot.core.KarateKidoLogic;
import app.karatekido.bot.core.ScreenMapping;
import app.karatekido.bot.platform.BitmapPixelSource;
import app.karatekido.bot.platform.BotAccessibilityService;
import app.karatekido.bot.platform.BotSettings;
import app.karatekido.bot.platform.BotStatus;
import app.karatekido.bot.platform.DebugFrameListener;
import app.karatekido.bot.platform.DebugFrameStore;

/**
 * The original program's pixel coordinates belong to the author's 1920x1080 desktop layout. This
 * screen shows the probe points drawn over a real screenshot of the game so the mapping (scale and
 * offsets), tap positions and colour tolerance can be tuned for this phone.
 */
public class CalibrationActivity extends Activity {

    private static final long CAPTURE_DELAY_MS = 8000;

    private BotSettings settings;
    private ImageView preview;
    private TextView statusText;
    private TextView diagText;

    private Bitmap frame;
    private Bitmap canvasBitmap;
    private boolean landscape;
    private boolean loading;

    private Slider sScale;
    private Slider sOffX;
    private Slider sOffY;
    private Slider sTapY;
    private Slider sTapLx;
    private Slider sTapRx;
    private Slider sTol;
    private Slider sTapMs;
    private Slider sSpeed;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** Label + [-] seekbar [+] row. */
    private final class Slider {
        final SeekBar bar;
        final TextView label;
        final String name;
        final String unit;
        final int min;
        final int max;

        Slider(LinearLayout parent, String name, String unit, int min, int max, int initial) {
            this.name = name;
            this.unit = unit;
            this.min = min;
            this.max = max;
            label = Ui.text(CalibrationActivity.this, "", 13, false);
            parent.addView(label, Ui.matchWrap(CalibrationActivity.this, 8));

            final LinearLayout row = new LinearLayout(CalibrationActivity.this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            final int btn = Ui.dp(CalibrationActivity.this, 48);
            row.addView(stepButton("\u2212", -1), new LinearLayout.LayoutParams(btn, btn));
            bar = new SeekBar(CalibrationActivity.this);
            bar.setMax(max - min);
            row.addView(bar, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(stepButton("+", +1), new LinearLayout.LayoutParams(btn, btn));
            parent.addView(row, Ui.matchWrap(CalibrationActivity.this, 0));

            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    updateLabel();
                    if (!loading) {
                        render();
                    }
                }

                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {
                }

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {
                }
            });
            bar.setProgress(initial - min);
            updateLabel();
        }

        private Button stepButton(String text, final int delta) {
            final Button b = new Button(CalibrationActivity.this);
            b.setText(text);
            b.setAllCaps(false);
            b.setPadding(0, 0, 0, 0);
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    set(Math.max(min, Math.min(max, get() + delta)));
                }
            });
            return b;
        }

        int get() {
            return bar.getProgress() + min;
        }

        void set(int value) {
            bar.setProgress(value - min);
            updateLabel();
        }

        void updateLabel() {
            label.setText(String.format(Locale.US, "%s: %d %s", name, get(), unit));
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        settings = new BotSettings(this);

        final LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        root.addView(Ui.text(this, "Calibration", 20, true));

        final LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        final LinearLayout.LayoutParams third = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        buttons.addView(Ui.button(this, "Capture in 8 s", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                capture();
            }
        }), third);
        buttons.addView(Ui.button(this, "Save", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                save();
            }
        }), third);
        buttons.addView(Ui.button(this, "Defaults", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                resetSliders();
            }
        }), third);
        root.addView(buttons, Ui.matchWrap(this, 4));

        statusText = Ui.text(this, "No screenshot yet.", 12, false);
        root.addView(statusText, Ui.matchWrap(this, 2));

        preview = new ImageView(this);
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setBackgroundColor(Color.rgb(30, 30, 30));
        root.addView(preview, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 5f));

        diagText = Ui.text(this, "", 11, false);
        diagText.setTypeface(Typeface.MONOSPACE);
        root.addView(diagText, Ui.matchWrap(this, 2));

        final LinearLayout sliders = new LinearLayout(this);
        sliders.setOrientation(LinearLayout.VERTICAL);
        sliders.addView(Ui.text(this,
                "How to calibrate:\n"
                        + "1. In Telegram open Karate Kido so the tree and the player are visible (before the first chop is fine).\n"
                        + "2. Tap \"Capture in 8 s\", switch to Telegram, wait, then come back here.\n"
                        + "3. Green line = LEFT lane, blue line = RIGHT lane. They must run along the two sides of the tree "
                        + "where branches appear. The thick red part is the danger window and must sit just above the player's head; "
                        + "the thin part above it is the look-ahead window. Yellow dots mark pixels that count as wood.\n"
                        + "4. The magenta ring is the \"game is running\" marker pixel and should read MATCH below the image.\n"
                        + "5. The orange L/R crosses are where the bot taps. Put them on the left and right halves of the game area.\n"
                        + "6. Use the sliders until it fits, then Save. Layout values are stored separately for portrait and landscape.",
                12, false));

        final BotSettings.Layout l = BotSettings.DEFAULT_LAYOUT;
        loading = true;
        sScale = new Slider(sliders, "Layout scale", "% of fit-height", 20, 300, l.scalePercent);
        sOffX = new Slider(sliders, "Layout X offset", "per mille of width", -500, 500, l.offsetXPermille);
        sOffY = new Slider(sliders, "Layout Y offset", "per mille of height", -500, 500, l.offsetYPermille);
        sTapY = new Slider(sliders, "Tap Y", "% of height", 5, 95, BotSettings.DEFAULT_TAP_Y_PERCENT);
        sTapLx = new Slider(sliders, "Left tap X", "% of width", 5, 50, BotSettings.DEFAULT_TAP_LEFT_X_PERCENT);
        sTapRx = new Slider(sliders, "Right tap X", "% of width", 50, 95, BotSettings.DEFAULT_TAP_RIGHT_X_PERCENT);
        sTol = new Slider(sliders, "Colour tolerance (0 = exact like the original)", "per channel", 0, 60,
                BotSettings.DEFAULT_TOLERANCE);
        sTapMs = new Slider(sliders, "Tap duration (original key hold: 20)", "ms", 1, 100,
                BotSettings.DEFAULT_TAP_DURATION_MS);
        sSpeed = new Slider(sliders, "Turbo: tap period (100 = original 120/130 ms, lower = faster; fast mode)",
                "% of original", 50, 100, 100);
        loading = false;

        final ScrollView scroll = new ScrollView(this);
        scroll.addView(sliders);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 4f));

        Ui.applySystemBarPadding(root, Ui.dp(this, 12));
        setContentView(root);

        loadSavedTapValues();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadFrameIfNew();
    }

    private void loadSavedTapValues() {
        loading = true;
        sTapY.set(settings.getTapYPercent());
        sTapLx.set(settings.getTapLeftXPercent());
        sTapRx.set(settings.getTapRightXPercent());
        sTol.set(settings.getTolerance());
        sTapMs.set(settings.getTapDurationMs());
        sSpeed.set(settings.getSpeedPercent());
        final BotSettings.Layout l = settings.getLayout(landscape);
        sScale.set(l.scalePercent);
        sOffX.set(l.offsetXPermille);
        sOffY.set(l.offsetYPermille);
        loading = false;
    }

    private void loadFrameIfNew() {
        final Bitmap f = DebugFrameStore.get();
        if (f == null || f == frame) {
            return;
        }
        frame = f;
        landscape = f.getWidth() > f.getHeight();
        canvasBitmap = Bitmap.createBitmap(f.getWidth(), f.getHeight(), Bitmap.Config.ARGB_8888);
        preview.setImageBitmap(canvasBitmap);
        loadSavedTapValues(); // picks the layout for this frame's orientation
        statusText.setText(String.format(Locale.US, "Screenshot %dx%d (%s). Layout values apply to %s.",
                f.getWidth(), f.getHeight(), landscape ? "landscape" : "portrait",
                landscape ? "landscape" : "portrait"));
        render();
    }

    private void capture() {
        final BotAccessibilityService s = BotAccessibilityService.getInstance();
        if (s == null) {
            Toast.makeText(this, "Enable the accessibility service first.", Toast.LENGTH_LONG).show();
            return;
        }
        if (BotStatus.get().isRunning()) {
            Toast.makeText(this, "Stop the bot first.", Toast.LENGTH_LONG).show();
            return;
        }
        statusText.setText("Capturing in 8 s - switch to Telegram (game visible), then come back here.");
        s.captureDebugFrame(CAPTURE_DELAY_MS, new DebugFrameListener() {
            @Override
            public void onResult(final boolean ok, final String message) {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        statusText.setText(message);
                        if (ok) {
                            loadFrameIfNew();
                        }
                    }
                });
            }
        });
    }

    private void save() {
        settings.setLayout(landscape, new BotSettings.Layout(sScale.get(), sOffX.get(), sOffY.get()));
        settings.setTapGeometry(sTapLx.get(), sTapRx.get(), sTapY.get());
        settings.setTolerance(sTol.get());
        settings.setTapDurationMs(sTapMs.get());
        settings.setSpeedPercent(sSpeed.get());
        Toast.makeText(this, "Saved (" + (landscape ? "landscape" : "portrait") + " layout).",
                Toast.LENGTH_SHORT).show();
    }

    private void resetSliders() {
        loading = true;
        sScale.set(BotSettings.DEFAULT_LAYOUT.scalePercent);
        sOffX.set(BotSettings.DEFAULT_LAYOUT.offsetXPermille);
        sOffY.set(BotSettings.DEFAULT_LAYOUT.offsetYPermille);
        sTapY.set(BotSettings.DEFAULT_TAP_Y_PERCENT);
        sTapLx.set(BotSettings.DEFAULT_TAP_LEFT_X_PERCENT);
        sTapRx.set(BotSettings.DEFAULT_TAP_RIGHT_X_PERCENT);
        sTol.set(BotSettings.DEFAULT_TOLERANCE);
        sTapMs.set(BotSettings.DEFAULT_TAP_DURATION_MS);
        sSpeed.set(100);
        loading = false;
        render();
    }

    /** Draws the original probe geometry, mapped through the current slider values. */
    private void render() {
        if (frame == null || canvasBitmap == null) {
            diagText.setText("Capture a screenshot of the running game to see the probe overlay.");
            return;
        }
        final int w = frame.getWidth();
        final int h = frame.getHeight();
        final ScreenMapping m = new ScreenMapping(w, h, sScale.get(), sOffX.get(), sOffY.get());
        final KarateKidoLogic logic = new KarateKidoLogic(sTol.get());
        final BitmapPixelSource src = new BitmapPixelSource(frame, m);

        final Canvas c = new Canvas(canvasBitmap);
        c.drawBitmap(frame, 0, 0, null);
        final float thin = Math.max(2f, w / 540f);
        final float thick = thin * 2.5f;
        final float dot = thin * 1.4f;

        final StringBuilder d = new StringBuilder();
        d.append(String.format(Locale.US, "px per original px: %.3f\n", m.getScale()));

        final int fastY0 = FAST_BASE_Y + FAST_FROM;
        final int fastY1 = FAST_BASE_Y + FAST_TO_EXCLUSIVE - 1;
        final int dangerY0 = DANGER_BASE_Y + DANGER_FROM;
        final int dangerY1 = DANGER_BASE_Y + DANGER_TO_EXCLUSIVE - 1;

        for (int side = 0; side < 2; side++) {
            final int refX = side == 0 ? LEFT_COLUMN_X : RIGHT_COLUMN_X;
            final int sx = m.mapX(refX);

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(thin);
            paint.setColor(side == 0 ? 0xFF00E676 : 0xFF40C4FF);
            c.drawLine(sx, m.mapY(fastY0), sx, m.mapY(fastY1), paint);
            paint.setStrokeWidth(thick);
            paint.setColor(0xFFFF1744);
            c.drawLine(sx, m.mapY(dangerY0), sx, m.mapY(dangerY1), paint);

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFFFFEB3B);
            boolean woodFast = false;
            boolean woodDanger = false;
            for (int y = fastY0; y <= fastY1; y++) {
                if (logic.isWood(src.getRgb(refX, y))) {
                    woodFast = true;
                    c.drawCircle(sx, m.mapY(y), dot, paint);
                }
            }
            for (int y = dangerY0; y <= dangerY1; y++) {
                if (logic.isWood(src.getRgb(refX, y))) {
                    woodDanger = true;
                    c.drawCircle(sx, m.mapY(y), dot, paint);
                }
            }
            d.append(String.format(Locale.US, "%-5s lane x=%d: danger window %s, look-ahead %s\n",
                    side == 0 ? "LEFT" : "RIGHT", sx,
                    woodDanger ? "WOOD" : "clear", woodFast ? "wood" : "clear"));
        }

        final int mx = m.mapX(VALID_X);
        final int my = m.mapY(VALID_Y);
        final int rgb = src.getScreenRgb(mx, my);
        final boolean match = logic.isGameMarker(rgb);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(thick);
        paint.setColor(0xFFFF00FF);
        c.drawCircle(mx, my, thick * 3f, paint);
        d.append(String.format(Locale.US, "Marker (%d,%d) = rgb(%d,%d,%d) vs rgb(%d,%d,%d): %s",
                mx, my, Color.red(rgb), Color.green(rgb), Color.blue(rgb),
                VALID_R, VALID_G, VALID_B, match ? "MATCH" : "NO MATCH"));

        // Tap targets
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(thick);
        paint.setColor(0xFFFF9100);
        final float ty = sTapY.get() / 100f * h;
        final float arm = thick * 6f;
        final float lx = sTapLx.get() / 100f * w;
        final float rx = sTapRx.get() / 100f * w;
        c.drawLine(lx - arm, ty, lx + arm, ty, paint);
        c.drawLine(lx, ty - arm, lx, ty + arm, paint);
        c.drawLine(rx - arm, ty, rx + arm, ty, paint);
        c.drawLine(rx, ty - arm, rx, ty + arm, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setTextSize(arm * 2f);
        c.drawText("L", lx + arm * 1.2f, ty - arm * 0.5f, paint);
        c.drawText("R", rx + arm * 1.2f, ty - arm * 0.5f, paint);

        diagText.setText(d.toString());
        preview.invalidate();
    }
}
