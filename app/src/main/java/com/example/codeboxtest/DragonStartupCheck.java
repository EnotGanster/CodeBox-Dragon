package com.example.codeboxtest;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.FileVisitResult;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.Certificate;
import java.text.DateFormat;
import java.util.Date;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Real end-to-end offline self-test. Runs once after toolchain initialization
 * on every app process start, and may be launched manually from Settings.
 *
 * Uses an isolated, hidden, disposable project; never compiles or modifies
 * a user's project. Existing APK builder and APK signer remain untouched.
 * NEVER call run() on the UI thread.
 */
public final class DragonStartupCheck {
    private static final String PREFS = "dragon_startup_diagnostics_v1";
    private static final String KEY_STATE = "state";
    private static final String KEY_LOG = "log";
    private static final String KEY_DATE = "checked_at";
    private static final AtomicBoolean RUNNING = new AtomicBoolean(false);

    public static final String CHECKING = "CHECKING";
    public static final String READY = "READY";
    public static final String FAILED = "FAILED";
    public static final String UNKNOWN = "UNKNOWN";
    private static final String PREFIX = ".dragon-check-";
    private static final String SIGNING_ALIAS = "CodeBox_Dragon_Local_APK_v1";

    private DragonStartupCheck() { }

    public static String state(Context context) {
        return effectiveState(prefs(context).getString(KEY_STATE, UNKNOWN), RUNNING.get());
    }

    static String effectiveState(String saved, boolean active) {
        if (active) return CHECKING;
        return CHECKING.equals(saved) ? FAILED : saved;
    }

    public static String report(Context context) {
        if (CHECKING.equals(prefs(context).getString(KEY_STATE, UNKNOWN)) && !RUNNING.get())
            return "Предыдущая проверка была прервана. Нажмите «Проверить APK и AAB» для повторного запуска.";
        return prefs(context).getString(KEY_LOG,
                "Самопроверка ещё не выполнялась. Откройте Dragon или нажмите «Проверить APK и AAB».");
    }

    public static long checkedAt(Context context) {
        return prefs(context).getLong(KEY_DATE, 0L);
    }

    public static boolean isRunning() { return RUNNING.get(); }

    /** Clear a previous green result before a new startup/install cycle. */
    public static void markChecking(Context context) {
        prefs(context).edit().putString(KEY_STATE, CHECKING).remove(KEY_DATE)
                .putString(KEY_LOG, "Подготавливаем инструменты для автоматической проверки…")
                .apply();
    }

    public static void runAsync(final Context context) {
        runAsync(context, false);
    }

    static boolean runAsync(final Context context, final boolean repeat) {
        if (context == null) return false;
        final Context app = context.getApplicationContext();
        if (!RUNNING.compareAndSet(false, true)) return false;
        try {
            markChecking(app != null ? app : context);
            new Thread(new Runnable() {
                @Override public void run() { execute(app != null ? app : context, repeat); }
            }, "dragon-health-manual").start();
            return true;
        } catch (RuntimeException | Error failure) {
            RUNNING.set(false);
            throw failure;
        }
    }

    /** Performs compilation, packaging, signing and verification in a worker. */
    public static void run(Context context) {
        if (context != null && RUNNING.compareAndSet(false, true)) execute(context, false);
    }

    private static void execute(Context context, boolean repeat) {
        try { check(context, repeat); }
        finally { RUNNING.set(false); }
    }

    private static void check(Context context, boolean repeat) {
        Context app = context.getApplicationContext();
        if (app == null) app = context;
        SharedPreferences storage = prefs(app);
        storage.edit().putString(KEY_STATE, CHECKING).remove(KEY_DATE)
                .putString(KEY_LOG, "Идёт самопроверка: AAPT2 → ECJ → D8 → APK → v1/v2/v3...").apply();
        StringBuilder log = new StringBuilder("CODEBOX DRAGON — АВТОМАТИЧЕСКАЯ САМОПРОВЕРКА\n\n");
        File temporaryProject = null;
        File generatedOutput = null;
        boolean success = false;
        try {
            log.append("Android API: ").append(android.os.Build.VERSION.SDK_INT).append('\n');
            log.append("Дата: ").append(DateFormat.getDateTimeInstance().format(new Date()))
                    .append("\n\n");

            ToolchainInspector.Report inspection = ToolchainInspector.inspect(app);
            log.append("[ИНСТРУМЕНТЫ]\n").append(inspection.details).append('\n');
            if (!(inspection.androidJarPresent && inspection.aapt2Present
                    && inspection.ecjPresent && inspection.d8Present)) {
                throw new IOException("Не готовы основные APK-инструменты. См. проверку выше.");
            }

            File projectsRoot = new File(app.getFilesDir(), "projects").getCanonicalFile();
            if (!projectsRoot.isDirectory() && !projectsRoot.mkdirs()) {
                throw new IOException("Невозможно создать каталог временной проверки");
            }
            if (Files.isSymbolicLink(projectsRoot.toPath())) {
                throw new IOException("Недопустимая ссылка в каталоге проектов");
            }
            temporaryProject = Files.createDirectory(projectsRoot.toPath().resolve(
                    PREFIX + java.util.UUID.randomUUID().toString().replace("-", ""))).toFile();
            prepareFixture(temporaryProject);

            log.append("[РЕАЛЬНАЯ КОМПИЛЯЦИЯ ТЕСТА]\n");
            long start = android.os.SystemClock.elapsedRealtime();
            DragonApkBuilder.Result apk = DragonApkBuilder.build(app, temporaryProject);
            log.append(apk.details).append("\n\n");
            if (!apk.success || apk.unsignedApk == null || !apk.unsignedApk.isFile()) {
                throw new IOException("Сборщик остановился на этапе: " + apk.stage);
            }
            generatedOutput = apk.unsignedApk.getParentFile();
            log.append("Первая сборка, мс: ").append(android.os.SystemClock.elapsedRealtime()-start).append('\n');
            if (repeat) {
                byte[] original = dexDigest(apk.unsignedApk);
                log.append("\n[ПОВТОРНАЯ СБОРКА]\n");
                start = android.os.SystemClock.elapsedRealtime();
                apk = DragonApkBuilder.build(app, temporaryProject);
                log.append(apk.details).append('\n');
                if(!apk.success || apk.unsignedApk == null)
                    throw new IOException("Сбой повторной сборки: " + apk.stage);
                log.append("Повторная сборка, мс: ").append(android.os.SystemClock.elapsedRealtime()-start).append('\n');
                if(!MessageDigest.isEqual(original,dexDigest(apk.unsignedApk)))
                    throw new IOException("Содержимое classes.dex изменилось при повторной сборке");
                log.append("✓ classes.dex совпадает в обеих сборках\n");
            }
            start = android.os.SystemClock.elapsedRealtime();
            log.append("[РЕАЛЬНАЯ ПОДПИСЬ APK V1/V2/V3]\n");
            DragonApkV2Signer.Result signed = DragonApkV2Signer.sign(app, apk.unsignedApk);
            log.append(signed.details).append("\n\n");
            if (!signed.success || signed.signedApk == null || !signed.signedApk.isFile()) {
                throw new IOException("Ошибка подписи или криптографической проверки v1/v2/v3");
            }
            log.append("Подпись и проверка, мс: ").append(android.os.SystemClock.elapsedRealtime()-start).append('\n');
            KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
            keyStore.load(null);
            Certificate certificate = keyStore.getCertificate(SIGNING_ALIAS);
            if (certificate == null) throw new IOException("Сертификат подписи не найден");
            log.append("Сертификат SHA-256: ").append(hex(MessageDigest.getInstance("SHA-256")
                    .digest(certificate.getEncoded()))).append('\n');
            log.append("✓ APK подписан и проверен\n");
            if (repeat) checkBundle(app, temporaryProject, log);
            log.append("\n=== ИТОГ ===\n");
            log.append("✓ AAPT2 compile + link, включая XML-ресурс\n");
            log.append("✓ ECJ Java, javax.crypto, javax.security, лямбда и R.java\n");
            log.append("✓ D8 CLASS → DEX\n");
            log.append("✓ Упаковка неподписанного APK\n");
            log.append("✓ Android Keystore, подпись APK v1/v2/v3, проверка\n");
            log.append("APK: ГОТОВ (самопроверка пройдена)\n");
            log.append(repeat ? "✓ AAB собран, подпись JAR/CMS проверена.\n" : "AAB доступен в ручной проверке.\n");
            log.append("Приложения пользователя в самопроверке не изменялись.\n");
            success = true;
        } catch (Throwable error) {
            log.append("\n✗ САМОПРОВЕРКА НЕ ПРОЙДЕНА\n")
                    .append(error.getClass().getSimpleName()).append(": ")
                    .append(error.getMessage() == null ? "ошибка без описания" : error.getMessage());
            if (error.getCause() != null) log.append("\nПричина: ").append(error.getCause());
            log.append("\nПодробности доступны в разделе «Настройки».\n");
        } finally {
            try {
                if (temporaryProject != null) {
                    File out = new File(new File(app.getFilesDir(), "build-output"),
                            temporaryProject.getName());
                    // The parent/name are chosen exclusively by this run.
                    deleteOwnTree(out);
                    deleteOwnTree(temporaryProject);
                    File stages = new File(app.getCacheDir(), "dragon-stage-v1");
                    if (!Files.isSymbolicLink(stages.toPath()))
                        deleteOwnTree(new File(stages, temporaryProject.getName()));
                } else if (generatedOutput != null) {
                    // Defensive fallback; normally temporaryProject is always set first.
                    if (generatedOutput.getName().startsWith(PREFIX)) deleteOwnTree(generatedOutput);
                }
            } catch (Exception error) {
                log.append("\nНе удалось полностью очистить временный тест: ")
                        .append(error.getMessage());
            }
            storage.edit().putString(KEY_STATE, success ? READY : FAILED)
                    .putString(KEY_LOG, log.toString())
                    .putLong(KEY_DATE, System.currentTimeMillis()).apply();
        }
    }

    private static void checkBundle(Context app, File project, StringBuilder log) throws IOException {
        log.append("\n[СБОРКА И ПОДПИСЬ AAB]\n");
        long start = android.os.SystemClock.elapsedRealtime();
        DragonAabModuleBuilder.Result module = DragonAabModuleBuilder.prepare(app, project);
        log.append(module.details).append('\n');
        if (!module.success || module.baseModuleZip == null)
            throw new IOException("Базовый модуль AAB: " + module.stage);
        DragonAabArchiveBuilder.Result archive = DragonAabArchiveBuilder.assemble(app, module.baseModuleZip);
        log.append(archive.details).append('\n');
        if (!archive.success || archive.unsignedBundle == null)
            throw new IOException("Упаковка AAB: " + archive.stage);
        DragonAabJarSigner.Result signed = DragonAabJarSigner.sign(app, archive.unsignedBundle);
        log.append(signed.details).append('\n');
        if (!signed.success || signed.signedBundle == null || signed.signedBundle.length() == 0)
            throw new IOException("Подпись или проверка AAB не прошла");
        log.append("AAB, мс: ").append(android.os.SystemClock.elapsedRealtime()-start).append('\n');
    }

    static byte[] dexDigest(File apk) throws Exception {
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(apk)) {
            java.util.zip.ZipEntry dex = zip.getEntry("classes.dex");
            if (dex == null || dex.getSize() <= 0) throw new IOException("Нет classes.dex");
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (java.io.InputStream stream = zip.getInputStream(dex)) {
                byte[] buffer = new byte[32768];
                int n;
                while ((n = stream.read(buffer)) != -1) digest.update(buffer,0,n);
            }
            return digest.digest();
        }
    }

    static void prepareFixture(File project) throws IOException {
        File src = new File(project, "app/src/main/java/com/example/dragonhealth");
        File values = new File(project, "app/src/main/res/values");
        if (!src.mkdirs() || !values.mkdirs()) throw new IOException("Не удалось подготовить тестовый проект");
        String manifest = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n"
                + "<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\" "
                + "package=\"com.example.dragonhealth\" android:versionCode=\"1\" "
                + "android:versionName=\"1.0\">\n"
                + "<uses-sdk android:minSdkVersion=\"26\" android:targetSdkVersion=\"28\"/>\n"
                + "<application android:label=\"@string/health_label\" "
                + "android:theme=\"@android:style/Theme.Material.Light.NoActionBar\">\n"
                + "<activity android:name=\".MainActivity\" android:exported=\"true\">"
                + "<intent-filter><action android:name=\"android.intent.action.MAIN\"/>"
                + "<category android:name=\"android.intent.category.LAUNCHER\"/>"
                + "</intent-filter></activity></application></manifest>\n";
        String java = "package com.example.dragonhealth;\n"
                + "import android.app.Activity; import android.os.Bundle; "
                + "import android.widget.TextView;\n"
                + "public class MainActivity extends Activity {\n"
                + "@Override public void onCreate(Bundle state) {super.onCreate(state);"
                + "TextView view = new TextView(this);"
                + "javax.security.auth.x500.X500Principal principal = new javax.security.auth.x500.X500Principal(\"CN=Dragon\");"
                + "javax.crypto.spec.SecretKeySpec spec = new javax.crypto.spec.SecretKeySpec(new byte[16],\"AES\");"
                + "view.setText(getString(R.string.health_label));"
                + "view.setOnClickListener(v -> view.setText(principal.getName()+spec.getAlgorithm()));"
                + "setContentView(view);}}\n";
        String valuesXml = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n"
                + "<resources><string name=\"health_label\">Dragon self-test</string></resources>\n";
        write(new File(project, "app/src/main/AndroidManifest.xml"), manifest);
        write(new File(src, "MainActivity.java"), java);
        write(new File(values, "strings.xml"), valuesXml);
    }

    private static void write(File file, String value) throws IOException {
        Files.write(file.toPath(), value.getBytes(StandardCharsets.UTF_8));
    }

    private static void deleteOwnTree(File path) throws IOException {
        if (path == null || !path.exists()) return;
        if (!path.getName().startsWith(PREFIX)) throw new IOException("Попытка удаления не тестовой папки");
        Files.walkFileTree(path.toPath(), new SimpleFileVisitor<Path>() {
            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attrs)
                    throws IOException {
                Files.deleteIfExists(file);
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult postVisitDirectory(Path dir, IOException exception)
                    throws IOException {
                if (exception != null) throw exception;
                Files.deleteIfExists(dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String hex(byte[] data) {
        final char[] alphabet = "0123456789abcdef".toCharArray();
        char[] out = new char[data.length * 2];
        for (int i = 0; i < data.length; i++) {
            int b = data[i] & 255;
            out[2 * i] = alphabet[b >>> 4];
            out[2 * i + 1] = alphabet[b & 15];
        }
        return new String(out);
    }
}
