package com.example.codeboxtest;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

/**
 * Starts toolchain preparation when CodeBox Dragon starts.
 *
 * Tool archives must be packaged in assets/toolchain by the APK build.
 * The actual extraction is delegated to DragonToolchainInitializer
 * on a worker thread, so launching the UI is not blocked.
 *
 * Register this class as android:name=".DragonApplication" on the
 * <application> element of AndroidManifest.xml in a separate step.
 */
public final class DragonApplication extends Application {

    private static final String TAG = "DragonToolchain";
    private static final String PREF_NAME = "dragon_toolchain_init";
    private static final String KEY_STATUS = "status";
    private static final String KEY_REPORT = "report";
    private static final String KEY_FINISHED_AT = "finished_at";

    public static final String STATUS_RUNNING = "RUNNING";
    public static final String STATUS_JAVA_DEX_READY = "JAVA_DEX_READY";
    public static final String STATUS_INCOMPLETE = "INCOMPLETE";
    public static final String STATUS_ERROR = "ERROR";
    public static final String STATUS_NOT_STARTED = "NOT_STARTED";

    @Override
    public void onCreate() {
        super.onCreate();
        DragonCrashReporter.install(this);
        // The separate compiler must never re-extract the toolchain in use.
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            if (getProcessName().endsWith(":compiler")) return;
        } else {
            try (java.io.FileInputStream in=new java.io.FileInputStream("/proc/self/cmdline")) {
                byte[] buf=new byte[512];
                int n=in.read(buf);
                if(n>0 && new String(buf,0,n,"UTF-8").contains(":compiler")) return;
            } catch(java.io.IOException ignored) { }
        }
        try { launch=DragonSafeMode.begin(getFilesDir()); }
        catch(java.io.IOException e){ Log.w(TAG,"Startup guard unavailable",e); }
        if(launch!=null && launch.isSafeMode())return;
        initialize();
    }
    static volatile DragonSafeMode.Launch launch;
    private volatile boolean started;
    void retry() throws java.io.IOException {
        launch=DragonSafeMode.begin(getFilesDir());
        initialize();
    }
    static void repaired(Context app,DragonToolchainInitializer.Result result){
        app.getSharedPreferences(PREF_NAME,MODE_PRIVATE).edit()
            .putString(KEY_STATUS,result.readyForJavaDex?STATUS_JAVA_DEX_READY:STATUS_INCOMPLETE)
            .putString(KEY_REPORT,result.details).putLong(KEY_FINISHED_AT,System.currentTimeMillis()).apply();
    }
    void frameReady(){
        DragonSafeMode.Launch current=launch;
        if(!started||current==null||current.isSafeMode())return;
        new Thread(()->{
            try{
                while(STATUS_RUNNING.equals(getToolchainStatus(this)))Thread.sleep(200);
                current.markHealthy();
            }catch(Exception ex){Log.w(TAG,"Cannot record startup",ex);}
        },"DragonStartupGuard").start();
    }
    private void initialize(){
        started=true;
        startToolchainInitialization();
        DragonSelfCheck.run(this);
    }

    private void startToolchainInitialization() {
        final Context app = getApplicationContext();
        final SharedPreferences prefs = app.getSharedPreferences(PREF_NAME, MODE_PRIVATE);
        prefs.edit().putString(KEY_STATUS, STATUS_RUNNING).apply();

        Thread worker = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    DragonToolchainInitializer.Result result =
                            DragonToolchainInitializer.install(app);

                    // This only confirms ECJ + D8 + android.jar.
                    // It does not imply the entire APK/AAB toolchain is ready.
                    String status = result.readyForJavaDex
                            ? STATUS_JAVA_DEX_READY : STATUS_INCOMPLETE;
                    prefs.edit()
                            .putString(KEY_STATUS, status)
                            .putString(KEY_REPORT, result.details)
                            .putLong(KEY_FINISHED_AT, System.currentTimeMillis())
                            .apply();
                    Log.i(TAG, "Toolchain check finished: " + status
                            + "; installed=" + result.installedCount
                            + "; preserved=" + result.preservedCount
                            + "; missing assets=" + result.missingAssetsCount
                            + "; native AAPT2=" + result.aapt2NativeFound
                            + "; bundletool DEX trusted=" + result.bundletoolTrusted
                            + "; bundletool embedded=" + result.bundletoolEmbedded);
                } catch (Exception error) {
                    String message = "Ошибка подготовки инструментов: " + error;
                    prefs.edit()
                            .putString(KEY_STATUS, STATUS_ERROR)
                            .putString(KEY_REPORT, message)
                            .putLong(KEY_FINISHED_AT, System.currentTimeMillis())
                            .apply();
                    Log.e(TAG, message, error);
                }
            }
        }, "dragon-toolchain-init");
        worker.setDaemon(true);
        worker.start();
    }

    /** Stage 14.2 diagnostic: valid installed DEX plus embedded fresh-install source. */
    public static boolean isBundletoolReady(Context context) {
        if (context == null) return false;
        return DragonBundletoolIntegrity.isTrusted(new java.io.File(
                new java.io.File(context.getApplicationContext().getFilesDir(),
                        "build-tools"), "bundletool.jar"));
    }

    /** Status available to future diagnostics screens without blocking the UI. */
    public static String getToolchainStatus(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .getString(KEY_STATUS, STATUS_NOT_STARTED);
    }

    /** Detailed installation report from the most recent launch. */
    public static String getToolchainReport(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .getString(KEY_REPORT, "Проверка встроенных инструментов ещё не запускалась.");
    }
}
