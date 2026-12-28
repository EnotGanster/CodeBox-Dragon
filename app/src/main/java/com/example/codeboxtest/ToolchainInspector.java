package com.example.codeboxtest;

import android.content.Context;
import android.os.Build;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.security.KeyStore;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Read-only toolchain diagnostics. Call inspect() from a worker thread. */
public final class ToolchainInspector {
    private ToolchainInspector() { }

    /** Keep fields compatible with the original Stage 5 inspector. */
    public static final class Report {
        public final String details;
        public final boolean androidJarPresent;
        public final boolean aapt2Present;
        public final boolean ecjPresent;
        public final boolean d8Present;
        public final boolean bundletoolPresent;
        public final boolean apksignerPresent;

        private Report(String details, boolean androidJarPresent,
                       boolean aapt2Present, boolean ecjPresent, boolean d8Present,
                       boolean bundletoolPresent, boolean apksignerPresent) {
            this.details = details;
            this.androidJarPresent = androidJarPresent;
            this.aapt2Present = aapt2Present;
            this.ecjPresent = ecjPresent;
            this.d8Present = d8Present;
            this.bundletoolPresent = bundletoolPresent;
            this.apksignerPresent = apksignerPresent;
        }
        @Override public String toString() { return details; }
    }

    public static Report inspect(Context context) {
        if (context == null) throw new IllegalArgumentException("Context отсутствует");
        Context app = context.getApplicationContext();
        if (app == null) app = context;
        File tools = new File(app.getFilesDir(), "build-tools");
        File libs = new File(app.getFilesDir(), "build-libs");
        File androidJar = new File(tools, "android.jar");
        File aapt2Extracted = new File(tools, "aapt2");
        File nativeAapt2 = findNativeAapt2(app);
        File aapt2 = isFile(nativeAapt2) && nativeAapt2.canExecute() ? nativeAapt2 : aapt2Extracted;
        File ecjDex = new File(tools, "ecj-dex.jar");
        File ecjOriginal = new File(tools, "ecj.jar");
        File d8Dex = new File(tools, "d8.jar");
        File externalSigner = new File(tools, "apksigner.jar");
        File bundle = new File(tools, "bundletool.jar");

        boolean androidOk = validArchiveEntry(androidJar, "android/app/Activity.class", false);
        boolean ecjOk = validArchiveEntry(ecjDex, "classes.dex", true)
                && validArchiveEntry(ecjDex,
                    "org/eclipse/jdt/internal/compiler/batch/messages.properties", false);
        boolean d8Ok = validArchiveEntry(d8Dex, "classes.dex", true);
        boolean bundleOk = DragonBundletoolIntegrity.isTrusted(bundle);
        boolean externalSignerFound = isFile(externalSigner);
        String aaptResult = probeAapt2(aapt2);
        if(!aaptResult.startsWith("УСПЕХ:") && aapt2==nativeAapt2 && app.getApplicationInfo().targetSdkVersion<29){
            aapt2=aapt2Extracted;
            aaptResult=probeAapt2(aapt2);
        }
        boolean aaptOk = aaptResult.startsWith("УСПЕХ:");
        boolean keyStoreOk;
        try { KeyStore.getInstance("AndroidKeyStore"); keyStoreOk = true; }
        catch (Exception ignored) { keyStoreOk = false; }

        StringBuilder report = new StringBuilder(1500);
        report.append("CODEBOX DRAGON — ПРОВЕРКА ИНСТРУМЕНТОВ\n\n");
        report.append("Android API: ").append(Build.VERSION.SDK_INT).append('\n');
        report.append("ABI: ");
        if (Build.SUPPORTED_ABIS != null) {
            for (int i = 0; i < Build.SUPPORTED_ABIS.length; i++) {
                if (i != 0) report.append(", ");
                report.append(Build.SUPPORTED_ABIS[i]);
            }
        }
        report.append("\nИнструменты: ").append(tools.getAbsolutePath()).append("\n\n");
        report.append("=== APK ===\n");
        appendState(report, "android.jar", androidOk, androidJar);
        appendState(report, "ECJ DEX", ecjOk, ecjDex);
        appendState(report, "D8 DEX", d8Ok, d8Dex);
        appendState(report, "AAPT2 (запуск)", aaptOk, aapt2);
        report.append("AAPT2 version: ").append(aaptResult).append('\n');
        report.append("DragonApkV2Signer: встроенный модуль\n");
        report.append("AndroidKeyStore: ").append(keyStoreOk ? "доступен" : "недоступен").append('\n');
        report.append("Инструменты APK: ")
                .append(androidOk && ecjOk && d8Ok && aaptOk && keyStoreOk ? "ГОТОВЫ" : "НЕПОЛНЫЙ НАБОР")
                .append("\n\n");
        report.append("=== AAB / BUNDLETOOL ===\n");
        appendState(report, "Bundletool 1.18.2 Android DEX (SHA-256)", bundleOk, bundle);
        report.append("Встроенный источник Bundletool: ")
                .append(isBundled(app) ? "найден в APK" : "НЕ НАЙДЕН в APK")
                .append('\n');
        report.append("AAB protobuf/base-module, JAR/CMS-подпись и Bundletool validate ")
                .append("реализованы отдельными модулями Dragon.\n");
        report.append("Отдельные guava.jar и protobuf-java.jar не обязательны ")
                .append("для проверенного автономного Bundletool DEX.\n");
        report.append("ВАЖНО: эта проверка не запускает Bundletool validate и не ")
                .append("заменяет тестовую сборку проекта.\n\n");
        report.append("=== ДОПОЛНИТЕЛЬНО ===\n");
        appendOptional(report, "Обычный ECJ JVM (не требуется)", ecjOriginal);
        appendOptional(report, "Внешний apksigner (не требуется)", externalSigner);
        report.append("Библиотеки: ").append(libs.getAbsolutePath()).append('\n');
        report.append("Системный AAPT2: ").append(isFile(nativeAapt2) ? "найден" : "не найден")
                .append("\nИзвлечённый AAPT2: ").append(isFile(aapt2Extracted) ? "найден" : "не найден")
                .append("\n\nПроверка состояния инструментов завершена.\n");
        return new Report(report.toString(), androidOk, aaptOk, ecjOk, d8Ok,
                bundleOk, externalSignerFound);
    }

    private static boolean isBundled(Context app) {
        try {
            String[] names = app.getAssets().list("toolchain");
            if (names != null) for (String n : names) if ("bundletool.jar".equals(n)) return true;
        } catch (Exception ignored) { }
        return DragonRaw.id(app, "dragon_tool_bundletool") != 0;
    }

    private static File findNativeAapt2(Context app) {
        try {
            String path = app.getApplicationInfo().nativeLibraryDir;
            if (path != null && path.length() != 0) return new File(path, "libaapt2.so");
        } catch (Exception ignored) { }
        return null;
    }

    private static boolean isFile(File f) {
        try { return f != null && f.isFile() && f.length() > 0 && !Files.isSymbolicLink(f.toPath()); }
        catch (Exception ignored) { return false; }
    }

    private static boolean validArchiveEntry(File archive, String entry, boolean dex) {
        if (!isFile(archive)) return false;
        try (ZipFile zip = new ZipFile(archive)) {
            ZipEntry found = zip.getEntry(entry);
            if (found == null || found.isDirectory() || found.getSize() <= 0) return false;
            if (!dex) return true;
            try (InputStream in = zip.getInputStream(found)) {
                byte[] magic = new byte[4];
                int at = 0;
                while (at < 4) { int n = in.read(magic, at, 4 - at); if (n < 0) return false; at += n; }
                return magic[0] == 'd' && magic[1] == 'e' && magic[2] == 'x' && magic[3] == '\n';
            }
        } catch (IOException ignored) { return false; }
    }

    private static void appendState(StringBuilder sb, String label, boolean ok, File file) {
        sb.append(ok ? "✓ " : "✗ ").append(label).append(": ").append(ok ? "OK" : "не подтверждён");
        if (isFile(file)) sb.append(" (").append(file.length()).append(" байт)");
        sb.append('\n');
    }
    private static void appendOptional(StringBuilder sb, String label, File file) {
        sb.append("• ").append(label).append(": ")
                .append(isFile(file) ? "есть" : "не установлен").append('\n');
    }

    private static String probeAapt2(File binary) {
        if (!isFile(binary) || !binary.canExecute()) return "файл не найден или не исполняется";
        Process p = null;
        try {
            p = new ProcessBuilder(binary.getAbsolutePath(), "version")
                    .redirectErrorStream(true).start();
            if (!p.waitFor(4, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return "превышено время ожидания (4 секунды)";
            }
            return p.exitValue() == 0 ? "УСПЕХ: version, код 0" : "exit code " + p.exitValue();
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            return "прервано";
        } catch (Exception error) {
            return "ошибка " + error.getClass().getSimpleName() + ": " + error.getMessage();
        } finally { if (p != null) p.destroy(); }
    }
}
