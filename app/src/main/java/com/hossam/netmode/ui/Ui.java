package com.hossam.netmode.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small builders for the in-code 0.3 UI: rounded surfaces, type roles, rhythm. */
public final class Ui {

    private Ui() {
    }

    public static int dp(Context context, float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                context.getResources().getDisplayMetrics()));
    }

    public static GradientDrawable fill(int color, Context context, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(context, radiusDp));
        return d;
    }

    public static GradientDrawable outline(int fillColor, int strokeColor, Context context,
                                           float radiusDp, float strokeDp) {
        GradientDrawable d = fill(fillColor, context, radiusDp);
        d.setStroke(dp(context, strokeDp), strokeColor);
        return d;
    }

    public static Drawable pressable(Drawable content, int rippleColor) {
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, null);
    }

    public static TextView text(Context context, CharSequence value, float sp, int color, boolean bold) {
        TextView t = new TextView(context);
        t.setText(value);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setLineSpacing(0f, 1.15f);
        t.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif",
                bold ? Typeface.BOLD : Typeface.NORMAL));
        return t;
    }

    public static LinearLayout column(Context context) {
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    public static LinearLayout row(Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    public static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public static LinearLayout.LayoutParams wrapWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public static View gap(Context context, float dp) {
        View view = new View(context);
        view.setLayoutParams(new LinearLayout.LayoutParams(1, dp(context, dp)));
        return view;
    }

    /** A rounded surface card with consistent inner padding. */
    public static LinearLayout card(Context context, Palette palette) {
        LinearLayout card = column(context);
        card.setBackground(outline(palette.surface, palette.outline, context, 24, 1));
        int p = dp(context, 18);
        card.setPadding(p, p, p, p);
        card.setLayoutParams(matchWrap());
        return card;
    }

    /** A filled button, primary or tonal. */
    public static TextView button(Context context, Palette palette, CharSequence label,
                                  boolean primary, Runnable onClick) {
        TextView b = text(context, label, 15f, primary ? palette.onPrimary : palette.onPrimaryContainer, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(context, 18), dp(context, 14), dp(context, 18), dp(context, 14));
        Drawable base = fill(primary ? palette.primary : palette.primaryContainer, context, 18);
        b.setBackground(pressable(base, primary ? 0x33FFFFFF : 0x221466D6));
        b.setClickable(true);
        b.setFocusable(true);
        b.setOnClickListener(v -> onClick.run());
        b.setLayoutParams(matchWrap());
        return b;
    }

    /** Keeps content clear of the status and navigation bars under enforced edge-to-edge. */
    public static void applyInsets(View view) {
        final int left = view.getPaddingLeft();
        final int top = view.getPaddingTop();
        final int right = view.getPaddingRight();
        final int bottom = view.getPaddingBottom();
        view.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets bars = insets.getInsets(android.view.WindowInsets.Type.systemBars());
            v.setPadding(left, top + bars.top, right, bottom + bars.bottom);
            return insets;
        });
    }

    /** Transparent bars with dark icons in the light theme and light icons in the dark theme. */
    public static void systemBars(android.app.Activity activity, Palette palette) {
        activity.getWindow().setStatusBarColor(0x00000000);
        activity.getWindow().setNavigationBarColor(0x00000000);
        int light = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        activity.getWindow().getInsetsController().setSystemBarsAppearance(palette.dark ? 0 : light, light);
    }

    /** Full-screen content: no grey system action bar above the app's own header. */
    public static void noActionBar(android.app.Activity activity) {
        activity.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
    }

    public static TextView textButton(Context context, Palette palette, CharSequence label, Runnable onClick) {
        TextView b = text(context, label, 14f, palette.primary, true);
        b.setPadding(0, dp(context, 8), 0, dp(context, 8));
        b.setClickable(true);
        b.setFocusable(true);
        b.setOnClickListener(v -> onClick.run());
        return b;
    }
}
