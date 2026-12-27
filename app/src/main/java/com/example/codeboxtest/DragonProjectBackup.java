package com.example.codeboxtest;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.zip.*;

/** Stage 21.2: local, fail-closed project snapshot. Call on a worker thread
 * while all project writers/builds are idle, before any destructive operation. */
public final class DragonProjectBackup {
    private static final long MAX_BYTES = 2L * 1024 * 1024 * 1024;
    private static final int MAX_ENTRIES = 25000;
    private static final int MAX_DEPTH = 64;

    private DragonProjectBackup() { }

    /** Returns a verified ZIP, or throws IOException. Never modifies project files.
     * backupDirectory must be outside the project (e.g. filesDir/project-backups).
     * Caller must abort the pending overwrite if this method throws. */
    public static File create(File project, File backupDirectory) throws IOException {
        if (project == null || backupDirectory == null)
            throw new IOException("Не указан проект или каталог копий");
        if (Files.isSymbolicLink(project.toPath()))
            throw new IOException("Проект является символической ссылкой");
        File root = project.getCanonicalFile();
        if (!root.isDirectory()) throw new IOException("Проект не найден");
        File dest = backupDirectory.getCanonicalFile();
        if (dest.equals(root) || dest.getPath().startsWith(root.getPath() + File.separator))
            throw new IOException("Каталог копий не должен находиться внутри проекта");
        if (!dest.isDirectory() && !dest.mkdirs() && !dest.isDirectory())
            throw new IOException("Не удалось создать каталог копий");
        String name = root.getName().replaceAll("[^A-Za-z0-9_.-]", "_");
        if (name.length() > 48) name = name.substring(0, 48);
        String stamp = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(new Date());
        File target = new File(dest, name + "_" + stamp + "_" + UUID.randomUUID() + ".zip");
        File temp = File.createTempFile("dragon-backup-", ".part", dest);
        State state = new State();
        boolean published = false;
        try {
            try (FileOutputStream raw = new FileOutputStream(temp);
                 ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(raw))) {
                walk(root, root, "", zip, state, 0);
                if (state.files == 0) throw new IOException("В проекте нет файлов");
                zip.finish();
                zip.flush();
                raw.getFD().sync();
            }
            verify(temp, state);
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE);
            published = true;
            return target;
        } finally {
            if (!published && temp.exists()) temp.delete();
        }
    }

    private static final class State {
        long bytes;
        int files;
        final Map<String, Long> sizes = new LinkedHashMap<String, Long>();
    }

    private static void walk(File root, File node, String path, ZipOutputStream zip,
                             State state, int depth) throws IOException {
        if (depth > MAX_DEPTH) throw new IOException("Слишком глубокая структура проекта");
        if (Files.isSymbolicLink(node.toPath())) throw new IOException("Ссылка в проекте: " + path);
        File canonical = node.getCanonicalFile();
        if (!canonical.equals(root) && !canonical.getPath().startsWith(root.getPath() + File.separator))
            throw new IOException("Путь за пределами проекта: " + path);
        if (node.isDirectory()) {
            if (!path.isEmpty()) addEntry(zip, state, path + "/", 0, node.lastModified());
            File[] children = node.listFiles();
            if (children == null) throw new IOException("Не удалось прочитать каталог: " + path);
            Arrays.sort(children, new Comparator<File>() {
                @Override public int compare(File a, File b) { return a.getName().compareTo(b.getName()); }
            });
            for (File child : children) {
                String name = child.getName();
                if (name.equals(".") || name.equals("..") || name.indexOf('\\') >= 0 || name.indexOf(':') >= 0)
                    throw new IOException("Небезопасное имя файла: " + name);
                walk(root, child, path.isEmpty() ? name : path + "/" + name, zip, state, depth + 1);
            }
        } else if (node.isFile()) {
            long length = node.length();
            long modified = node.lastModified();
            if (length < 0 || length > MAX_BYTES - state.bytes) throw new IOException("Превышен предел копии 2 ГиБ");
            reserve(state, path, length);
            ZipEntry entry = new ZipEntry(path);
            entry.setTime(modified);
            zip.putNextEntry(entry);
            long copied = 0;
            try (InputStream in = new BufferedInputStream(new FileInputStream(node))) {
                byte[] buffer = new byte[65536];
                int n;
                while ((n = in.read(buffer)) != -1) {
                    copied += n;
                    if (copied > length) throw new IOException("Файл изменён: " + path);
                    zip.write(buffer, 0, n);
                }
            }
            zip.closeEntry();
            if (copied != length || node.length() != length || node.lastModified() != modified)
                throw new IOException("Файл изменён во время копирования: " + path);
            state.bytes += copied;
            state.files++;
        } else {
            throw new IOException("Неподдерживаемый файл: " + path);
        }
    }

    private static void reserve(State state, String name, long size) throws IOException {
        if (state.sizes.size() >= MAX_ENTRIES || state.sizes.containsKey(name))
            throw new IOException("Слишком много или повторяющиеся записи ZIP");
        if (name.getBytes("UTF-8").length > 65535) throw new IOException("Слишком длинный путь");
        state.sizes.put(name, size);
    }

    private static void addEntry(ZipOutputStream zip, State state, String name, long size, long modified) throws IOException {
        reserve(state, name, size);
        ZipEntry entry = new ZipEntry(name);
        entry.setTime(modified);
        zip.putNextEntry(entry);
        zip.closeEntry();
    }

    private static void verify(File file, State state) throws IOException {
        Set<String> seen = new HashSet<String>();
        try (ZipFile zip = new ZipFile(file)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            byte[] buffer = new byte[65536];
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                Long expected = state.sizes.get(entry.getName());
                if (expected == null || !seen.add(entry.getName()) || entry.getSize() != expected.longValue())
                    throw new IOException("Не совпадает структура резервной копии");
                CRC32 crc = new CRC32();
                long size = 0;
                try (InputStream in = zip.getInputStream(entry)) {
                    int n;
                    while ((n = in.read(buffer)) != -1) {
                        size += n;
                        if (size > expected.longValue()) throw new IOException("Некорректный размер ZIP");
                        crc.update(buffer, 0, n);
                    }
                }
                if (size != expected.longValue() || crc.getValue() != entry.getCrc())
                    throw new IOException("Ошибка проверки CRC: " + entry.getName());
            }
        }
        if (seen.size() != state.sizes.size()) throw new IOException("Неполная резервная копия");
    }
}
