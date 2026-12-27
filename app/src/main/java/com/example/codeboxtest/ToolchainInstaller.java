package com.example.codeboxtest;

import android.content.Context;
import android.net.Uri;
import android.os.Build;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/** Safely imports recognized offline build tools from a user-selected ZIP. */
public final class ToolchainInstaller {
    private static final long MAX_FILE_BYTES = 100L * 1024 * 1024;
    private static final long MAX_TOTAL_BYTES = 300L * 1024 * 1024;
    private static final int MAX_ENTRIES = 100;
    private static final String AAPT2_ENTRY = "arm64-v8a/libaapt2.so";
    private static final String[] TOOL_NAMES = {
            "ecj.jar", "ecj-dex.jar", "d8.jar", "apksigner.jar", "bundletool.jar"
    };
    private static final String[] LIB_NAMES = {
            "guava.jar", "protobuf-java.jar"
    };

    private ToolchainInstaller() { }

    public static final class Result {
        public final int installedCount;
        public final String details;

        private Result(int count, String message) {
            installedCount = count;
            details = message;
        }
    }

    /** Must be called off the UI thread. Existing files are restored on failure. */
    public static Result install(Context context, Uri uri) throws IOException {
        if (context == null || uri == null) {
            throw new IOException("Не выбран ZIP-архив инструментов");
        }
        File toolDir = new File(context.getFilesDir(), "build-tools");
        File libDir = new File(context.getFilesDir(), "build-libs");
        File stage = new File(context.getCacheDir(), "toolchain-stage-" + System.nanoTime());
        if (!stage.mkdirs()) throw new IOException("Не удалось создать временный каталог");

        List<String> names = new ArrayList<String>();
        Set<String> seen = new HashSet<String>();
        long total = 0;
        int entries = 0;
        try {
            InputStream input = context.getContentResolver().openInputStream(uri);
            if (input == null) throw new IOException("Не удалось открыть ZIP-архив");
            try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(input))) {
                ZipEntry entry;
                while ((entry = zip.getNextEntry()) != null) {
                    if (++entries > MAX_ENTRIES) throw new IOException("Слишком много записей в ZIP");
                    String path = entry.getName().replace('\\', '/');
                    if (path.startsWith("/") || path.contains("../") || path.equals("..")
                            || path.contains(":") || path.indexOf('\u0000') >= 0) {
                        throw new IOException("Недопустимый путь в ZIP: " + path);
                    }
                    if (entry.isDirectory()) { zip.closeEntry(); continue; }
                    String base = path.substring(path.lastIndexOf('/') + 1);
                    boolean nativeAapt2 = AAPT2_ENTRY.equals(path);
                    if (!nativeAapt2 && !isRecognized(base)) {
                        zip.closeEntry();
                        continue;
                    }
                    String name = nativeAapt2 ? "aapt2" : base;
                    if (!seen.add(name)) throw new IOException("Дубликат инструмента в ZIP: " + name);
                    File out = new File(stage, name);
                    long size = 0;
                    try (FileOutputStream stream = new FileOutputStream(out)) {
                        byte[] buffer = new byte[32768];
                        int read;
                        while ((read = zip.read(buffer)) != -1) {
                            size += read;
                            total += read;
                            if (size > MAX_FILE_BYTES || total > MAX_TOTAL_BYTES) {
                                throw new IOException("Превышен допустимый размер инструментов");
                            }
                            stream.write(buffer, 0, read);
                        }
                        stream.getFD().sync();
                    }
                    if (size < 1024) throw new IOException("Подозрительно маленький файл: " + name);
                    if (nativeAapt2) validateArm64Elf(out);
                    else if ("ecj-dex.jar".equals(name)) validateDexJar(out);
                    else validateJar(out, name);
                    names.add(name);
                    zip.closeEntry();
                }
            }
            if (names.isEmpty()) {
                throw new IOException("В ZIP не найдены поддерживаемые инструменты");
            }
            if (!toolDir.isDirectory() && !toolDir.mkdirs()) {
                throw new IOException("Не удалось создать build-tools");
            }
            if (!libDir.isDirectory() && !libDir.mkdirs()) {
                throw new IOException("Не удалось создать build-libs");
            }

            // Backup everything first; no destination is touched if a backup fails.
            for (String name : names) {
                File dest = new File(isLibrary(name) ? libDir : toolDir, name);
                if (dest.exists()) {
                    Files.copy(dest.toPath(), new File(stage, name + ".old").toPath(),
                            StandardCopyOption.REPLACE_EXISTING);
                }
            }
            List<String> attempted = new ArrayList<String>();
            try {
                for (String name : names) {
                    File dest = new File(isLibrary(name) ? libDir : toolDir, name);
                    attempted.add(name); // Include partially written destinations in rollback.
                    Files.copy(new File(stage, name).toPath(), dest.toPath(),
                            StandardCopyOption.REPLACE_EXISTING);
                    if ("aapt2".equals(name)) dest.setExecutable(true, true);
                }
            } catch (Exception error) {
                IOException failure = new IOException("Ошибка установки инструментов: " + error.getMessage(), error);
                for (int i = attempted.size() - 1; i >= 0; i--) {
                    String name = attempted.get(i);
                    File dest = new File(isLibrary(name) ? libDir : toolDir, name);
                    File backup = new File(stage, name + ".old");
                    try {
                        if (backup.isFile()) {
                            Files.copy(backup.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
                        } else {
                            Files.deleteIfExists(dest.toPath());
                        }
                    } catch (IOException restoreError) {
                        failure.addSuppressed(restoreError);
                    }
                }
                throw failure;
            }

            StringBuilder report = new StringBuilder("Установлено компонентов: ").append(names.size());
            for (String name : names) report.append("\n• ").append(name);
            if (names.contains("ecj-dex.jar")) {
                report.append("\n\nECJ DEX: classes.dex проверен, файл помещён в build-tools/ecj-dex.jar.");
                report.append("\nОригинальный ecj.jar не заменён.");
            }
            if (names.contains("aapt2")) {
                report.append("\n\nAAPT2 ARM64: ELF проверен, файл помещён в build-tools/aapt2.");
                if (Build.VERSION.SDK_INT >= 29) {
                    report.append("\nВнимание: Android 10+ может запрещать запуск исполняемых файлов ")
                            .append("из каталога приложения. Для реального запуска AAPT2 ")
                            .append("может потребоваться включить его в APK как нативную библиотеку.");
                }
            }
            report.append("\n\nПроверено содержимое файлов. Запуск компиляторов и AAPT2 не проверен.");
            return new Result(names.size(), report.toString());
        } finally {
            deleteStage(stage);
        }
    }

    private static boolean isRecognized(String name) {
        for (String tool : TOOL_NAMES) if (tool.equals(name)) return true;
        return isLibrary(name);
    }

    private static boolean isLibrary(String name) {
        for (String lib : LIB_NAMES) if (lib.equals(name)) return true;
        return false;
    }

    private static void validateArm64Elf(File file) throws IOException {
        byte[] header = new byte[20];
        try (FileInputStream input = new FileInputStream(file)) {
            int offset = 0;
            while (offset < header.length) {
                int n = input.read(header, offset, header.length - offset);
                if (n < 0) throw new IOException("AAPT2: неполный ELF-заголовок");
                offset += n;
            }
        }
        if ((header[0] & 255) != 127 || header[1] != 'E' || header[2] != 'L'
                || header[3] != 'F' || header[4] != 2 || header[5] != 1
                || (header[18] & 255) != 183 || header[19] != 0) {
            throw new IOException("AAPT2: ожидается 64-битный ELF для ARM64 (AArch64)");
        }
    }

    /** Android-loadable ECJ archive must contain a real DEX header. */
    private static void validateDexJar(File jar) throws IOException {
        validateJar(jar, "ecj-dex.jar");
        try (ZipFile zip = new ZipFile(jar)) {
            ZipEntry dex = zip.getEntry("classes.dex");
            if (dex == null || dex.isDirectory() || dex.getSize() < 8) {
                throw new IOException("ecj-dex.jar: отсутствует classes.dex");
            }
            try (InputStream input = zip.getInputStream(dex)) {
                byte[] magic = new byte[8];
                int offset = 0;
                while (offset < magic.length) {
                    int n = input.read(magic, offset, magic.length - offset);
                    if (n < 0) throw new IOException("ecj-dex.jar: неполный DEX-заголовок");
                    offset += n;
                }
                if (magic[0] != 'd' || magic[1] != 'e' || magic[2] != 'x'
                        || magic[3] != '\n' || magic[7] != 0
                        || magic[4] < '0' || magic[4] > '9'
                        || magic[5] < '0' || magic[5] > '9'
                        || magic[6] < '0' || magic[6] > '9') {
                    throw new IOException("ecj-dex.jar: неверный заголовок classes.dex");
                }
            }
        }
    }

    private static void validateJar(File jar, String name) throws IOException {
        try (ZipFile file = new ZipFile(jar)) {
            if (file.size() == 0) throw new IOException("Пустой JAR: " + name);
            byte[] buffer = new byte[8192];
            java.util.Enumeration<? extends ZipEntry> entries = file.entries();
            int count = 0;
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory()) continue;
                if (++count > 200000) throw new IOException("Слишком много файлов в JAR: " + name);
                try (InputStream input = file.getInputStream(entry)) {
                    while (input.read(buffer) != -1) { /* Verify ZIP stream and CRC. */ }
                }
            }
        } catch (IOException e) {
            throw new IOException("Повреждён или недопустим " + name + ": " + e.getMessage(), e);
        }
    }

    private static void deleteStage(File stage) {
        File[] files = stage.listFiles();
        if (files != null) for (File file : files) file.delete();
        stage.delete();
    }
}