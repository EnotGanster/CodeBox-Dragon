package com.example.codeboxtest;

import android.content.Context;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Experimental offline assembler for an UNSIGNED Android App Bundle container.
 * It takes the validated base-module.zip from DragonAabModuleBuilder and uses
 * the documented AAB module path layout and BundleConfig protobuf schema.
 *
 * IMPORTANT: This is NOT a substitute for bundletool validation or JAR/CMS
 * signing. The output must not be treated as a publishable bundle before
 * the official bundletool checks and JAR signature succeed on the device.
 *
 * Does not alter the working APK builder, its signing key, or the project.
 */
public final class DragonAabArchiveBuilder {
    private static final long MAX_MODULE_BYTES = 450L * 1024L * 1024L;
    private static final long MAX_UNCOMPRESSED = 450L * 1024L * 1024L;
    private static final int MAX_ENTRIES = 25000;
    private static final int MAX_NAME_LENGTH = 512;
    // This is a compatibility-format identifier, not a claim that bundletool
    // executed. Official validation of the resulting container is required.
    private static final String FORMAT_VERSION = "1.18.2";

    private DragonAabArchiveBuilder() { }

    public static final class Result {
        public final boolean success;
        public final String stage;
        public final String details;
        public final File unsignedBundle;

        Result(boolean success, String stage, String details, File unsignedBundle) {
            this.success = success;
            this.stage = stage;
            this.details = details;
            this.unsignedBundle = unsignedBundle;
        }
    }

    /** Must be called from a worker thread. */
    public static Result assemble(Context context, File baseModule) {
        StringBuilder log = new StringBuilder("CODEBOX DRAGON — КОНТЕЙНЕР AAB (НЕ ПОДПИСАН)\n\n");
        String stage = "Входной модуль";
        File pending = null;
        try {
            if (context == null || baseModule == null) {
                throw new IOException("Не указан Context или base-module.zip");
            }
            Context app = context.getApplicationContext();
            if (app == null) app = context;
            File outputRoot = new File(app.getFilesDir(), "build-output").getCanonicalFile();
            File original = baseModule.getAbsoluteFile();
            File folder = original.getParentFile();
            if (folder == null) throw new IOException("Не задан каталог базового модуля");
            File safeFolder = folder.getCanonicalFile();
            if (!safeFolder.isDirectory() || !outputRoot.equals(safeFolder.getParentFile())
                    || Files.isSymbolicLink(folder.toPath())
                    || !safeFolder.getName().matches("[A-Za-z][A-Za-z0-9_]{0,49}")) {
                throw new IOException("Модуль должен принадлежать проекту Dragon/build-output");
            }
            if (Files.isSymbolicLink(original.toPath())
                    || !original.getCanonicalFile().equals(original)
                    || !original.getName().equals(safeFolder.getName() + "-base-module.zip")) {
                throw new IOException("Неверный или небезопасный путь base-module.zip");
            }
            if (!original.isFile() || original.length() < 100
                    || original.length() > MAX_MODULE_BYTES) {
                throw new IOException("Отсутствует модуль либо превышен лимит его размера");
            }
            log.append("Проект: ").append(safeFolder.getName()).append('\n');
            log.append("Исходный модуль: ").append(original.length()).append(" байт\n");
            log.append("Режим: локальная компоновка, без Bundletool и подписи\n\n");

            File output = new File(safeFolder, safeFolder.getName() + "-unsigned.aab");
            if (Files.isSymbolicLink(output.toPath())) {
                throw new IOException("Результат является символической ссылкой");
            }
            pending = File.createTempFile(".dragon-aab-", ".tmp", safeFolder);

            stage = "Компоновка контейнера AAB";
            int entryCount = buildArchive(original, pending, log);
            stage = "Проверка структуры AAB";
            verifyArchive(pending, entryCount);
            Files.move(pending.toPath(), output.toPath(), StandardCopyOption.REPLACE_EXISTING);
            pending = null;
            log.append("\n=== РЕЗУЛЬТАТ ===\n");
            log.append("Создано записей: ").append(entryCount + 1).append('\n');
            log.append("Файл: ").append(output.getAbsolutePath()).append('\n');
            log.append("Размер: ").append(output.length()).append(" байт\n\n");
            log.append("УСПЕХ: структура неподписанного контейнера AAB создана.\n");
            log.append("НЕ ЗАВЕРШЕНО: обязательны проверка bundletool, JAR/CMS-подпись,");
            log.append(" контроль подписи и экспорт. В Google Play пока НЕ загружать.");
            return new Result(true, "Структура готова", log.toString(), output);
        } catch (Throwable error) {
            log.append("\nОШИБКА (этап ").append(stage).append("): ").append(error.toString());
            if (error.getCause() != null) log.append("\nПричина: ").append(error.getCause());
            return new Result(false, stage, log.toString(), null);
        } finally {
            if (pending != null) pending.delete();
        }
    }

    private static int buildArchive(File module, File target, StringBuilder log)
            throws IOException {
        Set<String> names = new HashSet<String>();
        boolean manifestFound = false;
        boolean resourcesFound = false;
        boolean dexFound = false;
        int count = 0;
        long total = 0;
        byte[] buffer = new byte[65536];

        try (ZipFile inputZip = new ZipFile(module);
             ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(
                     new FileOutputStream(target)))) {
            // BundleConfig.proto: BundleConfig.bundletool = field 1 (message);
            // Bundletool.version = field 2 (string). No protobuf JAR required.
            byte[] config = makeBundleConfig();
            ZipEntry configEntry = new ZipEntry("BundleConfig.pb");
            zip.putNextEntry(configEntry);
            zip.write(config);
            zip.closeEntry();
            names.add("BundleConfig.pb");
            log.append("BundleConfig.pb: ").append(config.length).append(" байт\n");

            Enumeration<? extends ZipEntry> items = inputZip.entries();
            while (items.hasMoreElements()) {
                ZipEntry entry = items.nextElement();
                if (entry.isDirectory()) continue;
                String name = entry.getName();
                if (!safeName(name) || !allowedModulePath(name)) {
                    throw new IOException("Неожиданный путь в модуле: " + name);
                }
                if (!names.add("base/" + name)) {
                    throw new IOException("Повторная запись в модуле: " + name);
                }
                if (++count > MAX_ENTRIES) throw new IOException("Слишком много записей ZIP");
                if (entry.getSize() < 0 || entry.getSize() > MAX_UNCOMPRESSED
                        || total > MAX_UNCOMPRESSED - entry.getSize()) {
                    throw new IOException("Ресурсы превышают лимит: " + name);
                }
                total += entry.getSize();
                if (name.equals("manifest/AndroidManifest.xml")) {
                    manifestFound = true;
                    checkNotEmpty(inputZip, entry);
                } else if (name.equals("resources.pb")) {
                    resourcesFound = true;
                    checkNotEmpty(inputZip, entry);
                } else if (name.equals("dex/classes.dex")) {
                    dexFound = true;
                    checkDex(inputZip, entry);
                }
                zip.putNextEntry(new ZipEntry("base/" + name));
                long copied = 0;
                try (InputStream stream = new BufferedInputStream(inputZip.getInputStream(entry))) {
                    int n;
                    while ((n = stream.read(buffer)) != -1) {
                        if (copied > MAX_UNCOMPRESSED - n) {
                            throw new IOException("Распакованный ZIP слишком велик");
                        }
                        copied += n;
                        zip.write(buffer, 0, n);
                    }
                }
                zip.closeEntry();
                if (copied != entry.getSize()) {
                    throw new IOException("ZIP-элемент повреждён: " + name);
                }
            }
        }
        if (!manifestFound || !resourcesFound || !dexFound) {
            throw new IOException("В base-module.zip должны быть manifest, resources.pb и classes.dex");
        }
        log.append("Файлов модуля: ").append(count).append('\n');
        return count;
    }

    private static void verifyArchive(File archive, int expectedModuleCount)
            throws IOException {
        int count = 0;
        boolean manifest = false, resources = false, dex = false, config = false;
        Set<String> names = new HashSet<String>();
        byte[] buffer = new byte[65536];
        try (ZipFile zip = new ZipFile(archive)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory()) continue;
                String name = entry.getName();
                if (!safeName(name) || !names.add(name)) {
                    throw new IOException("Небезопасный или повторный ZIP-путь: " + name);
                }
                ++count;
                if (name.equals("BundleConfig.pb")) {
                    config = true;
                    byte[] actual = new byte[(int) entry.getSize()];
                    if (actual.length > 512 || actual.length == 0) {
                        throw new IOException("Неверный BundleConfig.pb");
                    }
                    try (InputStream in = zip.getInputStream(entry)) {
                        readExact(in, actual);
                        if (in.read() != -1) throw new IOException("Ошибка чтения BundleConfig.pb");
                    }
                    if (!Arrays.equals(actual, makeBundleConfig())) {
                        throw new IOException("BundleConfig.pb не прошёл проверку");
                    }
                } else if (name.startsWith("base/")) {
                    String path = name.substring(5);
                    if (!allowedModulePath(path)) {
                        throw new IOException("Лишний путь в AAB: " + name);
                    }
                    if (path.equals("manifest/AndroidManifest.xml")) manifest = true;
                    if (path.equals("resources.pb")) resources = true;
                    if (path.equals("dex/classes.dex")) {
                        dex = true;
                        checkDex(zip, entry);
                    }
                    try (InputStream in = zip.getInputStream(entry)) {
                        while (in.read(buffer) != -1) { /* CRC verification */ }
                    }
                } else {
                    throw new IOException("Лишний элемент AAB: " + name);
                }
            }
        }
        if (!config || !manifest || !resources || !dex || count != expectedModuleCount + 1) {
            throw new IOException("Отсутствует обязательный элемент контейнера AAB");
        }
    }

    /** Generated proto3 wire format, without an additional protobuf runtime. */
    private static byte[] makeBundleConfig() throws IOException {
        byte[] version = FORMAT_VERSION.getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream tool = new ByteArrayOutputStream();
        writeField(tool, 2, version); // Bundletool.version = 2
        ByteArrayOutputStream bundle = new ByteArrayOutputStream();
        writeField(bundle, 1, tool.toByteArray()); // BundleConfig.bundletool = 1
        return bundle.toByteArray();
    }

    private static void writeField(ByteArrayOutputStream output, int field, byte[] content) {
        writeVarint(output, (field << 3) | 2);
        writeVarint(output, content.length);
        output.write(content, 0, content.length);
    }

    private static void writeVarint(ByteArrayOutputStream out, int value) {
        while ((value & ~0x7f) != 0) {
            out.write((value & 0x7f) | 0x80);
            value >>>= 7;
        }
        out.write(value);
    }

    private static void checkNotEmpty(ZipFile zip, ZipEntry entry) throws IOException {
        if (entry.getSize() <= 0) throw new IOException("Пустой файл: " + entry.getName());
        try (InputStream in = zip.getInputStream(entry)) {
            if (in.read() < 0) throw new IOException("Пустой ZIP-элемент");
        }
    }

    private static void checkDex(ZipFile zip, ZipEntry entry) throws IOException {
        if (entry.getSize() < 8) throw new IOException("Короткий classes.dex");
        byte[] magic = new byte[8];
        try (InputStream in = zip.getInputStream(entry)) { readExact(in, magic); }
        if (magic[0] != 'd' || magic[1] != 'e' || magic[2] != 'x'
                || magic[3] != '\n' || magic[7] != 0) {
            throw new IOException("Некорректная сигнатура classes.dex");
        }
    }

    private static void readExact(InputStream input, byte[] target) throws IOException {
        int pos = 0;
        while (pos < target.length) {
            int n = input.read(target, pos, target.length - pos);
            if (n < 0) throw new IOException("Обнаружен обрезанный ZIP-элемент");
            pos += n;
        }
    }

    private static boolean safeName(String name) {
        if (name == null || name.length() == 0 || name.length() > MAX_NAME_LENGTH
                || name.startsWith("/") || name.indexOf('\\') >= 0 || name.indexOf(':') >= 0
                || name.indexOf('\0') >= 0) return false;
        for (String part : name.split("/", -1)) {
            if (part.length() == 0 || part.equals(".") || part.equals("..")) return false;
        }
        return true;
    }

    private static boolean allowedModulePath(String path) {
        return path.equals("manifest/AndroidManifest.xml") || path.equals("resources.pb")
                || path.equals("dex/classes.dex") || path.matches("dex/classes([2-9]|[1-9][0-9]+)\\.dex")
                || path.startsWith("res/") || path.startsWith("assets/")
                || path.startsWith("lib/") || path.startsWith("root/")
                || path.equals("native.pb") || path.equals("assets.pb");
    }
}
