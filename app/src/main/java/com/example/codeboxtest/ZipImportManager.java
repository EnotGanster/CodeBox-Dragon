package com.example.codeboxtest;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Safe import of a ZIP archive into an existing CodeBox Dragon project.
 *
 * The default mode keeps existing files. The explicit overwrite mode backs up
 * original files before replacing them. The archive is completely unpacked
 * and checked in a private temporary folder before touching the project.
 *
 * Import must be executed on a worker thread (MainActivity already does this).
 */
public final class ZipImportManager {
    private static final int MAX_ENTRIES = 3000;
    private static final int MAX_FOLDERS = 12000;
    private static final int MAX_DEPTH = 40;
    private static final int MAX_PATH_LENGTH = 1024;
    private static final long MAX_TOTAL_BYTES = 200L * 1024 * 1024;
    private static final long MAX_FILE_BYTES = 50L * 1024 * 1024;
    private static final int BUFFER_SIZE = 8192;

    private final Context context;

    public ZipImportManager(Context context) {
        if (context == null) throw new IllegalArgumentException("Context отсутствует");
        Context application = context.getApplicationContext();
        this.context = application != null ? application : context;
    }

    /** Compatibility with the original MainActivity: never overwrite files. */
    public int extractZip(Uri uri, File project) throws IOException {
        return extractZip(uri, project, false);
    }

    /**
     * MainActivity Stage 17.1 detects this exact signature via reflection.
     * Returns the number of files added or replaced (skipped files are excluded).
     */
    public int extractZip(Uri uri, File project, boolean overwrite) throws IOException {
        return extractZipDetailed(uri, project, overwrite).imported;
    }

    /** Detailed counts for a future progress/results screen. */
    public static final class ImportResult {
        public final int added;
        public final int replaced;
        public final int skipped;
        public final int imported;
        File checkpoint;

        private ImportResult(int added, int replaced, int skipped) {
            this.added = added;
            this.replaced = replaced;
            this.skipped = skipped;
            this.imported = added + replaced;
        }
    }

    /**
     * Extract into cache, validate everything, then apply changes.
     * If applying a file fails, changes from this import are rolled back.
     * On a rollback failure the backup directory is deliberately preserved.
     */
    public ImportResult extractZipDetailed(Uri uri, File project, boolean overwrite)
            throws IOException {
        if (uri == null || project == null) {
            throw new IOException("Не указан архив или проект");
        }
        final File root = validateProject(project);
        final File cache = context.getCacheDir();
        if (cache == null || (!cache.isDirectory() && !cache.mkdirs())) {
            throw new IOException("Недоступен временный каталог приложения");
        }

        try(InputStream input=context.getContentResolver().openInputStream(uri)){
            return extractStream(input,root,cache,context.getFilesDir(),overwrite);
        }
    }

    static ImportResult extractStream(InputStream input,File root,File cache,File files,boolean overwrite)
            throws IOException {
        return extractStream(input,root,cache,files,overwrite,false);
    }
    static ImportResult extractStream(InputStream input,File root,File cache,File files,boolean overwrite,boolean github)throws IOException{
        final Path work = Files.createTempDirectory(cache.toPath(), "dragon-zip-");
        final File staged = work.resolve("content").toFile();
        final File backups = work.resolve("backups").toFile();
        boolean keepBackups = false;
        try {
            if (!staged.mkdirs() || !backups.mkdirs()) {
                throw new IOException("Не удалось подготовить временный каталог ZIP");
            }
            StagedArchive archive = stageArchive(input, staged);
            File content = projectRoot(staged, archive,github);
            // No project files have been changed at this point.
            preflight(root, archive);
            File checkpoint=null;
            File index=new File(content,DragonPatch.INDEX);
            if(index.isFile()) {
                if(!overwrite) throw new IOException("Для обновления ZIP выберите замену файлов с резервной копией");
                archive.files.removeIf(entry->entry.name.equals(DragonPatch.INDEX));
                Set<String> paths=new HashSet<>();
                for(EntryFile e:archive.files) paths.add(e.name);
                DragonPatch.validate(root,content,paths);
                checkpoint=DragonCheckpoint.create(files,root);
                DragonPatch.validate(root,content,paths);
            }
            ImportResult result=apply(root, content, backups, archive, overwrite);
            result.checkpoint=checkpoint;
            return result;
        } catch (RollbackFailedException failure) {
            keepBackups = true;
            throw new IOException("Импорт прерван, восстановление завершено не полностью. "
                    + "Резервные копии сохранены в: " + work.toFile().getAbsolutePath()
                    + ". Причина: " + failure.getMessage(), failure);
        } finally {
            if (!keepBackups) deleteTreeQuietly(work.toFile());
        }
    }

    private File validateProject(File project) throws IOException {
        File rawRoot = new File(context.getFilesDir(), "projects");
        if (Files.isSymbolicLink(rawRoot.toPath())) {
            throw new IOException("Каталог проектов является символической ссылкой");
        }
        File root = rawRoot.getCanonicalFile();
        File target = project.getCanonicalFile();
        if (!root.isDirectory() || !root.equals(target.getParentFile())
                || !target.isDirectory() || Files.isSymbolicLink(project.toPath())
                || Files.isSymbolicLink(target.toPath())) {
            throw new IOException("Недопустимый каталог проекта");
        }
        return target;
    }

    private static final class EntryFile {
        final String name;

        EntryFile(String name) {
            this.name = name;
        }
    }

    private static final class StagedArchive {
        final List<EntryFile> files = new ArrayList<EntryFile>();
        final Set<String> folders = new HashSet<String>();
    }

    // Preserve relative paths for partial imports. Strip only an unambiguous project wrapper.
    private static File projectRoot(File stage, StagedArchive archive,boolean github) throws IOException {
        final String manifest = "app/src/main/AndroidManifest.xml";
        String prefix = null;
        if (archive.files.isEmpty()) throw new IOException("ZIP не содержит файлов");
        if(github){
            String first=archive.files.get(0).name;
            int slash=first.indexOf('/');
            if(slash<1)throw new IOException("Нет корневой папки архива GitHub");
            prefix=first.substring(0,slash+1);
        }else for (EntryFile item : archive.files) {
            if (item.name.equals(manifest) || item.name.endsWith("/" + manifest)) {
                if (prefix != null) throw new IOException("В ZIP несколько проектов. Выберите один проект.");
                prefix = item.name.substring(0, item.name.length() - manifest.length());
            }
        }
        if (prefix == null || prefix.isEmpty()) return stage;
        for (int i = 0; i < archive.files.size(); ++i) {
            String path = archive.files.get(i).name;
            if (!path.startsWith(prefix))
                throw new IOException("Есть файлы вне папки проекта: " + path);
            archive.files.set(i, new EntryFile(path.substring(prefix.length())));
        }
        Set<String> relative = new HashSet<String>();
        for (String path : archive.folders) {
            if (prefix.startsWith(path + "/")) continue;
            if (!path.startsWith(prefix)) throw new IOException("Есть папка вне проекта: " + path);
            relative.add(path.substring(prefix.length()));
        }
        archive.folders.clear();
        archive.folders.addAll(relative);
        return new File(stage, prefix);
    }

    static File inspect(InputStream in,File stage)throws IOException {
        StagedArchive archive=stageArchive(in,stage);
        return projectRoot(stage,archive,false);
    }
    private static StagedArchive stageArchive(InputStream input, File stage) throws IOException {
        StagedArchive archive = new StagedArchive();
        Set<String> seen = new HashSet<String>();
        long total = 0;
        int entries = 0;
        byte[] buffer = new byte[BUFFER_SIZE];

        {
            if (input == null) throw new IOException("Не удалось открыть ZIP");
            try (ZipInputStream zip = new ZipInputStream(input)) {
                ZipEntry entry;
                while ((entry = zip.getNextEntry()) != null) {
                    if (++entries > MAX_ENTRIES) {
                        throw new IOException("Слишком много элементов в ZIP (максимум "
                                + MAX_ENTRIES + ")");
                    }
                    String name = normalize(entry.getName());
                    if (!seen.add(name)) {
                        throw new IOException("Повторяющийся путь в ZIP: " + name);
                    }
                    addFolderNames(archive.folders, name, entry.isDirectory());
                    if (archive.folders.size() > MAX_FOLDERS) {
                        throw new IOException("Слишком много вложенных каталогов в ZIP");
                    }
                    File outputFile = new File(stage, name);
                    if (entry.isDirectory()) {
                        if (zip.read() != -1) throw new IOException("Данные в записи каталога ZIP");
                        if (outputFile.isFile()
                                || (!outputFile.isDirectory() && !outputFile.mkdirs())) {
                            throw new IOException("Конфликт папки в ZIP: " + name);
                        }
                    } else {
                        File parent = outputFile.getParentFile();
                        if (!parent.isDirectory() && !parent.mkdirs()) {
                            throw new IOException("Конфликт пути в ZIP: " + name);
                        }
                        if (outputFile.exists()) {
                            throw new IOException("Конфликт файла и каталога в ZIP: " + name);
                        }
                        long fileBytes = 0;
                        try (FileOutputStream out = new FileOutputStream(outputFile)) {
                            int n;
                            while ((n = zip.read(buffer)) != -1) {
                                if (n == 0) continue;
                                fileBytes += n;
                                total += n;
                                if (fileBytes > MAX_FILE_BYTES) throw new IOException("Файл больше 50 МиБ: " + name);
                                if (total > MAX_TOTAL_BYTES) {
                                    throw new IOException("Превышен лимит ZIP после распаковки (200 МиБ)");
                                }
                                out.write(buffer, 0, n);
                            }
                            out.getFD().sync();
                        }
                        archive.files.add(new EntryFile(name));
                    }
                    zip.closeEntry();
                }
            }
        }
        return archive;
    }

    private static void addFolderNames(Set<String> folders, String name, boolean directory) {
        String[] parts = name.split("/");
        int count = directory ? parts.length : parts.length - 1;
        StringBuilder path = new StringBuilder();
        for (int i = 0; i < count; ++i) {
            if (i > 0) path.append('/');
            path.append(parts[i]);
            folders.add(path.toString());
        }
    }

    private static void preflight(File root, StagedArchive archive) throws IOException {
        for (String directory : archive.folders) {
            File dest = resolve(root, directory);
            checkExistingParents(root, dest);
            if (exists(dest) && !dest.isDirectory()) {
                throw new IOException("Ожидалась папка, но найден файл: " + directory);
            }
        }
        for (EntryFile entry : archive.files) {
            File dest = resolve(root, entry.name);
            checkExistingParents(root, dest);
            if (exists(dest) && !dest.isFile()) {
                throw new IOException("Нельзя заменить папку файлом: " + entry.name);
            }
        }
    }

    private static final class Change {
        final File destination;
        final File backup;

        Change(File destination, File backup) {
            this.destination = destination;
            this.backup = backup;
        }
    }

    private static final class RollbackFailedException extends IOException {
        private static final long serialVersionUID=1L;
        RollbackFailedException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private static ImportResult apply(File root, File staged, File backupDir,
                               StagedArchive archive, boolean overwrite) throws IOException {
        List<String> dirs = new ArrayList<String>(archive.folders);
        Collections.sort(dirs, new Comparator<String>() {
            @Override public int compare(String a, String b) {
                int depthA = depth(a);
                int depthB = depth(b);
                if (depthA != depthB) return depthA < depthB ? -1 : 1;
                return a.compareTo(b);
            }
        });
        List<File> createdFolders = new ArrayList<File>();
        List<Change> changes = new ArrayList<Change>();
        int added = 0;
        int replaced = 0;
        int skipped = 0;
        try {
            for (String name : dirs) {
                File dest = resolve(root, name);
                checkExistingParents(root, dest);
                if (exists(dest)) {
                    if (!dest.isDirectory()) {
                        throw new IOException("Путь больше не является папкой: " + name);
                    }
                } else {
                    if (!dest.mkdir()) throw new IOException("Не удалось создать папку: " + name);
                    createdFolders.add(dest);
                }
            }

            int index = 0;
            for (EntryFile entry : archive.files) {
                File dest = resolve(root, entry.name);
                checkExistingParents(root, dest);
                if (!dest.getParentFile().isDirectory()) {
                    throw new IOException("Не найдена родительская папка: " + entry.name);
                }
                if (exists(dest) && !dest.isFile()) {
                    throw new IOException("Не файл: " + entry.name);
                }
                if (exists(dest) && !overwrite) {
                    skipped++;
                    continue;
                }

                File stagedFile = new File(staged, entry.name);
                File temporary = null;
                try {
                    // A temporary sibling permits an atomic rename inside the project.
                    temporary = Files.createTempFile(dest.getParentFile().toPath(),
                            ".dragon-import-", ".tmp").toFile();
                    Files.copy(stagedFile.toPath(), temporary.toPath(),
                            StandardCopyOption.REPLACE_EXISTING);
                    if (exists(dest)) {
                        File backup = new File(backupDir, "original-" + (++index) + ".bak");
                        Files.copy(dest.toPath(), backup.toPath(),
                                StandardCopyOption.COPY_ATTRIBUTES);
                        // Register BEFORE publishing, so failures trigger restoration.
                        changes.add(new Change(dest, backup));
                        publish(temporary, dest, true);
                        replaced++;
                    } else {
                        publish(temporary, dest, false);
                        changes.add(new Change(dest, null));
                        added++;
                    }
                } finally {
                    if (temporary != null) Files.deleteIfExists(temporary.toPath());
                }
            }
            return new ImportResult(added, replaced, skipped);
        } catch (IOException error) {
            IOException rollbackError = rollback(changes, createdFolders);
            if (rollbackError != null) {
                rollbackError.addSuppressed(error);
                throw new RollbackFailedException(rollbackError.getMessage(), rollbackError);
            }
            throw error;
        } catch (RuntimeException error) {
            IOException rollbackError = rollback(changes, createdFolders);
            if (rollbackError != null) {
                rollbackError.addSuppressed(error);
                throw new RollbackFailedException(rollbackError.getMessage(), rollbackError);
            }
            throw error;
        }
    }

    private static IOException rollback(List<Change> changes, List<File> folders) {
        IOException firstError = null;
        for (int i = changes.size() - 1; i >= 0; --i) {
            Change change = changes.get(i);
            try {
                if (change.backup == null) {
                    Files.deleteIfExists(change.destination.toPath());
                } else {
                    File temporary = Files.createTempFile(
                            change.destination.getParentFile().toPath(),
                            ".dragon-restore-", ".tmp").toFile();
                    try {
                        Files.copy(change.backup.toPath(), temporary.toPath(),
                                StandardCopyOption.REPLACE_EXISTING,
                                StandardCopyOption.COPY_ATTRIBUTES);
                        publish(temporary, change.destination, true);
                    } finally {
                        Files.deleteIfExists(temporary.toPath());
                    }
                }
            } catch (IOException error) {
                if (firstError == null) firstError = error;
                else firstError.addSuppressed(error);
            }
        }
        for (int i = folders.size() - 1; i >= 0; --i) {
            try {
                Files.deleteIfExists(folders.get(i).toPath());
            } catch (IOException error) {
                if (firstError == null) firstError = error;
                else firstError.addSuppressed(error);
            }
        }
        return firstError;
    }

    private static void publish(File temporary, File destination, boolean overwrite) throws IOException {
        Path source = temporary.toPath();
        Path target = destination.toPath();
        try {
            if (overwrite) {
                Files.move(source, target, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } else {
                Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
            }
        } catch (AtomicMoveNotSupportedException unsupported) {
            if (overwrite) Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
            else Files.move(source, target);
        }
    }

    private static int depth(String name) {
        int n = 1;
        for (int i = 0; i < name.length(); i++) if (name.charAt(i) == '/') n++;
        return n;
    }

    private static String normalize(String raw) throws IOException {
        if (raw == null) throw new IOException("Пустое имя элемента ZIP");
        String name = raw.replace('\\', '/');
        while (name.endsWith("/")) name = name.substring(0, name.length() - 1);
        if (name.length() == 0 || name.length() > MAX_PATH_LENGTH || name.startsWith("/")
                || name.indexOf(':') >= 0) {
            throw new IOException("Недопустимый путь ZIP: " + raw);
        }
        String[] parts = name.split("/", -1);
        if (parts.length > MAX_DEPTH) {
            throw new IOException("Слишком глубокий путь ZIP: " + name);
        }
        for (String part : parts) {
            if (part.length() == 0 || part.equals(".") || part.equals("..")) {
                throw new IOException("Небезопасный путь ZIP: " + name);
            }
            for (int i = 0; i < part.length(); i++) {
                char ch = part.charAt(i);
                if (ch < 32 || ch == 127) {
                    throw new IOException("Управляющий символ в пути ZIP: " + name);
                }
            }
        }
        return name;
    }

    private static File resolve(File root, String name) throws IOException {
        File target = new File(root, name);
        Path rootPath = root.toPath().toAbsolutePath().normalize();
        Path candidate = target.toPath().toAbsolutePath().normalize();
        if (!candidate.startsWith(rootPath) || candidate.equals(rootPath)) {
            throw new IOException("Путь вне проекта: " + name);
        }
        return candidate.toFile();
    }

    private static void checkExistingParents(File root, File destination) throws IOException {
        File current = destination;
        while (current != null && !current.equals(root)) {
            if (Files.isSymbolicLink(current.toPath())) {
                throw new IOException("Символическая ссылка в пути ZIP: " + current.getName());
            }
            if (exists(current) && !current.equals(destination) && !current.isDirectory()) {
                throw new IOException("Родительский путь не является папкой: " + current.getName());
            }
            current = current.getParentFile();
        }
        if (current == null) throw new IOException("Путь вне проекта");
    }

    private static boolean exists(File file) {
        return Files.exists(file.toPath(), LinkOption.NOFOLLOW_LINKS);
    }

    private static void deleteTreeQuietly(File file) {
        if (file == null) return;
        if (file.isDirectory() && !Files.isSymbolicLink(file.toPath())) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) deleteTreeQuietly(child);
            }
        }
        file.delete();
    }
}
