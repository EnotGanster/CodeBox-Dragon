package com.example.codeboxtest;

import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.zip.*;

/** Stage 21.5. Restores Stage 21.2 flat-root ZIPs into NEW projects only.
 * Run on a worker thread; serialize with all project/archive writers.
 * projectsDirectory must be a trusted, app-private existing directory. */
public final class DragonProjectRecovery {
    private static final long MAX_BYTES = 2L * 1024 * 1024 * 1024;
    private static final long MAX_ARCHIVE = MAX_BYTES + 64L * 1024 * 1024;
    private static final int MAX_ENTRIES = 25000;
    private static final int MAX_DEPTH = 64;

    private DragonProjectRecovery() { }

    public static final class Result {
        public final File project;
        public final int files;
        public final int entries;
        public final long bytes;
        private Result(File project, int files, int entries, long bytes) {
            this.project = project; this.files = files; this.entries = entries; this.bytes = bytes;
        }
    }

    /** No existing project is overwritten. Throws IOException on invalid input.
     * A successful result means ZIP structure, sizes and CRCs checked, not APK buildability.
     * No executable permissions or symbolic links are restored. */
    public static Result restore(File archive, File projectsDirectory, String newProjectName)
            throws IOException {
        if (archive == null || projectsDirectory == null || newProjectName == null ||
                !newProjectName.matches("[A-Za-z][A-Za-z0-9_]{0,49}"))
            throw new IOException("Недопустимое имя проекта или путь");
        if (Files.isSymbolicLink(archive.toPath()) || !archive.isFile() ||
                archive.length() <= 0 || archive.length() > MAX_ARCHIVE)
            throw new IOException("Недопустимый ZIP-архив");
        if (Files.isSymbolicLink(projectsDirectory.toPath()))
            throw new IOException("Каталог проектов является ссылкой");
        File root = projectsDirectory.getCanonicalFile();
        if (!root.isDirectory()) throw new IOException("Каталог проектов не найден");
        Path target = new File(root, newProjectName).toPath();
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Проект уже существует: " + newProjectName);
        Path stage = Files.createTempDirectory(root.toPath(), ".dragon-restore-");
        boolean published = false;
        try {
            int files = 0, entries = 0;
            long bytes = 0;
            Set<String> seen = new HashSet<String>();
            try (ZipFile zip = new ZipFile(archive)) {
                if (zip.size() <= 0 || zip.size() > MAX_ENTRIES)
                    throw new IOException("Недопустимое количество записей ZIP");
                Enumeration<? extends ZipEntry> all = zip.entries();
                byte[] buffer = new byte[65536];
                while (all.hasMoreElements()) {
                    ZipEntry entry = all.nextElement();
                    if (++entries > MAX_ENTRIES) throw new IOException("Слишком много записей ZIP");
                    String name = safeName(entry);
                    if (!seen.add(name)) throw new IOException("Повторная запись: " + name);
                    Path out = stage.resolve(name).normalize();
                    if (!out.startsWith(stage) || out.equals(stage))
                        throw new IOException("Путь за пределами проекта");
                    long expected = entry.getSize();
                    if (expected < 0 || expected > MAX_BYTES - bytes || entry.getCrc() < 0)
                        throw new IOException("Недопустимый размер или CRC: " + name);
                    if (entry.isDirectory()) {
                        if (expected != 0) throw new IOException("Каталог содержит данные: " + name);
                        Files.createDirectories(out);
                        try (InputStream in = zip.getInputStream(entry)) {
                            if (in.read() != -1 || entry.getCrc() != 0)
                                throw new IOException("Повреждённая запись каталога: " + name);
                        }
                    } else {
                        Files.createDirectories(out.getParent());
                        CRC32 crc = new CRC32();
                        long copied = 0;
                        try (InputStream in = zip.getInputStream(entry);
                             OutputStream dest = new BufferedOutputStream(Files.newOutputStream(out,
                                     StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE))) {
                            int n;
                            while ((n = in.read(buffer)) != -1) {
                                if (n > expected - copied || n > MAX_BYTES - bytes - copied)
                                    throw new IOException("Превышен размер записи: " + name);
                                dest.write(buffer, 0, n);
                                crc.update(buffer, 0, n);
                                copied += n;
                            }
                        }
                        if (copied != expected || crc.getValue() != entry.getCrc())
                            throw new IOException("Ошибка размера или CRC: " + name);
                        bytes += copied;
                        files++;
                    }
                }
            }
            if (files == 0) throw new IOException("В архиве нет файлов проекта");
            if (Files.exists(target, LinkOption.NOFOLLOW_LINKS))
                throw new IOException("Проект уже существует");
            // Same parent; no REPLACE_EXISTING or ATOMIC_MOVE (which may replace).
            Files.move(stage, target);
            published = true;
            return new Result(target.toFile(), files, entries, bytes);
        } catch (IOException | RuntimeException error) {
            try { deleteStage(stage); } catch (IOException cleanup) { error.addSuppressed(cleanup); }
            if (error instanceof IOException) throw (IOException) error;
            throw new IOException("Не удалось восстановить проект", error);
        } finally {
            if (!published && Files.exists(stage, LinkOption.NOFOLLOW_LINKS)) {
                try { deleteStage(stage); } catch (IOException ignored) { }
            }
        }
    }

    private static String safeName(ZipEntry entry) throws IOException {
        String name = entry.getName();
        if (name == null || name.isEmpty() || name.startsWith("/") ||
                name.indexOf('\\') >= 0 || name.indexOf(':') >= 0 || name.length() > 4096)
            throw new IOException("Небезопасный путь ZIP");
        if (entry.isDirectory()) name = name.substring(0, name.length() - 1);
        String[] parts = name.split("/", -1);
        if (parts.length > MAX_DEPTH) throw new IOException("Слишком глубокий путь ZIP");
        for (String part : parts) {
            if (part.isEmpty() || part.equals(".") || part.equals(".."))
                throw new IOException("Небезопасный сегмент ZIP: " + name);
            for (int i = 0; i < part.length(); i++) {
                if (Character.isISOControl(part.charAt(i)))
                    throw new IOException("Управляющий символ в имени ZIP");
            }
        }
        return name;
    }

    private static void deleteStage(Path stage) throws IOException {
        Files.walkFileTree(stage, new SimpleFileVisitor<Path>() {
            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.delete(file); return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult postVisitDirectory(Path dir, IOException error) throws IOException {
                if (error != null) throw error;
                Files.delete(dir); return FileVisitResult.CONTINUE;
            }
        });
    }
}
