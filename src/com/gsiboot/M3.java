package com.gsiboot;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.View;
import android.widget.TextView;

/**
 * Material 3 (Expressive) design tokens for the app: colour roles, type and shapes.
 * On Android 12+ the palette comes from the wallpaper (system_accent / system_neutral tonal ramps), with
 * a baseline purple palette below that. The framework has no Material library, so every component is drawn by hand
 * (see {@link Widgets}).
 */
final class M3 {
    static final String THEME_M3 = "m3", THEME_MIUIX = "miuix";

    final Context ctx;
    final float density;
    final boolean dark;
    /** MIUI/HyperOS-flavoured theme (MiuiX) instead of Material 3 Expressive. */
    final boolean miuix;

    int primary, onPrimary, primaryContainer, onPrimaryContainer;
    int secondaryContainer, onSecondaryContainer, tertiaryContainer, onTertiaryContainer;
    int surface, onSurface, onSurfaceVariant, outline, outlineVariant;
    int error, errorContainer, onErrorContainer;
    /** Surface tones, lowest to highest elevation (primary tinted into the surface, as in M3). */
    int containerLow, container, containerHigh, containerHighest;

    // Tonal ramps: 0, 10, 50, 100, 200, 300, 400, 500, 600, 700, 800, 900, 1000.
    private static final int[] A1 = {
        android.R.color.system_accent1_0, android.R.color.system_accent1_10, android.R.color.system_accent1_50,
        android.R.color.system_accent1_100, android.R.color.system_accent1_200, android.R.color.system_accent1_300,
        android.R.color.system_accent1_400, android.R.color.system_accent1_500, android.R.color.system_accent1_600,
        android.R.color.system_accent1_700, android.R.color.system_accent1_800, android.R.color.system_accent1_900,
        android.R.color.system_accent1_1000};
    private static final int[] A2 = {
        android.R.color.system_accent2_0, android.R.color.system_accent2_10, android.R.color.system_accent2_50,
        android.R.color.system_accent2_100, android.R.color.system_accent2_200, android.R.color.system_accent2_300,
        android.R.color.system_accent2_400, android.R.color.system_accent2_500, android.R.color.system_accent2_600,
        android.R.color.system_accent2_700, android.R.color.system_accent2_800, android.R.color.system_accent2_900,
        android.R.color.system_accent2_1000};
    private static final int[] A3 = {
        android.R.color.system_accent3_0, android.R.color.system_accent3_10, android.R.color.system_accent3_50,
        android.R.color.system_accent3_100, android.R.color.system_accent3_200, android.R.color.system_accent3_300,
        android.R.color.system_accent3_400, android.R.color.system_accent3_500, android.R.color.system_accent3_600,
        android.R.color.system_accent3_700, android.R.color.system_accent3_800, android.R.color.system_accent3_900,
        android.R.color.system_accent3_1000};
    private static final int[] N1 = {
        android.R.color.system_neutral1_0, android.R.color.system_neutral1_10, android.R.color.system_neutral1_50,
        android.R.color.system_neutral1_100, android.R.color.system_neutral1_200, android.R.color.system_neutral1_300,
        android.R.color.system_neutral1_400, android.R.color.system_neutral1_500, android.R.color.system_neutral1_600,
        android.R.color.system_neutral1_700, android.R.color.system_neutral1_800, android.R.color.system_neutral1_900,
        android.R.color.system_neutral1_1000};
    private static final int[] N2 = {
        android.R.color.system_neutral2_0, android.R.color.system_neutral2_10, android.R.color.system_neutral2_50,
        android.R.color.system_neutral2_100, android.R.color.system_neutral2_200, android.R.color.system_neutral2_300,
        android.R.color.system_neutral2_400, android.R.color.system_neutral2_500, android.R.color.system_neutral2_600,
        android.R.color.system_neutral2_700, android.R.color.system_neutral2_800, android.R.color.system_neutral2_900,
        android.R.color.system_neutral2_1000};

    M3(Context c) {
        ctx = c;
        density = c.getResources().getDisplayMetrics().density;
        dark = (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        SharedPreferences prefs = c.getSharedPreferences("gsiboot", Context.MODE_PRIVATE);
        miuix = THEME_MIUIX.equals(prefs.getString("uiTheme", THEME_M3));
        if (miuix) miui();
        else if (Build.VERSION.SDK_INT >= 31) dynamic(); else baseline();
        if (miuix) {
            error = dark ? 0xFFFFB4AB : 0xFFBA1A1A;
            errorContainer = dark ? 0xFF8C1D18 : 0xFFFFDAD6;
            onErrorContainer = dark ? 0xFFFFDAD6 : 0xFF410002;
        } else {
            error = dark ? 0xFFF2B8B5 : 0xFFB3261E;
            errorContainer = dark ? 0xFF8C1D18 : 0xFFF9DEDC;
            onErrorContainer = dark ? 0xFFF9DEDC : 0xFF410E0B;
        }
        containerLow = blend(surface, primary, dark ? 0.05f : 0.04f);
        container = blend(surface, primary, dark ? 0.08f : 0.07f);
        containerHigh = blend(surface, primary, dark ? 0.11f : 0.10f);
        containerHighest = blend(surface, primary, dark ? 0.14f : 0.13f);
    }

    private int t(int[] ramp, int i) { return ctx.getColor(ramp[i]); }

    private void dynamic() {
        if (!dark) {
            primary = t(A1, 8); onPrimary = t(A1, 0); primaryContainer = t(A1, 3); onPrimaryContainer = t(A1, 11);
            secondaryContainer = t(A2, 3); onSecondaryContainer = t(A2, 11);
            tertiaryContainer = t(A3, 3); onTertiaryContainer = t(A3, 11);
            surface = blend(t(N1, 1), t(N1, 2), 0.5f);
            onSurface = t(N1, 11); onSurfaceVariant = t(N2, 9); outline = t(N2, 7); outlineVariant = t(N2, 4);
        } else {
            primary = t(A1, 4); onPrimary = t(A1, 10); primaryContainer = t(A1, 9); onPrimaryContainer = t(A1, 3);
            secondaryContainer = t(A2, 9); onSecondaryContainer = t(A2, 3);
            tertiaryContainer = t(A3, 9); onTertiaryContainer = t(A3, 3);
            surface = blend(t(N1, 11), t(N1, 12), 0.4f);
            onSurface = t(N1, 3); onSurfaceVariant = t(N2, 4); outline = t(N2, 6); outlineVariant = t(N2, 9);
        }
    }

    private void baseline() {
        if (!dark) {
            primary = 0xFF6750A4; onPrimary = 0xFFFFFFFF; primaryContainer = 0xFFEADDFF; onPrimaryContainer = 0xFF21005D;
            secondaryContainer = 0xFFE8DEF8; onSecondaryContainer = 0xFF1D192B;
            tertiaryContainer = 0xFFFFD8E4; onTertiaryContainer = 0xFF31111D;
            surface = 0xFFFEF7FF; onSurface = 0xFF1D1B20; onSurfaceVariant = 0xFF49454F; outline = 0xFF79747E; outlineVariant = 0xFFCAC4D0;
        } else {
            primary = 0xFFD0BCFF; onPrimary = 0xFF381E72; primaryContainer = 0xFF4F378B; onPrimaryContainer = 0xFFEADDFF;
            secondaryContainer = 0xFF4A4458; onSecondaryContainer = 0xFFE8DEF8;
            tertiaryContainer = 0xFF633B48; onTertiaryContainer = 0xFFFFD8E4;
            surface = 0xFF141218; onSurface = 0xFFE6E0E9; onSurfaceVariant = 0xFFCAC4D0; outline = 0xFF938F99; outlineVariant = 0xFF49454F;
        }
    }

    /** HyperOS / MIUI palette: a single blue accent, cool near-white surfaces and flatter containers. */
    private void miui() {
        if (!dark) {
            primary = 0xFF3482FF; onPrimary = 0xFFFFFFFF; primaryContainer = 0xFFEAF1FF; onPrimaryContainer = 0xFF0A2B5E;
            secondaryContainer = 0xFFE9EEF6; onSecondaryContainer = 0xFF1C2733;
            tertiaryContainer = 0xFFFFEAD6; onTertiaryContainer = 0xFF4A2600;
            surface = 0xFFF7F8FA; onSurface = 0xFF1B1D21; onSurfaceVariant = 0xFF6B7280;
            outline = 0xFFC8CDD4; outlineVariant = 0xFFE3E6EA;
        } else {
            primary = 0xFF6EA8FF; onPrimary = 0xFF001B3E; primaryContainer = 0xFF0F3D75; onPrimaryContainer = 0xFFD9E6FF;
            secondaryContainer = 0xFF2A3038; onSecondaryContainer = 0xFFDDE3EA;
            tertiaryContainer = 0xFF5A3A18; onTertiaryContainer = 0xFFFFDDBB;
            surface = 0xFF101215; onSurface = 0xFFE6E8EB; onSurfaceVariant = 0xFFA6ADB6;
            outline = 0xFF5A626C; outlineVariant = 0xFF333941;
        }
    }

    // ------------------------------------------------------------------ helpers

    int dp(float v) { return Math.round(v * density); }

    static int blend(int a, int b, float t) {
        return Color.argb(255,
            Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
            Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
            Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    static int alpha(int color, float a) { return (color & 0x00FFFFFF) | (Math.round(255 * a) << 24); }

    Typeface tf(int weight) {
        if (miuix) return Typeface.create("sans-serif", Math.min(weight, 650));
        return Typeface.create(Typeface.DEFAULT, weight, false);
    }

    GradientDrawable shape(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        float r = miuix ? Math.max(8f, Math.min(radiusDp * 0.58f, 20f)) : radiusDp;
        g.setCornerRadius(dp(r));
        return g;
    }

    GradientDrawable outlined(int fill, int stroke, float radiusDp, float widthDp) {
        GradientDrawable g = shape(fill, radiusDp);
        g.setStroke(Math.max(1, dp(widthDp)), stroke);
        return g;
    }

    TextView text(CharSequence s, float sp, int color, int weight) {
        TextView t = new TextView(ctx);
        t.setText(L.t(s));
        if (L.rtl()) t.setTextDirection(View.TEXT_DIRECTION_RTL);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(tf(weight));
        t.setIncludeFontPadding(false);
        t.setLineSpacing(0, 1.14f);
        return t;
    }

    /** Type scale (M3 Expressive leans on heavy weights for emphasis). */
    TextView display(CharSequence s) { return text(s, miuix ? 34 : 38, onSurface, miuix ? 700 : 800); }
    TextView headline(CharSequence s) { return text(s, miuix ? 22 : 24, onSurface, 700); }
    TextView title(CharSequence s) { return text(s, miuix ? 16 : 17, onSurface, miuix ? 600 : 650); }
    TextView body(CharSequence s) { return text(s, 14, onSurfaceVariant, 400); }
    TextView label(CharSequence s) {
        TextView t = text(s, 12, onSurfaceVariant, 600);
        t.setLetterSpacing(miuix ? 0.02f : 0.06f);
        return t;
    }
}
