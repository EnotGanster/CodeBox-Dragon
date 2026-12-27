package com.example.codeboxtest;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Build;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Stage 14.3/3: inspect native AAPT2 delivery before switching build pipelines.
 * No files are modified. Run off the main/UI thread.
 *
 * A file in res/raw is NOT a native-library installation. A native executable
 * requires lib/arm64-v8a/libaapt2.so inside the installed APK and an actual
 * executable at nativeLibraryDir, e.g. when extractNativeLibs=true.
 */
public final class DragonNativeAapt2Probe {
    public static final long EXPECTED_AAPT2_BYTES = 4696624L;

    public static final class Result {
        public final boolean inApk;
        public final boolean extractedNative;
        public final boolean nativeRuns;
        public final boolean fallbackRuns;
        public final File selected;
        public final boolean canUseForFutureTarget;
        public final String details;

        Result(boolean inApk, boolean extracted, boolean nativeRuns,
               boolean fallbackRuns, File selected, boolean future, String details) {
            this.inApk = inApk;
            this.extractedNative = extracted;
            this.nativeRuns = nativeRuns;
            this.fallbackRuns = fallbackRuns;
            this.selected = selected;
            this.canUseForFutureTarget = future;
            this.details = details;
        }
    }

    private DragonNativeAapt2Probe() { }

    /** Read-only inspection. Can take several seconds due to the version probes. */
    public static Result inspect(Context context) {
        if (context == null) throw new IllegalArgumentException("Нет Context");
        Context app = context.getApplicationContext();
        if (app == null) app = context;
        ApplicationInfo info = app.getApplicationInfo();
        int target = info == null ? 0 : info.targetSdkVersion;
        String abi = Build.SUPPORTED_ABIS == null || Build.SUPPORTED_ABIS.length == 0
                ? "неизвестен" : Build.SUPPORTED_ABIS[0];
        File nativePath = info == null || info.nativeLibraryDir == null
                ? null : new File(info.nativeLibraryDir, "libaapt2.so");
        File legacy = new File(new File(app.getFilesDir(), "build-tools"), "aapt2");
        StringBuilder sb = new StringBuilder();
        sb.append("Основной ABI: ").append(abi).append('\n');
        boolean apkHasNative = false;
        String apkState = "не найден";
        String apkFile = info == null ? null : info.sourceDir;
        if (apkFile != null) {
            try (ZipFile zip = new ZipFile(apkFile)) {
                ZipEntry entry = zip.getEntry("lib/arm64-v8a/libaapt2.so");
                if (entry != null && !entry.isDirectory()) {
                    apkHasNative = entry.getSize() == EXPECTED_AAPT2_BYTES;
                    apkState = "запись найдена (" + entry.getSize() + " байт; "
                            + (entry.getMethod() == ZipEntry.DEFLATED ? "сжатая" : "несжатая") + ")";
                    if (!apkHasNative) apkState += ", размер не совпадает с проверенным AAPT2";
                }
            } catch (IOException error) {
                apkState = "не удалось прочитать APK: " + error.getClass().getSimpleName();
            }
        }
        sb.append("lib/arm64-v8a/libaapt2.so внутри APK: ").append(apkState).append('\n');
        boolean nativeExists = validElfFile(nativePath);
        boolean legacyExists = validElfFile(legacy);
        sb.append("libaapt2.so в nativeLibraryDir: ")
                .append(nativeExists ? "найден, ELF64 AArch64" : "не найден / неверный ELF").append('\n');
        sb.append("AAPT2 в build-tools: ")
                .append(legacyExists ? "найден, ELF64 AArch64" : "не найден / неверный ELF").append('\n');

        String nativeVersion = nativeExists ? runVersion(nativePath) : "не запускался";
        boolean nativeRuns = nativeVersion.startsWith("OK:");
        String legacyVersion = legacyExists ? runVersion(legacy) : "не запускался";
        boolean legacyRuns = legacyVersion.startsWith("OK:");
        sb.append("Запуск native AAPT2: ").append(nativeVersion).append('\n');
        sb.append("Запуск прежнего AAPT2: ").append(legacyVersion).append('\n');

        File selected = nativeRuns ? nativePath : (target < 29 && legacyRuns ? legacy : null);
        if (selected != null) {
            sb.append("Рекомендуемый AAPT2: ").append(selected.getAbsolutePath()).append('\n');
        } else {
            sb.append("Рекомендуемый AAPT2: НЕТ — не переключайте сборщики\n");
        }

        if (nativeExists && legacyExists) {
            try {
                boolean equal = MessageDigest.isEqual(sha256(nativePath), sha256(legacy));
                sb.append("Сравнение двух AAPT2 SHA-256: ")
                        .append(equal ? "СОВПАДАЕТ" : "ОТЛИЧАЕТСЯ — проверить версию")
                        .append('\n');
            } catch (Exception e) {
                sb.append("Сравнение SHA-256: не выполнено — ")
                        .append(e.getClass().getSimpleName()).append('\n');
            }
        }
        if (!apkHasNative) {
            sb.append("! В APK нет проверенной lib/arm64-v8a/libaapt2.so. "
                    + "res/raw не заменяет установку нативной библиотеки.\n");
        }
        if (apkHasNative && !nativeExists) {
            sb.append("! Запись есть в APK, но Android не извлёк библиотеку. "
                    + "Проверьте extractNativeLibs / формат упаковки.\n");
        }
        if (!"arm64-v8a".equals(abi)) {
            sb.append("! Текущий AAPT2 рассчитан на arm64-v8a; нужен отдельный бинарный файл для другого ABI.\n");
        }
        if (target >= 29 && !nativeRuns) {
            sb.append("! Для targetSdk 29+ НЕ полагайтесь на exec из files/build-tools.\n");
        }
        sb.append("Вывод: ")
                .append(apkHasNative && nativeRuns && "arm64-v8a".equals(abi)
                        ? "нативная доставка AAPT2 на этом устройстве подтверждена"
                        : "нативная доставка AAPT2 ещё НЕ подтверждена")
                .append(". Проверка не меняла файлы.\n");
        return new Result(apkHasNative, nativeExists, nativeRuns, legacyRuns,
                selected, apkHasNative && nativeRuns && "arm64-v8a".equals(abi), sb.toString());
    }

    /** For future builders after native installation is independently verified. */
    public static File requireExecutable(Context context) throws IOException {
        Result r = inspect(context);
        if (r.selected == null) {
            throw new IOException("Нет допустимого запускаемого AAPT2.\n" + r.details);
        }
        return r.selected;
    }

    private static boolean validElfFile(File file) {
        if (file == null || !file.isFile() || file.length() != EXPECTED_AAPT2_BYTES
                || !file.canExecute()) return false;
        try {
            if (Files.isSymbolicLink(file.toPath())) return false;
            byte[] header = new byte[20];
            try (InputStream in = new FileInputStream(file)) {
                int off = 0;
                while (off < 20) {
                    int n = in.read(header, off, 20 - off);
                    if (n < 0) return false;
                    off += n;
                }
            }
            return (header[0] & 255) == 127 && header[1] == 'E'
                    && header[2] == 'L' && header[3] == 'F'
                    && header[4] == 2 && header[5] == 1
                    && (header[18] & 255) == 183 && header[19] == 0;
        } catch (IOException ignored) {
            return false;
        }
    }

    private static String runVersion(File binary) {
        Process p = null;
        try {
            p = new ProcessBuilder(binary.getAbsolutePath(), "version")
                    .redirectErrorStream(true).start();
            if (!p.waitFor(5, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return "тайм-аут";
            }
            return p.exitValue() == 0 ? "OK: version, код 0"
                    : "ошибка: exit " + p.exitValue();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return "прервано";
        } catch (Exception ex) {
            return ex.getClass().getSimpleName() + ": " + ex.getMessage();
        } finally {
            if (p != null) p.destroy();
        }
    }

    private static byte[] sha256(File file) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(file)) {
            byte[] data = new byte[32768];
            int n;
            while ((n = in.read(data)) != -1) md.update(data, 0, n);
        }
        return md.digest();
    }
}
