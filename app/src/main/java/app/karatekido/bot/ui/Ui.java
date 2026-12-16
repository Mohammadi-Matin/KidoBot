package app.karatekido.bot.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Tiny helpers for building the UI in code (no layout XML, no AndroidX). */
final class Ui {
    private Ui() {}

    static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static TextView text(Context c, String s, float sp, boolean bold) {
        final TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        if (bold) {
            t.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return t;
    }

    static Button button(Context c, String label, View.OnClickListener l) {
        final Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    static LinearLayout.LayoutParams matchWrap(Context c, int topDp) {
        final LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(c, topDp);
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
