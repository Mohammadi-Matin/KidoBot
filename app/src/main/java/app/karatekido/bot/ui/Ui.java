package app.karatekido.bot.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.karatekido.bot.R;

/** Tiny helpers for building the UI in code (no layout XML, no AndroidX): theme, cards, buttons. */
final class Ui {
    private Ui() {}

    static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static int color(Context c, int resId) {
        return c.getColor(resId);
    }

    // ---- drawables -----------------------------------------------------------------------

    static GradientDrawable rounded(Context c, int fill, int stroke, int radiusDp) {
        final GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(c, radiusDp));
        if (stroke != 0) {
            d.setStroke(dp(c, 1), stroke);
        }
        return d;
    }

    private static StateListDrawable buttonBackground(Context c, int normal, int pressed, int disabled) {
        final StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{-android.R.attr.state_enabled}, rounded(c, disabled, 0, 12));
        s.addState(new int[]{android.R.attr.state_pressed}, rounded(c, pressed, 0, 12));
        s.addState(new int[]{}, rounded(c, normal, 0, 12));
        return s;
    }

    // ---- text ----------------------------------------------------------------------------

    static TextView text(Context c, String s, float sp, boolean bold) {
        final TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color(c, R.color.text));
        if (bold) {
            t.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return t;
    }

    static TextView muted(Context c, String s, float sp) {
        final TextView t = text(c, s, sp, false);
        t.setTextColor(color(c, R.color.text_muted));
        return t;
    }

    static TextView sectionTitle(Context c, String s) {
        final TextView t = text(c, s.toUpperCase(java.util.Locale.ROOT), 12, true);
        t.setTextColor(color(c, R.color.accent));
        t.setLetterSpacing(0.08f);
        return t;
    }

    /** A small coloured label ("Playing", "Stopped", ...). Call {@link #setPill} to change it. */
    static TextView pill(Context c) {
        final TextView t = text(c, "", 12, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 12), dp(c, 4), dp(c, 12), dp(c, 4));
        return t;
    }

    static void setPill(TextView pill, String label, int colorRes) {
        final Context c = pill.getContext();
        final int base = color(c, colorRes);
        final int tint = (base & 0x00FFFFFF) | 0x33000000; // ~20 % alpha fill
        pill.setText(label);
        pill.setTextColor(base);
        pill.setBackground(rounded(c, tint, base, 14));
    }

    // ---- containers ----------------------------------------------------------------------

    static LinearLayout card(Context c) {
        final LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        final int p = dp(c, 14);
        l.setPadding(p, p, p, p);
        l.setBackground(rounded(c, color(c, R.color.card), color(c, R.color.card_stroke), 16));
        return l;
    }

    // ---- buttons -------------------------------------------------------------------------

    private static Button baseButton(Context c, String label, View.OnClickListener l) {
        final Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setStateListAnimator(null);
        b.setMinHeight(dp(c, 48));
        b.setOnClickListener(l);
        return b;
    }

    /** Neutral button (default for every secondary action). */
    static Button button(Context c, String label, View.OnClickListener l) {
        final Button b = baseButton(c, label, l);
        b.setBackground(buttonBackground(c, color(c, R.color.button), color(c, R.color.button_pressed),
                color(c, R.color.button_disabled)));
        b.setTextColor(new ColorStateList(
                new int[][]{{-android.R.attr.state_enabled}, {}},
                new int[]{color(c, R.color.text_muted), color(c, R.color.text)}));
        return b;
    }

    /** Filled accent button for the one main action. */
    static Button primaryButton(Context c, String label, View.OnClickListener l) {
        final Button b = baseButton(c, label, l);
        b.setBackground(buttonBackground(c, color(c, R.color.accent), color(c, R.color.accent_pressed),
                color(c, R.color.button_disabled)));
        b.setTextColor(new ColorStateList(
                new int[][]{{-android.R.attr.state_enabled}, {}},
                new int[]{color(c, R.color.text_muted), color(c, R.color.on_accent)}));
        return b;
    }

    // ---- layout params -------------------------------------------------------------------

    static LinearLayout.LayoutParams matchWrap(Context c, int topDp) {
        final LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(c, topDp);
        return p;
    }

    /** Weighted child for horizontal rows, with a small gap between neighbours. */
    static LinearLayout.LayoutParams weighted(Context c, int marginDp) {
        final LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        p.setMargins(dp(c, marginDp), 0, dp(c, marginDp), 0);
        return p;
    }

    /**
     * Targets SDK 35 draws edge-to-edge on Android 15; pad the root so content stays clear of the
     * status bar, navigation bar and display cutout.
     */
    static void applySystemBarPadding(View root, final int basePaddingPx) {
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                final android.graphics.Insets b = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                v.setPadding(basePaddingPx + b.left, basePaddingPx + b.top,
                        basePaddingPx + b.right, basePaddingPx + b.bottom);
                return WindowInsets.CONSUMED;
            }
        });
    }
}
