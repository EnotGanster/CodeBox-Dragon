package com.example.codeboxtest;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Local source revision storage. Java 8 / Android API 26+. No UI or Android permissions.
 * Call before editing and serialize all project writes with the editor/importer.
 * The history root must be private app storage, outside the project tree.
 */
public final class DragonFileHistory {
    public static final int MAX_FILE_BYTES = 16 * 1024 * 1024;
    private static final Object LOCK = new Object();
    private static final String ID_PATTERN = "[0-9]{13}-[0-9a-f]{32}-[0-9a-f]{64}";
    private final Path project;
    private final Path history;

    public static final class Version {
        public final String id;
        public final long timeMillis;
        public final long sizeBytes;
        private Version(String id, long sizeBytes) {
            this.id = id;
            this.timeMillis = Long.parseLong(id.substring(0, 13));
            this.sizeBytes = sizeBytes;
        }
    }

    public DragonFileHistory(File projectDir, File historyRoot) throws IOException {
        if (projectDir == null || historyRoot == null) throw new IOException("Не указан каталог");
        project = projectDir.getCanonicalFile().toPath();
        Path root = historyRoot.getCanonicalFile().toPath();
        if (!Files.isDirectory(project, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Проект не найден");
        }
        if (root.startsWith(project) || project.startsWith(root)) {
            throw new IOException("История должна находиться отдельно от проекта");
        }
        synchronized (LOCK) {
            Files.createDirectories(root);
            history = directory(root.resolve(sha(project.toString().getBytes(StandardCharsets.UTF_8))));
        }
    }

    /** Save the current content before replacing a file. Returns its version ID. */
    public Version snapshotBeforeEdit(String relativePath) throws IOException {
        synchronized (LOCK) {
            Path file = source(relativePath, false);
            return store(relativePath, readLimited(file));
        }
    }

    /** List revisions newest first. Does not modify the project. */
    void trim(String path,int limit)throws IOException{
        synchronized(LOCK){
            List<Version> items=listVersions(path);
            Path dir=versionDir(path,false);
            for(int i=limit;i<items.size();i++)Files.deleteIfExists(dir.resolve(items.get(i).id+".rev"));
        }
    }
    public List<Version> listVersions(String relativePath) throws IOException {
        synchronized (LOCK) {
            validateRelative(relativePath);
            Path dir = versionDir(relativePath, false);
            List<Version> versions = new ArrayList<Version>();
            if (!Files.exists(dir, LinkOption.NOFOLLOW_LINKS)) return versions;
            try (DirectoryStream<Path> entries = Files.newDirectoryStream(dir)) {
                for (Path entry : entries) {
                    String name = entry.getFileName().toString();
                    if (!name.endsWith(".rev")) continue;
                    String id = name.substring(0, name.length() - 4);
                    if (!id.matches(ID_PATTERN) || !Files.isRegularFile(entry, LinkOption.NOFOLLOW_LINKS)) continue;
                    long size = Files.size(entry);
                    if (size <= MAX_FILE_BYTES) versions.add(new Version(id, size));
                }
            }
            Collections.sort(versions, new Comparator<Version>() {
                @Override public int compare(Version a, Version b) {
                    return b.id.compareTo(a.id);
                }
            });
            return versions;
        }
    }

    /** Read and verify a revision for preview without changing the source. */
    public byte[] readVersion(String relativePath, String versionId) throws IOException {
        synchronized (LOCK) {
            validateRelative(relativePath);
            if (versionId == null || !versionId.matches(ID_PATTERN)) throw new IOException("Неверный идентификатор версии");
            Path dir = versionDir(relativePath, false);
            Path revision = dir.resolve(versionId + ".rev");
            byte[] data = readLimited(revision);
            if (!sha(data).equals(versionId.substring(47))) throw new IOException("Контрольная сумма версии не совпадает");
            return data;
        }
    }

    /** Restore verified bytes. First save the current file, if present.
     * Returns the revision of the previous current content, or null if absent.
     * The parent folder must exist. If atomic replacement is unavailable, fail safely.
     */
    public Version restore(String relativePath, String versionId) throws IOException {
        synchronized (LOCK) {
            byte[] old = readVersion(relativePath, versionId);
            Path target = source(relativePath, true);
            Version before = null;
            if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                before = store(relativePath, readLimited(target));
            }
            Path tmp = Files.createTempFile(target.getParent(), ".dragon-history-", ".tmp");
            try {
                Files.write(tmp, old, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
                if (!sha(readLimited(tmp)).equals(versionId.substring(47))) throw new IOException("Ошибка проверки временного файла");
                // Do not fall back to a destructive non-atomic copy.
                Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                return before;
            } finally {
                Files.deleteIfExists(tmp);
            }
        }
    }

    private Version store(String relativePath, byte[] data) throws IOException {
        Path dir = versionDir(relativePath, true);
        long now = System.currentTimeMillis();
        if (now < 0 || now > 9999999999999L) throw new IOException("Некорректное системное время");
        String id = String.format(Locale.US, "%013d", now) + "-" + UUID.randomUUID().toString().replace("-", "") + "-" + sha(data);
        Path tmp = Files.createTempFile(dir, ".pending-", ".tmp");
        try {
            Files.write(tmp, data, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
            if (!sha(readLimited(tmp)).equals(sha(data))) throw new IOException("Ошибка проверки копии");
            Path result = dir.resolve(id + ".rev");
            if (Files.exists(result, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Версия уже существует");
            Files.move(tmp, result, StandardCopyOption.ATOMIC_MOVE);
            return new Version(id, data.length);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private Path versionDir(String relativePath, boolean create) throws IOException {
        validateRelative(relativePath);
        if (!Files.isDirectory(history, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Каталог истории недоступен");
        Path dir = history.resolve(sha(relativePath.getBytes(StandardCharsets.UTF_8)));
        if (create) return directory(dir);
        if (Files.exists(dir, LinkOption.NOFOLLOW_LINKS) && !Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Небезопасный каталог истории");
        }
        return dir;
    }

    private static Path directory(Path path) throws IOException {
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) Files.createDirectory(path);
        if (!Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Небезопасный каталог");
        return path;
    }

    private Path source(String relativePath, boolean allowMissing) throws IOException {
        String[] parts = validateRelative(relativePath);
        if (!Files.isDirectory(project, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Проект недоступен");
        Path result = project;
        for (int i = 0; i < parts.length; i++) {
            result = result.resolve(parts[i]);
            if (Files.isSymbolicLink(result)) throw new IOException("Символические ссылки запрещены");
            if (i < parts.length - 1 && !Files.isDirectory(result, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Родительский каталог не найден");
            }
        }
        if (!result.startsWith(project)) throw new IOException("Путь вне проекта");
        if (Files.exists(result, LinkOption.NOFOLLOW_LINKS)) {
            if (!Files.isRegularFile(result, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Не обычный файл");
        } else if (!allowMissing) throw new IOException("Файл не найден");
        return result;
    }

    private static String[] validateRelative(String path) throws IOException {
        if (path == null || path.isEmpty() || path.length() > 4096 || path.indexOf('\\') >= 0 || path.indexOf('\0') >= 0 || path.indexOf(':') >= 0) {
            throw new IOException("Недопустимый относительный путь");
        }
        String[] parts = path.split("/", -1);
        for (String part : parts) {
            if (part.isEmpty() || part.equals(".") || part.equals("..")) throw new IOException("Недопустимый путь");
        }
        return parts;
    }

    private static byte[] readLimited(Path file) throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > MAX_FILE_BYTES) {
            throw new IOException("Файл отсутствует или превышает 16 МиБ");
        }
        try (InputStream in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = in.read(buffer)) != -1) {
                if (count > MAX_FILE_BYTES - out.size()) throw new IOException("Файл превышает 16 МиБ");
                out.write(buffer, 0, count);
            }
            return out.toByteArray();
        }
    }

    private static String sha(byte[] bytes) throws IOException {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder result = new StringBuilder(64);
            for (byte value : digest) {
                int v = value & 255;
                result.append(Character.forDigit(v >>> 4, 16));
                result.append(Character.forDigit(v & 15, 16));
            }
            return result.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 недоступен", e);
        }
    }
}
