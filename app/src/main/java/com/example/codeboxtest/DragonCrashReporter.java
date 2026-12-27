package com.example.codeboxtest;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.util.AtomicFile;
import android.util.Log;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

/** Stage 21.1: local, bounded crash report; never replaces Android crash handling. */
public final class DragonCrashReporter {
    private static final String TAG = "DragonRecovery";
    private static final String PREFS = "dragon_recovery_reports";
    private static final String LAST_SHOWN = "last_shown_id";
    private static final int MAX_BYTES = 64 * 1024;
    private static final AtomicBoolean WRITING = new AtomicBoolean(false);
    private static boolean installed;

    private DragonCrashReporter() { }

    /** Call once after super.attachBaseContext(base), or at the start of onCreate. */
    public static synchronized void install(final Application app) {
        if (installed || app == null) return;
        try {
            final AtomicFile file = reportFile(app);
            final Thread.UncaughtExceptionHandler previous =
                    Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
                @Override public void uncaughtException(Thread thread, Throwable error) {
                    try {
                        if (WRITING.compareAndSet(false, true)) {
                            try {
                                writeReport(file, buildReport(error));
                            } finally {
                                WRITING.set(false);
                            }
                        }
                    } catch (Throwable ignored) {
                        // Diagnostic failure must not hide the original crash.
                    } finally {
                        if (previous != null) {
                            previous.uncaughtException(thread, error);
                        } else {
                            Process.killProcess(Process.myPid());
                            System.exit(10);
                        }
                    }
                }
            });
            installed = true;
            app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
                private boolean attempted;
                @Override public void onActivityCreated(Activity a, Bundle state) { }
                @Override public void onActivityStarted(Activity a) { }
                @Override public void onActivityResumed(Activity a) {
                    if (attempted || a.isFinishing() || a.isDestroyed()) return;
                    attempted = true;
                    try { offerPreviousReport(a, file); }
                    catch (RuntimeException ignored) { Log.w(TAG, "Report display unavailable"); }
                }
                @Override public void onActivityPaused(Activity a) { }
                @Override public void onActivityStopped(Activity a) { }
                @Override public void onActivitySaveInstanceState(Activity a, Bundle state) { }
                @Override public void onActivityDestroyed(Activity a) { }
            });
        } catch (RuntimeException ignored) {
            Log.w(TAG, "Crash reporter initialization unavailable");
        }
    }

    private static AtomicFile reportFile(Context context) {
        return new AtomicFile(new File(context.getFilesDir(), "dragon_last_crash.txt"));
    }

    // No exception messages, project contents, keys, device identifiers or user inputs.
    // Stack frames can still contain internal class names; sharing is manual only.
    static String buildReport(Throwable error) {
        StringBuilder out = new StringBuilder(4096);
        out.append("Dragon Recovery 21.1\n");
        out.append("ID: ").append(System.currentTimeMillis()).append('-')
                .append(System.nanoTime()).append('\n');
        out.append("Android API: ").append(Build.VERSION.SDK_INT).append('\n');
        out.append("Package: com.example.codeboxtest\n\n");
        Throwable cause = error;
        for (int depth = 0; cause != null && depth < 6; depth++) {
            if (depth > 0) out.append("\nCaused by: ");
            out.append(cause.getClass().getName()).append('\n');
            StackTraceElement[] frames = cause.getStackTrace();
            int count = Math.min(frames.length, 64);
            for (int i = 0; i < count && out.length() < 14000; i++) {
                StackTraceElement frame = frames[i];
                out.append("  at ").append(frame.getClassName()).append('.')
                        .append(frame.getMethodName()).append('(')
                        .append(frame.getFileName()).append(':')
                        .append(frame.getLineNumber()).append(")\n");
            }
            if (frames.length > count || out.length() >= 14000) out.append("  ...\n");
            if (out.length() >= 14000 || cause.getCause() == cause) break;
            cause = cause.getCause();
        }
        return out.length() > 15000 ? out.substring(0, 15000) : out.toString();
    }

    private static void writeReport(AtomicFile file, String report) throws Exception {
        byte[] bytes = report.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BYTES) return;
        FileOutputStream stream = null;
        try {
            stream = file.startWrite();
            stream.write(bytes);
            file.finishWrite(stream);
            stream = null;
        } finally {
            if (stream != null) file.failWrite(stream);
        }
    }

    /** Last stored Java crash; empty string if none or unavailable. */
    public static String readLastReport(Context context) {
        try (FileInputStream in = reportFile(context).openRead();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int n;
            while ((n = in.read(buffer)) != -1) {
                if (out.size() + n > MAX_BYTES) return "";
                out.write(buffer, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception ignored) { return ""; }
    }

    private static void offerPreviousReport(final Activity activity, AtomicFile file) {
        if (!file.getBaseFile().exists()) return;
        final String report = readLastReport(activity);
        if (report.length() == 0) return;
        String[] lines = report.split("\n", 3);
        if (lines.length < 2 || !lines[1].startsWith("ID: ")) return;
        final String id = lines[1];
        final SharedPreferences prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (id.equals(prefs.getString(LAST_SHOWN, ""))) return;
        new AlertDialog.Builder(activity)
                .setTitle("Dragon Recovery — предыдущий сбой")
                .setMessage("Сохранён локальный отчёт Java.\n\n" + report)
                .setNegativeButton("Закрыть", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        prefs.edit().putString(LAST_SHOWN, id).apply();
                    }
                })
                .setPositiveButton("Копировать отчёт", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        try {
                            ClipboardManager clipboard = (ClipboardManager)
                                    activity.getSystemService(Context.CLIPBOARD_SERVICE);
                            if (clipboard != null) {
                                clipboard.setPrimaryClip(ClipData.newPlainText("Dragon Recovery", report));
                                prefs.edit().putString(LAST_SHOWN, id).apply();
                                Toast.makeText(activity, "Отчёт скопирован", Toast.LENGTH_SHORT).show();
                            }
                        } catch (RuntimeException ignored) { Log.w(TAG, "Cannot copy report"); }
                    }
                }).show();
    }
}
