package com.example.codeboxtest;

import android.app.Activity;
import android.view.View;

/**
 * Entry point retained for MainActivity compatibility.
 *
 * The actual compact UI is implemented by DragonSettingsCenter. Callbacks for
 * android.jar and ZIP installation still belong to the current MainActivity.
 * The whole APK/AAB build pipeline is intentionally untouched.
 */
public final class DragonSettingsScreen {
    public interface Listener {
        void onSettingsBack();
        void onSettingsChooseAndroidJar();
        void onSettingsChooseToolchainZip();
    }

    private final DragonSettingsCenter center;

    public DragonSettingsScreen(Activity activity, final Listener listener) {
        if (activity == null || listener == null) {
            throw new IllegalArgumentException("Нет Activity или Listener");
        }
        center = new DragonSettingsCenter(activity, new Runnable() {
            @Override public void run() { listener.onSettingsBack(); }
        });
        center.setAndroidJarAction(new Runnable() {
            @Override public void run() { listener.onSettingsChooseAndroidJar(); }
        });
        center.setToolchainZipAction(new Runnable() {
            @Override public void run() { listener.onSettingsChooseToolchainZip(); }
        });
    }

    public View getView() { return center.getView(); }

    /** Re-check current section after returning from an installer/picker. */
    public void refreshReport() { center.refreshCurrentSection(); }

    /** Optional API for MainActivity's hardware-back handler. */
    public boolean navigateBack() { return center.navigateBack(); }
}
