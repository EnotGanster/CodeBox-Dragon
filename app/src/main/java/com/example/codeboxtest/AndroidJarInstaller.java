package com.example.codeboxtest;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Installs a user-selected Android SDK android.jar into private app storage. */
public final class AndroidJarInstaller {
    private static final long MIN_BYTES = 1024L * 1024L;
    private static final long MAX_BYTES = 100L * 1024L * 1024L;

    private AndroidJarInstaller() { }

    public static final class Result {
        public final File file;
        public final long size;
        public final String message;

        private Result(File file, long size) {
            this.file = file;
            this.size = size;
            this.message = "android.jar установлен: " + file.getAbsolutePath()
                    + " (" + size + " байт)";
        }
    }

    /** Call off the UI thread for large files. Existing android.jar is preserved on failure. */
    public static Result install(Context context, Uri source) throws IOException {
        if (context == null || source == null) {
            throw new IOException("Не выбран файл android.jar");
        }
        File dir = new File(context.getFilesDir(), "build-tools");
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("Не удалось создать каталог инструментов");
        }
        File target = new File(dir, "android.jar");
        File temp = File.createTempFile("android-", ".tmp", dir);
        boolean installed = false;
        try {
            InputStream input = context.getContentResolver().openInputStream(source);
            if (input == null) throw new IOException("Не удалось открыть выбранный файл");
            long total = 0;
            try (InputStream in = input; FileOutputStream out = new FileOutputStream(temp)) {
                byte[] buffer = new byte[32768];
                int count;
                while ((count = in.read(buffer)) != -1) {
                    total += count;
                    if (total > MAX_BYTES) throw new IOException("Файл слишком большой (максимум 100 МБ)");
                    out.write(buffer, 0, count);
                }
                out.getFD().sync();
            }
            validate(temp);
            // Rename on the same filesystem replaces the old target atomically on Android.
            if (!temp.renameTo(target)) {
                throw new IOException("Не удалось заменить android.jar");
            }
            installed = true;
            return new Result(target, total);
        } finally {
            if (!installed && temp.exists()) temp.delete();
        }
    }

    /** Validates basic archive structure and required Android API classes. */
    public static void validate(File file) throws IOException {
        if (file == null || !file.isFile()) throw new IOException("android.jar не найден");
        long size = file.length();
        if (size < MIN_BYTES || size > MAX_BYTES) {
            throw new IOException("Недопустимый размер android.jar: " + size + " байт");
        }
        try (ZipFile zip = new ZipFile(file)) {
            require(zip, "android/app/Activity.class");
            require(zip, "android/content/Context.class");
            require(zip, "android/os/Bundle.class");
            require(zip, "android/view/View.class");
            require(zip, "android/widget/TextView.class");
        } catch (IOException e) {
            throw new IOException("Проверка android.jar не пройдена: " + e.getMessage(), e);
        }
    }

    private static void require(ZipFile zip, String path) throws IOException {
        ZipEntry entry = zip.getEntry(path);
        if (entry == null || entry.isDirectory() || entry.getSize() == 0) {
            throw new IOException("Отсутствует класс " + path);
        }
    }
}
