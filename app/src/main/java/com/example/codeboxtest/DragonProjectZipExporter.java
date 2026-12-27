package com.example.codeboxtest;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Comparator;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Safely exports a CodeBox Dragon project into a conventional ZIP archive.
 *
 * The archive contains the project's relative files (e.g. app/src/main/...)
 * without an enclosing project-name folder, ready for ZIP project import.
 * Build caches and VCS metadata are excluded. Symbolic links are rejected.
 *
 * Run export() on a worker thread; do not call it on the Android UI thread.
 * This class does not touch signing keys, app data, or any other project.
 */
public final class DragonProjectZipExporter {

    private static final int BUFFER_BYTES = 64 * 1024;
    private static final int MAX_ENTRIES = 30_000;
    private static final long MAX_SINGLE_FILE_BYTES = 512L * 1024L * 1024L;
    private static final long MAX_TOTAL_FILE_BYTES = 2L * 1024L * 1024L * 1024L;

    private DragonProjectZipExporter() {
    }

    /** A callback invoked on the calling (worker) thread after each file. */
    public interface ProgressListener {
        void onFileSaved(String relativePath, int completedFiles, long completedBytes);
    }

    public static final class Result {
        public final File archive;
        public final int files;
        public final int directories;
        public final long sourceBytes;
        public final long archiveBytes;

        private Result(File archive, int files, int directories,
                       long sourceBytes, long archiveBytes) {
            this.archive = archive;
            this.files = files;
            this.directories = directories;
            this.sourceBytes = sourceBytes;
            this.archiveBytes = archiveBytes;
        }
    }

    /** Export the complete project source to a ZIP, atomically if supported. */
    public static Result export(File projectDirectory, File destinationZip)
            throws IOException {
        return export(projectDirectory, destinationZip, null);
    }

    /**
     * Export to an external ZIP file; replaces an existing destination only
     * after the entire temporary archive is written successfully.
     */
    public static Result export(File projectDirectory, File destinationZip,
                                ProgressListener progress) throws IOException {
        if (projectDirectory == null || destinationZip == null) {
            throw new IOException("Не указана папка проекта или путь ZIP.");
        }

        Path givenRoot = projectDirectory.toPath();
        if (Files.isSymbolicLink(givenRoot) || !Files.isDirectory(givenRoot)) {
            throw new IOException("Папка проекта недоступна или является ссылкой.");
        }
        Path root = givenRoot.toRealPath(LinkOption.NOFOLLOW_LINKS);

        File parent = destinationZip.getAbsoluteFile().getParentFile();
        if (parent == null || (!parent.isDirectory() && !parent.mkdirs())) {
            throw new IOException("Нельзя создать папку для ZIP-архива.");
        }
        if (!parent.isDirectory()) {
            throw new IOException("Папка экспорта недоступна.");
        }
        if (Files.isSymbolicLink(destinationZip.toPath())) {
            throw new IOException("Путь ZIP не может быть символической ссылкой.");
        }
        Path target = destinationZip.getCanonicalFile().toPath();
        if (target.startsWith(root)) {
            throw new IOException("Сохраняйте ZIP вне папки исходного проекта.");
        }
        if (Files.isDirectory(target)) {
            throw new IOException("Вместо ZIP-файла выбрана папка.");
        }

        File temporary = File.createTempFile("dragon-project-", ".zip.tmp", parent);
        boolean committed = false;
        Stats stats = new Stats();
        try {
            try (ZipOutputStream zip = new ZipOutputStream(
                    new BufferedOutputStream(new FileOutputStream(temporary)))) {
                addDirectoryContents(root, root, zip, stats, progress);
            }
            if (stats.files == 0) {
                throw new IOException("В проекте нет файлов для экспорта.");
            }
            try {
                Files.move(temporary.toPath(), target,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporary.toPath(), target,
                        StandardCopyOption.REPLACE_EXISTING);
            }
            committed = true;
            return new Result(target.toFile(), stats.files, stats.directories,
                    stats.bytes, Files.size(target));
        } finally {
            if (!committed && temporary.exists()) {
                // Never delete the old destination when an export fails.
                temporary.delete();
            }
        }
    }

    private static void addDirectoryContents(Path root, Path folder,
                                             ZipOutputStream zip, Stats stats,
                                             ProgressListener progress)
            throws IOException {
        File[] children = folder.toFile().listFiles();
        if (children == null) {
            throw new IOException("Не удалось прочитать папку: " + folder);
        }
        Arrays.sort(children, new Comparator<File>() {
            @Override
            public int compare(File first, File second) {
                int byName = first.getName().compareToIgnoreCase(second.getName());
                return byName != 0 ? byName : first.getName().compareTo(second.getName());
            }
        });

        for (File child : children) {
            Path path = child.toPath();
            if (Files.isSymbolicLink(path)) {
                throw new IOException("Ссылка в проекте: " + child.getName());
            }
            if (!path.toRealPath(LinkOption.NOFOLLOW_LINKS).startsWith(root)) {
                throw new IOException("Файл находится за пределами проекта: " + child);
            }
            if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
                if (isGeneratedFolder(root.relativize(path))) {
                    continue;
                }
                String relative = zipPath(root, path) + "/";
                incrementEntries(stats);
                ZipEntry entry = new ZipEntry(relative);
                entry.setTime(child.lastModified());
                zip.putNextEntry(entry);
                zip.closeEntry();
                stats.directories++;
                addDirectoryContents(root, path, zip, stats, progress);
            } else if (Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                addFile(root, path, zip, stats, progress);
            } else {
                throw new IOException("Неподдерживаемый объект в проекте: " + child);
            }
        }
    }

    private static void addFile(Path root, Path path,
                                ZipOutputStream zip, Stats stats,
                                ProgressListener progress) throws IOException {
        long size = Files.size(path);
        String name = zipPath(root, path);
        if (size > MAX_SINGLE_FILE_BYTES || size > MAX_TOTAL_FILE_BYTES - stats.bytes) {
            throw new IOException("Превышен лимит размера проекта или файла: " + name);
        }
        incrementEntries(stats);
        ZipEntry entry = new ZipEntry(name);
        entry.setTime(path.toFile().lastModified());
        zip.putNextEntry(entry);
        long written = 0L;
        byte[] buffer = new byte[BUFFER_BYTES];
        try (BufferedInputStream input = new BufferedInputStream(
                new FileInputStream(path.toFile()))) {
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (written + count > MAX_SINGLE_FILE_BYTES
                        || written + count > MAX_TOTAL_FILE_BYTES - stats.bytes) {
                    throw new IOException("Файл вырос сверх лимита: " + name);
                }
                zip.write(buffer, 0, count);
                written += count;
            }
        }
        zip.closeEntry();
        if (written != size) {
            throw new IOException("Файл изменился во время экспорта: " + name);
        }
        stats.files++;
        stats.bytes += written;
        if (progress != null) {
            progress.onFileSaved(name, stats.files, stats.bytes);
        }
    }

    private static String zipPath(Path root, Path path) throws IOException {
        String relative = root.relativize(path).toString()
                .replace(File.separatorChar, '/');
        if (relative.length() == 0 || relative.length() > 4096
                || relative.indexOf('\\') >= 0
                || relative.indexOf('\n') >= 0
                || relative.indexOf('\r') >= 0) {
            throw new IOException("Неподдерживаемое имя файла: " + relative);
        }
        return relative;
    }

    private static boolean isGeneratedFolder(Path relative) {
        String name = relative.getFileName().toString();
        if (".git".equals(name) || ".gradle".equals(name)) return true;
        if (!"build".equals(name) && !"build-output".equals(name) && !".cxx".equals(name))
            return false;
        // A package or asset inside a module source set may also be named build.
        for (Path segment : relative) {
            if ("src".equals(segment.toString())) return false;
        }
        return true;
    }

    private static void incrementEntries(Stats stats) throws IOException {
        if (++stats.entries > MAX_ENTRIES) {
            throw new IOException("Слишком много объектов для одного ZIP (максимум 30000).");
        }
    }

    private static final class Stats {
        int entries;
        int files;
        int directories;
        long bytes;
    }
}
