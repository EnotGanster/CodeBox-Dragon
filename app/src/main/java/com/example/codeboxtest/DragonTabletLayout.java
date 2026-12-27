package com.example.codeboxtest;

import android.app.Activity;
import android.content.res.Configuration;
import android.util.DisplayMetrics;

/**
 * Screen-window breakpoints, not physical-device guesses.
 * Uses the available window width so split-screen/tablet resizing is safe.
 */
public final class DragonTabletLayout {
    private DragonTabletLayout() { }

    public static int widthDp(Activity activity) {
        Configuration c = activity.getResources().getConfiguration();
        if (c != null && c.screenWidthDp > 0) return c.screenWidthDp;
        DisplayMetrics m = activity.getResources().getDisplayMetrics();
        if (m != null && m.density > 0f) return Math.round(m.widthPixels / m.density);
        return 320;
    }

    public static boolean isTabletWindow(Activity activity) {
        return widthDp(activity) >= 600;
    }

    public static boolean isWideWindow(Activity activity) {
        return widthDp(activity) >= 840;
    }

    public static boolean isLandscape(Activity activity) {
        Configuration c = activity.getResources().getConfiguration();
        return c != null && c.orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    public static int columns(int widthDp) {
        return widthDp >= 600 ? 2 : 1;
    }

    public static int dp(Activity activity, float value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
