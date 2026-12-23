package com.hossam.netmode.ui;

import android.content.Context;
import android.content.res.Configuration;

/** Colours for the two themes. Material 3 style roles, picked in code so no resource plumbing is needed. */
public final class Palette {

    public final boolean dark;
    public final int background;
    public final int surface;
    public final int surfaceVariant;
    public final int onSurface;
    public final int onSurfaceVariant;
    public final int outline;
    public final int primary;
    public final int onPrimary;
    public final int primaryContainer;
    public final int onPrimaryContainer;
    public final int success;
    public final int successContainer;
    public final int onSuccessContainer;
    public final int warning;
    public final int warningContainer;
    public final int onWarningContainer;
    public final int error;
    public final int errorContainer;
    public final int onErrorContainer;

    private Palette(boolean dark, int[] c) {
        this.dark = dark;
        this.background = c[0];
        this.surface = c[1];
        this.surfaceVariant = c[2];
        this.onSurface = c[3];
        this.onSurfaceVariant = c[4];
        this.outline = c[5];
        this.primary = c[6];
        this.onPrimary = c[7];
        this.primaryContainer = c[8];
        this.onPrimaryContainer = c[9];
        this.success = c[10];
        this.successContainer = c[11];
        this.onSuccessContainer = c[12];
        this.warning = c[13];
        this.warningContainer = c[14];
        this.onWarningContainer = c[15];
        this.error = c[16];
        this.errorContainer = c[17];
        this.onErrorContainer = c[18];
    }

    public static Palette of(Context context) {
        int mode = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES ? dark() : light();
    }

    public static Palette light() {
        return new Palette(false, new int[]{
                0xFFF4F6FB, 0xFFFFFFFF, 0xFFEBEFF6, 0xFF171A1F, 0xFF5A6371, 0xFFD9E0EA,
                0xFF1466D6, 0xFFFFFFFF, 0xFFD8E7FF, 0xFF0A2E63,
                0xFF11734A, 0xFFD3F1DF, 0xFF063B24,
                0xFF8A5300, 0xFFFFE7C4, 0xFF4A2C00,
                0xFFB3261E, 0xFFFFDAD6, 0xFF410E0B
        });
    }

    public static Palette dark() {
        return new Palette(true, new int[]{
                0xFF0E1116, 0xFF171B22, 0xFF222A35, 0xFFE7EAF0, 0xFFA3ADBC, 0xFF303845,
                0xFF8FBFFF, 0xFF00315F, 0xFF1C3A5E, 0xFFD4E4FF,
                0xFF74D3A2, 0xFF123521, 0xFFB9EECF,
                0xFFF0BE72, 0xFF3F2C0C, 0xFFFFE2B4,
                0xFFF2B8B5, 0xFF5C1A15, 0xFFFFDAD6
        });
    }
}
