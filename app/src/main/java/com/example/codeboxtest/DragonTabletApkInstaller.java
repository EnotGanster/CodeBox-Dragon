package com.example.codeboxtest;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.Settings;
import android.widget.Toast;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipFile;

/**
 * Direct, user-approved APK installation on Android 10+ through MediaStore.
 * The system package installer always confirms the install. Nothing is signed
 * here; only an existing signed APK created by Dragon may be selected.
 * On Android 8/9 the existing export+installer flow is retained as fallback.
 */
public final class DragonTabletApkInstaller {
    public interface Observer { void onMessage(String message); }
    private static final String MIME_APK = "application/vnd.android.package-archive";
    private static final long MAX_BYTES = 1024L * 1024L * 1024L;
    private static boolean copying;

    private DragonTabletApkInstaller() { }

    public static void install(final Activity activity, final File project,
                               final Observer observer) {
        if (activity == null || project == null) return;
        if (copying) { toast(activity, "Установка уже подготавливается"); return; }
        final String projectName = project.getName();
        if (!projectName.matches("[A-Za-z][A-Za-z0-9_]{0,49}")) {
            toast(activity, "Недопустимое имя проекта");
            return;
        }
        if (Build.VERSION.SDK_INT < 29) {
            // ACTION_INSTALL_PACKAGE cannot read app-private file:// URIs on 26–28.
            // Keep the already tested SAF export flow instead of unsafe paths.
            openExistingExport(activity, projectName);
            return;
        }
        if (Build.VERSION.SDK_INT >= 26
                && !activity.getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(activity)
                    .setTitle("Разрешение на установку")
                    .setMessage("Разрешите CodeBox Dragon установку из этого источника. После возврата нажмите «Установить APK» ещё раз.")
                    .setNegativeButton("Отмена", null)
                    .setPositiveButton("Открыть настройки", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int which) {
                            try {
                                activity.startActivity(new Intent(
                                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                        Uri.parse("package:" + activity.getPackageName())));
                            } catch (Exception error) {
                                toast(activity, "Не удалось открыть разрешения: " + error.getMessage());
                            }
                        }
                    }).show();
            return;
        }

        final List<File> available = new ArrayList<File>();
        try {
            File directory = outputDir(activity, projectName);
            addIfValid(available, new File(directory, projectName + "-signed.apk"));
            addIfValid(available, new File(directory, projectName + "-bundletool-universal.apk"));
        } catch (Exception error) {
            toast(activity, "Готовый APK не найден: " + error.getMessage());
            return;
        }
        if (available.isEmpty()) {
            new AlertDialog.Builder(activity)
                    .setTitle("Нет подписанного APK")
                    .setMessage("Сначала выполните «Собрать APK» или создайте universal APK через Bundletool. Неподписанный APK устанавливать нельзя.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        if (available.size() == 1) { confirm(activity, available.get(0), observer); return; }
        final String[] choices = {"Обычный подписанный APK", "Universal APK из AAB (Bundletool)"};
        new AlertDialog.Builder(activity)
                .setTitle("Выберите APK для установки")
                .setItems(choices, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        confirm(activity, available.get(which), observer);
                    }
                }).setNegativeButton("Отмена", null).show();
    }

    static void specific(MainActivity a,File project,File apk,boolean old)throws IOException{
        if(Build.VERSION.SDK_INT<29){a.studio.save(apk);return;}
        if(!a.getPackageManager().canRequestPackageInstalls()){install(a,project,null);return;}
        if(old&&!java.util.Arrays.asList(DragonPackages.versions(a.getFilesDir(),project.getName())).contains(apk))throw new IOException("Версия недоступна");
        confirm(a,apk,null);
    }

    private static void confirm(final Activity activity, final File source,
                                final Observer observer) {
        new AlertDialog.Builder(activity)
                .setTitle("Установить APK?")
                .setMessage("Файл: " + source.getName() + "\nРазмер: " + source.length()
                        + " байт\n\nDragon проверит копию APK и откроет системный установщик Android. "
                        + "Потребуется ваше подтверждение. Копия останется в Загрузки/CodeBoxDragon.")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Открыть установщик", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        copyAndLaunch(activity, source, observer);
                    }
                }).show();
    }

    private static synchronized boolean startCopy() {
        if (copying) return false;
        copying = true;
        return true;
    }
    private static synchronized void endCopy() { copying = false; }

    private static void copyAndLaunch(final Activity activity, final File apk,
                                      final Observer observer) {
        if (!startCopy()) { toast(activity, "Копирование уже идёт"); return; }
        notifyMessage(observer, "Подготовка APK для установки…");
        final android.content.Context app = activity.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                Uri created = null;
                String failure = null;
                try {
                    // Recheck before reading: project output can change after dialog opens.
                    String name = apk.getName();
                    if(name.matches("[0-9]{13}-[a-f0-9-]{36}[.]apk")){
                        String project=apk.getParentFile().getName();
                        if(!java.util.Arrays.asList(DragonPackages.versions(app.getFilesDir(),project)).contains(apk))
                            throw new IOException("Архивная версия недоступна");
                    }else{
                    String projectName = name.endsWith("-bundletool-universal.apk")
                            ? name.substring(0, name.length() - "-bundletool-universal.apk".length())
                            : name.substring(0, name.length() - "-signed.apk".length());
                    if (!projectName.matches("[A-Za-z][A-Za-z0-9_]{0,49}")) {
                        throw new IOException("Некорректное имя APK");
                    }
                    File dir = outputDir(app, projectName);
                    if (!apk.getCanonicalFile().getParentFile().equals(dir)
                            || Files.isSymbolicLink(apk.toPath())) {
                        throw new IOException("APK расположен вне каталога проекта");
                    }
                    }
                    DragonApkV2Signer.verifySigned(apk);
                    requireApk(apk);
                    long expected = apk.length();
                    MessageDigest before = MessageDigest.getInstance("SHA-256");
                    ContentResolver resolver = app.getContentResolver();
                    ContentValues values = new ContentValues();
                    values.put(MediaStore.MediaColumns.DISPLAY_NAME,
                            name.substring(0, name.length() - 4) + "-install-" +
                                    System.currentTimeMillis() + ".apk");
                    values.put(MediaStore.MediaColumns.MIME_TYPE, MIME_APK);
                    values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                            Environment.DIRECTORY_DOWNLOADS + "/CodeBoxDragon");
                    values.put(MediaStore.MediaColumns.IS_PENDING, 1);
                    created = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                    if (created == null) throw new IOException("MediaStore не создал файл");
                    OutputStream raw = resolver.openOutputStream(created, "w");
                    if (raw == null) throw new IOException("Невозможно записать APK");
                    long copied = 0;
                    byte[] bytes = new byte[32768];
                    try (InputStream in = new BufferedInputStream(new FileInputStream(apk));
                         OutputStream out = new BufferedOutputStream(raw)) {
                        int n;
                        while ((n = in.read(bytes)) != -1) {
                            copied += n;
                            if (copied > MAX_BYTES) throw new IOException("Слишком большой APK");
                            before.update(bytes, 0, n);
                            out.write(bytes, 0, n);
                        }
                        out.flush();
                    }
                    if (copied != expected) throw new IOException("Размер APK изменился при копировании");
                    ContentValues ready = new ContentValues();
                    ready.put(MediaStore.MediaColumns.IS_PENDING, 0);
                    if (resolver.update(created, ready, null, null) != 1) {
                        throw new IOException("MediaStore не завершил публикацию APK");
                    }
                    MessageDigest after = MessageDigest.getInstance("SHA-256");
                    long count = 0;
                    try (InputStream readback = resolver.openInputStream(created)) {
                        if (readback == null) throw new IOException("Невозможно проверить копию");
                        int n;
                        while ((n = readback.read(bytes)) != -1) {
                            count += n;
                            if (count > MAX_BYTES) throw new IOException("Слишком большой файл");
                            after.update(bytes, 0, n);
                        }
                    }
                    if (count != expected || !MessageDigest.isEqual(before.digest(), after.digest())) {
                        throw new IOException("SHA-256 копии APK не совпадает");
                    }
                } catch (Exception error) {
                    failure = error.getMessage() == null ? error.toString() : error.getMessage();
                    if (created != null) {
                        try { app.getContentResolver().delete(created, null, null); }
                        catch (Exception ignored) { }
                    }
                } finally {
                    endCopy();
                }
                final Uri approved = failure == null ? created : null;
                final String problem = failure;
                activity.runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (activity.isFinishing() || activity.isDestroyed()) return;
                        if (problem != null) {
                            notifyMessage(observer, "Ошибка подготовки APK: " + problem);
                            new AlertDialog.Builder(activity).setTitle("Установка APK")
                                    .setMessage("Не удалось подготовить файл: " + problem
                                            + "\n\nМожно использовать обычный экспорт APK из экрана сборки.")
                                    .setPositiveButton("OK", null).show();
                            return;
                        }
                        notifyMessage(observer, "SHA-256: OK · открывается установщик Android");
                        try {
                            Intent intent = new Intent(Intent.ACTION_INSTALL_PACKAGE);
                            intent.setDataAndType(approved, MIME_APK);
                            intent.setClipData(ClipData.newRawUri("Dragon signed APK", approved));
                            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            activity.startActivity(intent);
                        } catch (Exception error) {
                            toast(activity, "Не удалось открыть установщик: " + error.getMessage());
                        }
                    }
                });
            }
        }, "dragon-tablet-apk-install").start();
    }

    private static File outputDir(android.content.Context context, String projectName)
            throws IOException {
        File files = context.getFilesDir().getCanonicalFile();
        File out = new File(files, "build-output").getCanonicalFile();
        if (!out.isDirectory() || Files.isSymbolicLink(out.toPath())
                || !out.getParentFile().equals(files)) {
            throw new IOException("Папка build-output недоступна");
        }
        File project = new File(out, projectName).getCanonicalFile();
        if (!project.isDirectory() || Files.isSymbolicLink(project.toPath())
                || !project.getParentFile().equals(out)) {
            throw new IOException("Каталог проекта в build-output отсутствует");
        }
        return project;
    }

    private static void addIfValid(List<File> list, File file) {
        try { requireApk(file); list.add(file); }
        catch (Exception ignored) { }
    }
    private static void requireApk(File file) throws IOException {
        if (file == null || !file.isFile() || Files.isSymbolicLink(file.toPath())
                || file.length() < 100 || file.length() > MAX_BYTES) {
            throw new IOException("Подписанный APK отсутствует или повреждён");
        }
        try (ZipFile zip = new ZipFile(file)) {
            if (zip.getEntry("AndroidManifest.xml") == null
                    || zip.getEntry("classes.dex") == null) {
                throw new IOException("Некорректный APK (нет Manifest/DEX)");
            }
        }
    }

    private static void openExistingExport(Activity activity, String projectName) {
        Intent intent = new Intent(activity, DragonApkExportActivity.class);
        intent.putExtra(DragonApkExportActivity.EXTRA_PROJECT_NAME, projectName);
        activity.startActivity(intent);
    }
    private static void toast(Activity a, String s) { Toast.makeText(a, s, Toast.LENGTH_LONG).show(); }
    private static void notifyMessage(Observer observer, String s) {
        if (observer != null) observer.onMessage(s);
    }
}
