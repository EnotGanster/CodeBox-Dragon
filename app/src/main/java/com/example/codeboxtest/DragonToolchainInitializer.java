package com.example.codeboxtest;

import android.content.Context;
import android.content.res.AssetManager;
import android.content.res.Resources;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Installs toolchain archives packaged inside the Dragon APK.
 *
 * Bundle the files either at app/src/main/assets/toolchain/<file name>
 * (standard Gradle build), or as app/src/main/res/raw/dragon_tool_*.jar
 * (CodeBox 5's existing AAPT2 pipeline supports res/raw but not assets).
 * Example: ecj-dex.jar -> res/raw/dragon_tool_ecj_dex.jar.
 * The large d8.jar can instead be included as res/raw/dragon_tool_d8_part1.bin
 * and res/raw/dragon_tool_d8_part2.bin. They are joined byte-for-byte into
 * build-tools/d8.jar on first launch; SHA-256 is checked before replacement.
 * Call install() on a background thread, not from the UI thread.
 * Existing valid tools are preserved, including tools installed manually.
 * Native AAPT2 is also extracted from res/raw/dragon_tool_aapt2.bin.
 * On Android 10+ execution from app data may be restricted, so an
 * explicit runtime probe is performed and reported (not assumed).
 * This class does NOT build an APK.
 */
public final class DragonToolchainInitializer {

    private static final String ASSET_DIRECTORY = "toolchain";
    private static final String TOOLS_DIRECTORY = "build-tools";
    private static final String LIBS_DIRECTORY = "build-libs";
    private static final long MAX_TOOL_BYTES = 180L * 1024L * 1024L;

    // The exact original D8 archive was split into two raw resources because
    // CodeBox 5 limits the size of one ZIP-imported file to 50 MB.
    private static final String D8_PART1_RAW = "dragon_tool_d8_part1";
    private static final String D8_PART2_RAW = "dragon_tool_d8_part2";
    private static final long AAPT2_EXPECTED_BYTES = 4696624L;
    private static final String AAPT2_RAW = "dragon_tool_aapt2";
    private static final long D8_EXPECTED_BYTES = 63259665L;
    private static final String D8_EXPECTED_SHA256 =
            "6b42d99005a39a2daf5b2ae541d30131f86070ca8662de0d373175502e70b229";

    private static final class Tool {
        final String name;
        final boolean library;
        final String requiredEntry;

        Tool(String name, boolean library, String requiredEntry) {
            this.name = name;
            this.library = library;
            this.requiredEntry = requiredEntry;
        }
    }

    // DEX archives must really contain classes.dex, not only JVM .class files.
    private static final Tool[] TOOLS = {
            new Tool("android.jar", false, "android/app/Activity.class"),
            new Tool("ecj-dex.jar", false,
                    "classes.dex|org/eclipse/jdt/internal/compiler/batch/messages.properties"),
            new Tool("d8.jar", false, "classes.dex"),
            new Tool("ecj.jar", false,
                    "org/eclipse/jdt/core/compiler/batch/BatchCompiler.class"),
            new Tool("apksigner.jar", false, null),
            new Tool("bundletool.jar", false, "classes.dex"),
            new Tool("guava.jar", true, null),
            new Tool("protobuf-java.jar", true, null)
    };

    private DragonToolchainInitializer() { }

    public static final class Result {
        public final int installedCount;
        public final int preservedCount;
        public final int missingAssetsCount;
        public final boolean readyForJavaDex;
        public final boolean aapt2NativeFound;
        public final boolean aapt2LaunchVerified;
        public final boolean bundletoolTrusted;
        public final boolean bundletoolEmbedded;
        public final String details;

        Result(int installed, int preserved, int missing,
               boolean javaDexReady, boolean nativeFound,
               boolean aapt2LaunchVerified, boolean bundletoolTrusted,
               boolean bundletoolEmbedded, String report) {
            this.installedCount = installed;
            this.preservedCount = preserved;
            this.missingAssetsCount = missing;
            this.readyForJavaDex = javaDexReady;
            this.aapt2NativeFound = nativeFound;
            this.aapt2LaunchVerified = aapt2LaunchVerified;
            this.bundletoolTrusted = bundletoolTrusted;
            this.bundletoolEmbedded = bundletoolEmbedded;
            this.details = report;
        }
    }

    /**
     * Extract bundled JAR/DEX archives into private app storage.
     * Never modifies user projects or files outside the app's private storage.
     */
    public static synchronized Result install(Context context) throws IOException {
        return install(context,false);
    }

    static synchronized Result install(Context context,boolean refresh) throws IOException {
        if (context == null) throw new IOException("Отсутствует Context");
        Context app = context.getApplicationContext();
        if (app == null) app = context;

        File toolDir = new File(app.getFilesDir(), TOOLS_DIRECTORY).getCanonicalFile();
        File libDir = new File(app.getFilesDir(), LIBS_DIRECTORY).getCanonicalFile();
        createDirectory(toolDir);
        createDirectory(libDir);

        AssetManager assets = app.getAssets();
        Resources resources = app.getResources();
        String[] listed = assets.list(ASSET_DIRECTORY);
        Set<String> included = new HashSet<String>();
        if (listed != null) included.addAll(Arrays.asList(listed));

        int installed = 0;
        int preserved = 0;
        int missing = 0;
        StringBuilder report = new StringBuilder();
        report.append("CodeBox Dragon — встроенные инструменты\n");
        report.append("Каталог инструментов: ").append(toolDir).append('\n');
        report.append("Каталог библиотек: ").append(libDir).append("\n\n");

        for (Tool tool : TOOLS) {
            File directory = tool.library ? libDir : toolDir;
            File target = new File(directory, tool.name);
            verifySafeTarget(directory, target);

            boolean validExisting = false;
            if (target.isFile()) {
                try {
                    validateArchive(target, tool.requiredEntry);
                    if ("bundletool.jar".equals(tool.name)) {
                        DragonBundletoolIntegrity.requireTrusted(target);
                    }
                    validExisting = true;
                } catch (IOException error) {
                    report.append("! ").append(tool.name)
                            .append(": установленный файл повреждён или несовместим; ")
                            .append("попробуем восстановить\n");
                }
            }

            if(refresh && validExisting && (tool.name.equals("android.jar") ||
                    tool.name.equals("ecj-dex.jar") || tool.name.equals("d8.jar") || tool.name.equals("bundletool.jar"))) {
                validExisting=false;
                report.append("Обновление из APK: ").append(tool.name).append('\n');
            }
            if (validExisting) {
                preserved++;
                report.append("✓ ").append(tool.name)
                        .append(": уже установлен, сохранён");
                if (DragonDexReadOnly.isRuntimeDex(tool.name)) {
                    // Do not trust arbitrary pre-existing JARs: compare SHA-256
                    // with a known digest or the copy embedded in signed APK.
                    try {
                        if (DragonDexReadOnly.sealExistingTrusted(app, target, tool.name)) {
                            report.append("; DEX только для чтения");
                        } else {
                            report.append("; ! DEX пока не защищён: источник не подтверждён");
                        }
                    } catch (IOException readonlyError) {
                        report.append("; ! защита DEX: ")
                                .append(readonlyError.getMessage());
                    }
                }
                report.append('\n');
                continue;
            }

            final boolean hasAsset = included.contains(tool.name);
            final String rawName = rawName(tool.name);
            final int rawId = DragonRaw.id(app, rawName);

            // D8 is too large for CodeBox 5's 50 MB per-file ZIP importer.
            // Only use the split form if a complete D8 asset/raw archive is absent.
            final boolean useSplitD8 = "d8.jar".equals(tool.name)
                    && !hasAsset && rawId == 0;
            final int part1Id = useSplitD8
                    ? DragonRaw.id(app, D8_PART1_RAW) : 0;
            final int part2Id = useSplitD8
                    ? DragonRaw.id(app, D8_PART2_RAW) : 0;
            if (!hasAsset && rawId == 0 && !(part1Id != 0 && part2Id != 0)) {
                missing++;
                report.append("– ").append(tool.name)
                        .append(": отсутствует в assets/toolchain и res/raw/")
                        .append(rawName);
                if (useSplitD8) {
                    report.append(" (части D8: ")
                            .append(part1Id != 0 ? "1 найдена" : "1 отсутствует")
                            .append(", ")
                            .append(part2Id != 0 ? "2 найдена" : "2 отсутствует")
                            .append(')');
                }
                if (target.exists()) report.append("; установленный файл не заменён");
                report.append('\n');
                continue;
            }

            try {
                if (useSplitD8) {
                    // SequenceInputStream reads part1 to EOF and then part2.
                    // No extra 63 MB buffer or temporary copy of the parts.
                    try (InputStream first = DragonRaw.open(app, part1Id);
                         InputStream second = DragonRaw.open(app, part2Id);
                         SequenceInputStream combined = new SequenceInputStream(first, second)) {
                        installOne(combined, tool, directory, target, true);
                    }
                    report.append("✓ d8.jar: восстановлен из двух частей res/raw; ")
                            .append("SHA-256 подтверждён (")
                            .append(target.length()).append(" байт); DEX только для чтения\n");
                } else {
                    final String sourceName = hasAsset ? "assets/toolchain" : "res/raw";
                    try (InputStream source = hasAsset
                            ? assets.open(ASSET_DIRECTORY + "/" + tool.name, AssetManager.ACCESS_STREAMING)
                            : DragonRaw.open(app, rawId)) {
                        installOne(source, tool, directory, target);
                    }
                    report.append("✓ ").append(tool.name)
                            .append(": установлен из ").append(sourceName).append(" (")
                            .append(target.length()).append(" байт)")
                            .append(DragonDexReadOnly.isRuntimeDex(tool.name)
                                    ? "; DEX только для чтения\n" : "\n");
                }
                installed++;
            } catch (IOException error) {
                report.append("✗ ").append(tool.name)
                        .append(": ошибка установки: ").append(error.getMessage()).append('\n');
                throw new IOException(report.toString(), error);
            }
        }

        File jar = new File(toolDir, "android.jar");
        File ecj = new File(toolDir, "ecj-dex.jar");
        File d8 = new File(toolDir, "d8.jar");
        boolean javaDexReady = isValid(jar, "android/app/Activity.class")
                && isValid(ecj, "classes.dex") && isValid(d8, "classes.dex");
        File nativeAapt2 = null;
        if (app.getApplicationInfo() != null
                && app.getApplicationInfo().nativeLibraryDir != null) {
            nativeAapt2 = new File(app.getApplicationInfo().nativeLibraryDir,
                    "libaapt2.so");
        }
        boolean nativeFound = nativeAapt2 != null && isUsableAapt2File(nativeAapt2) && probeAapt2Version(nativeAapt2).startsWith("OK:");
        File executableAapt2 = nativeFound ? nativeAapt2 : new File(toolDir, "aapt2");
        if (!nativeFound) {
            // CodeBox 5 packs arbitrary res/raw files; a .so in res/raw is NOT
            // a native-library installation, so it needs an explicit extraction.
            int rawAapt2Id = resources.getIdentifier(AAPT2_RAW, "raw", app.getPackageName());
            if (rawAapt2Id == 0) {
                report.append("– AAPT2: нет встроенного res/raw/")
                        .append(AAPT2_RAW).append(".bin\n");
            } else {
                try {
                    boolean alreadyValid = isUsableAapt2File(executableAapt2);
                    if (alreadyValid) {
                        preserved++;
                        report.append("✓ AAPT2: ранее извлечён, сохранён\n");
                    } else {
                        try (InputStream in = resources.openRawResource(rawAapt2Id)) {
                            installAapt2(in, toolDir, executableAapt2);
                        }
                        installed++;
                        report.append("✓ AAPT2: извлечён из res/raw (")
                                .append(executableAapt2.length()).append(" байт)\n");
                    }
                } catch (IOException error) {
                    // ECJ and D8 remain usable even if Android forbids AAPT2.
                    report.append("✗ AAPT2: не удалось установить: ")
                            .append(error.getMessage()).append('\n');
                }
            }
        } else {
            report.append("✓ AAPT2: найден в nativeLibraryDir\n");
        }
        boolean aapt2LaunchVerified = false;
        if (isUsableAapt2File(executableAapt2)) {
            String probeResult = probeAapt2Version(executableAapt2);
            aapt2LaunchVerified = probeResult.startsWith("OK:");
            report.append(aapt2LaunchVerified ? "✓ " : "! ")
                    .append("AAPT2 version: ").append(probeResult).append('\n');
        } else {
            report.append("! AAPT2: отсутствует или не является исполняемым ARM64 ELF\n");
        }
        boolean bundletoolTrusted = DragonBundletoolIntegrity.isTrusted(
                new File(toolDir, "bundletool.jar"));
        boolean bundletoolEmbedded = included.contains("bundletool.jar")
                || DragonRaw.id(app, "dragon_tool_bundletool") != 0;
        report.append("\nBundletool DEX установлен / SHA-256 проверен: ")
                .append(bundletoolTrusted ? "ДА" : "НЕТ").append('\n');
        report.append("Bundletool DEX встроен в APK: ")
                .append(bundletoolEmbedded ? "ДА" : "НЕТ").append('\n');
        if (!bundletoolEmbedded) {
            report.append("! При чистой установке без встроенного Bundletool "
                    + "нужен отдельный перенос инструмента.\n");
        }
        report.append("\nECJ + D8 + android.jar: ")
                .append(javaDexReady ? "ГОТОВО" : "НЕ ГОТОВО").append('\n');
        report.append("AAPT2 из nativeLibraryDir: ")
                .append(nativeFound ? "НАЙДЕН" : "НЕ НАЙДЕН").append('\n');
        report.append("AAPT2 запуск: ")
                .append(aapt2LaunchVerified ? "УСПЕХ" : "НЕ ПОДТВЕРЖДЁН").append('\n');
        report.append("Установлено: ").append(installed)
                .append("; сохранено: ").append(preserved)
                .append("; отсутствует в APK: ").append(missing).append('\n');
        if (missing == TOOLS.length && installed == 0 && preserved == 0) {
            report.append("\nВ APK нет встроенных инструментов. Добавьте файлы ")
                    .append("в res/raw/dragon_tool_* или assets/toolchain.\n");
        }
        report.append("Подпись APK и полная сборка ещё не проверялись.\n");
        return new Result(installed, preserved, missing,
                javaDexReady, nativeFound, aapt2LaunchVerified,
                bundletoolTrusted, bundletoolEmbedded, report.toString());
    }

    private static String rawName(String fileName) {
        int dot = fileName.lastIndexOf('.');
        String base = dot < 0 ? fileName : fileName.substring(0, dot);
        return "dragon_tool_" + base.replace('-', '_');
    }

    private static void installOne(InputStream source, Tool tool,
                                   File directory, File target) throws IOException {
        installOne(source, tool, directory, target, false);
    }

    private static void installOne(InputStream source, Tool tool,
                                   File directory, File target,
                                   boolean verifySplitD8) throws IOException {
        MessageDigest digest = null;
        if (verifySplitD8) {
            try {
                digest = MessageDigest.getInstance("SHA-256");
            } catch (NoSuchAlgorithmException error) {
                throw new IOException("SHA-256 недоступен", error);
            }
        }
        File temporary = File.createTempFile(".dragon-tool-", ".tmp", directory);
        File backup = null;
        boolean replaced = false;
        try {
            long total = 0;
            byte[] buffer = new byte[32768];
            try (BufferedInputStream input = new BufferedInputStream(source);
                 FileOutputStream fileOut = new FileOutputStream(temporary);
                 BufferedOutputStream dest = new BufferedOutputStream(fileOut)) {
                // Android 14 DCL: mark newly-created DEX read-only before
                // writing any contents. The already-open FD remains writable.
                DragonDexReadOnly.sealNewArchiveBeforeWrite(temporary, tool.name);
                int n;
                while ((n = input.read(buffer)) != -1) {
                    total += n;
                    if (total > MAX_TOOL_BYTES) {
                        throw new IOException("Превышен предел размера: " + tool.name);
                    }
                    dest.write(buffer, 0, n);
                    if (digest != null) digest.update(buffer, 0, n);
                }
                dest.flush();
                fileOut.getFD().sync();
            }
            validateArchive(temporary, tool.requiredEntry);
            // Verify the exact DEX archive before replacing a working tool.
            // Never allow an ordinary Bundletool JAR to overwrite it.
            if ("bundletool.jar".equals(tool.name)) {
                DragonBundletoolIntegrity.requireTrusted(temporary);
            }
            if ("d8.jar".equals(tool.name)) {
                boolean trusted = total == D8_EXPECTED_BYTES
                        && D8_EXPECTED_SHA256.equals(verifySplitD8
                                ? toHex(digest.digest()) : sha256File(temporary));
                if (!trusted) {
                    throw new IOException("D8 не совпадает с проверенной версией d8.jar");
                }
            }

            // Keep the previous file until the new archive is validated.
            if (target.exists()) {
                verifySafeTarget(directory, target);
                backup = File.createTempFile(".dragon-backup-", ".tmp", directory);
                Files.move(target.toPath(), backup.toPath(),
                        StandardCopyOption.REPLACE_EXISTING);
            }
            try {
                Files.move(temporary.toPath(), target.toPath(),
                        StandardCopyOption.REPLACE_EXISTING);
                replaced = true;
            } catch (IOException moveError) {
                if (backup != null && backup.isFile()) {
                    Files.move(backup.toPath(), target.toPath(),
                            StandardCopyOption.REPLACE_EXISTING);
                }
                throw moveError;
            }
        } finally {
            Files.deleteIfExists(temporary.toPath());
            if (backup != null && replaced) Files.deleteIfExists(backup.toPath());
        }
    }


    /** The extracted AAPT2 is an ARM64 ELF binary, not a Java archive. */
    private static boolean isUsableAapt2File(File file) {
        try {
            if (!file.isFile() || file.length() != AAPT2_EXPECTED_BYTES
                    || !file.canExecute() || Files.isSymbolicLink(file.toPath())) return false;
            validateAapt2Elf(file);
            return true;
        } catch (IOException ignored) {
            return false;
        }
    }

    private static void validateAapt2Elf(File file) throws IOException {
        if (!file.isFile() || file.length() != AAPT2_EXPECTED_BYTES) {
            throw new IOException("Неверный размер AAPT2: " + file.length());
        }
        byte[] header = new byte[20];
        try (FileInputStream input = new FileInputStream(file)) {
            int pos = 0;
            while (pos < header.length) {
                int n = input.read(header, pos, header.length - pos);
                if (n < 0) throw new IOException("AAPT2 ELF обрезан");
                pos += n;
            }
        }
        // ELF64 little endian, e_machine AArch64 = 183 (0x00B7).
        if ((header[0] & 255) != 127 || header[1] != 'E'
                || header[2] != 'L' || header[3] != 'F'
                || (header[4] & 255) != 2 || (header[5] & 255) != 1
                || (header[18] & 255) != 183 || header[19] != 0) {
            throw new IOException("AAPT2 не является ELF64 AArch64");
        }
    }

    private static void installAapt2(InputStream source, File directory, File target)
            throws IOException {
        verifySafeTarget(directory, target);
        File temporary = File.createTempFile(".dragon-aapt2-", ".tmp", directory);
        File backup = null;
        boolean replaced = false;
        try {
            long total = 0;
            try (BufferedInputStream input = new BufferedInputStream(source);
                 FileOutputStream out = new FileOutputStream(temporary)) {
                byte[] buffer = new byte[32768];
                int n;
                while ((n = input.read(buffer)) != -1) {
                    total += n;
                    if (total > AAPT2_EXPECTED_BYTES) {
                        throw new IOException("AAPT2 превышает ожидаемый размер");
                    }
                    out.write(buffer, 0, n);
                }
                out.getFD().sync();
            }
            validateAapt2Elf(temporary);
            if (!temporary.setReadable(true, true)
                    || !temporary.setExecutable(true, true)) {
                throw new IOException("Не удалось установить права на выполнение AAPT2");
            }
            if (target.exists()) {
                verifySafeTarget(directory, target);
                backup = File.createTempFile(".dragon-aapt2-backup-", ".tmp", directory);
                Files.move(target.toPath(), backup.toPath(),
                        StandardCopyOption.REPLACE_EXISTING);
            }
            try {
                Files.move(temporary.toPath(), target.toPath(),
                        StandardCopyOption.REPLACE_EXISTING);
                replaced = true;
            } catch (IOException moveError) {
                if (backup != null && backup.isFile()) {
                    Files.move(backup.toPath(), target.toPath(),
                            StandardCopyOption.REPLACE_EXISTING);
                }
                throw moveError;
            }
        } finally {
            Files.deleteIfExists(temporary.toPath());
            if (backup != null && replaced) Files.deleteIfExists(backup.toPath());
        }
    }

    /** Runs on the existing toolchain worker; never blocks the UI. */
    private static String probeAapt2Version(File aapt2) {
        Process process = null;
        try {
            process = new ProcessBuilder(aapt2.getAbsolutePath(), "version")
                    .redirectErrorStream(true).start();
            if (!process.waitFor(6, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return "тайм-аут запуска";
            }
            int code = process.exitValue();
            byte[] buffer = new byte[4096];
            int n = process.getInputStream().read(buffer);
            String output = n > 0 ? new String(buffer, 0, n, "UTF-8").trim() : "";
            output = output.replace('\n', ' ').replace('\r', ' ');
            if (code == 0) return "OK: " + output;
            return "код " + code + ": " + output;
        } catch (Exception error) {
            return error.getClass().getSimpleName() + ": " + error.getMessage();
        } finally {
            if (process != null) process.destroy();
        }
    }

    private static String sha256File(File archive) throws IOException {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            try (InputStream input = new FileInputStream(archive)) {
                byte[] buffer = new byte[32768];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    sha.update(buffer, 0, count);
                }
            }
            return toHex(sha.digest());
        } catch (NoSuchAlgorithmException error) {
            throw new IOException("SHA-256 недоступен", error);
        }
    }

    private static String toHex(byte[] digest) {
        final char[] alphabet = "0123456789abcdef".toCharArray();
        char[] text = new char[digest.length * 2];
        for (int i = 0; i < digest.length; i++) {
            int value = digest[i] & 0xff;
            text[2 * i] = alphabet[value >>> 4];
            text[2 * i + 1] = alphabet[value & 15];
        }
        return new String(text);
    }

    private static void createDirectory(File directory) throws IOException {
        if (!directory.isDirectory() && !directory.mkdirs()) {
            throw new IOException("Не удалось создать каталог: " + directory);
        }
        if (Files.isSymbolicLink(directory.toPath())) {
            throw new IOException("Недопустимая символическая ссылка: " + directory);
        }
    }

    private static void verifySafeTarget(File parent, File target) throws IOException {
        if (!parent.equals(target.getAbsoluteFile().getParentFile())) {
            throw new IOException("Путь инструмента выходит за пределы каталога");
        }
        if (Files.isSymbolicLink(target.toPath())) {
            throw new IOException("Символическая ссылка вместо инструмента: " + target);
        }
    }

    private static boolean isValid(File archive, String entryName) {
        try {
            validateArchive(archive, entryName);
            return true;
        } catch (IOException ignored) {
            return false;
        }
    }

    private static void validateArchive(File archive, String requiredEntry) throws IOException {
        if (!archive.isFile() || archive.length() < 1024) {
            throw new IOException("JAR отсутствует или слишком мал: " + archive.getName());
        }
        try (ZipFile zip = new ZipFile(archive)) {
            if (zip.size() == 0) throw new IOException("Пустой архив");
            if (requiredEntry != null) {
                // Some tools need both executable DEX and non-code resources.
                // ECJ fails with MissingResourceException without messages.properties.
                for (String entryName : requiredEntry.split("\\|")) {
                    ZipEntry found = zip.getEntry(entryName);
                    if (found == null || found.isDirectory() || found.getSize() == 0) {
                        throw new IOException("В " + archive.getName()
                                + " отсутствует " + entryName);
                    }
                }
            }
        }
    }
}
