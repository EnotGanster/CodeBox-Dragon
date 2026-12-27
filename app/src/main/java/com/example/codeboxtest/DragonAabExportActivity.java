package com.example.codeboxtest;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.Certificate;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.zip.ZipFile;

/**
 * Safely exports a signed AAB through Android Storage Access Framework.
 * DOES NOT claim official bundletool validation or Google Play acceptance.
 * Does not change the bundle or sign it again; no storage permissions needed.
 */
public final class DragonAabExportActivity extends Activity {
    public static final String EXTRA_PROJECT_NAME = "dragon_aab_export_project";
    private static final int REQUEST_CREATE_AAB = 8121;
    private static final String KEY_ALIAS = "CodeBox_Dragon_Local_AAB_v1";
    private static final long MAX_AAB_BYTES = 800L * 1024 * 1024;
    private static final long MAX_ENTRY_BYTES = 500L * 1024 * 1024;
    private static final int MAX_ENTRIES = 25000;

    private String projectName;
    private Uri exportedUri;
    private TextView status;
    private volatile boolean copying;

    @Override public void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        String incoming = getIntent() == null ? null :
                getIntent().getStringExtra(EXTRA_PROJECT_NAME);
        projectName = savedState == null ? incoming :
                savedState.getString("project", incoming);
        if (savedState != null) {
            String previous = savedState.getString("exportedUri");
            if (previous != null) exportedUri = Uri.parse(previous);
        }

        LinearLayout page = new LinearLayout(this);
        page.setGravity(Gravity.CENTER);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(0xFFF6F3FC);
        page.setPadding(dp(22), dp(22), dp(22), dp(22));
        TextView title = new TextView(this);
        title.setText("CodeBox Dragon\nЭкспорт Android App Bundle");
        title.setTextSize(22);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setTextColor(0xFF50318D);
        title.setGravity(Gravity.CENTER);
        page.addView(title, new LinearLayout.LayoutParams(-1, -2));
        status = new TextView(this);
        status.setTextSize(15);
        status.setTextColor(0xFF24324F);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(15), dp(18), dp(15), dp(18));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(dp(18));
        status.setBackground(bg);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.topMargin = dp(20);
        page.addView(status, sp);
        setContentView(page);

        if (!isSafeProjectName(projectName)) {
            showError("Некорректное имя проекта");
        } else if (exportedUri != null) {
            status.setText("AAB уже сохранён.\nФайл не предназначен для установки напрямую.\n"
                    + "Проверка Bundletool ещё не подтверждена.");
            offerShare();
        } else if (savedState == null) {
            chooseDestination();
        } else {
            status.setText("Экспорт не завершён. Вернитесь на экран сборки для повторной попытки.");
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("project", projectName);
        if (exportedUri != null) state.putString("exportedUri", exportedUri.toString());
        super.onSaveInstanceState(state);
    }

    private static boolean isSafeProjectName(String name) {
        return name != null && name.matches("[A-Za-z][A-Za-z0-9_]{0,49}");
    }

    private File signedBundle() throws IOException {
        if (!isSafeProjectName(projectName)) throw new IOException("Некорректное имя проекта");
        File base = new File(getFilesDir(), "build-output").getCanonicalFile();
        if (!base.isDirectory() || Files.isSymbolicLink(base.toPath())) {
            throw new IOException("Каталог build-output не найден");
        }
        File folder = new File(base, projectName);
        if (!folder.isDirectory() || Files.isSymbolicLink(folder.toPath()) ||
                !folder.getCanonicalFile().getParentFile().equals(base)) {
            throw new IOException("Не найден каталог результата проекта");
        }
        File signed = new File(folder, projectName + "-signed.aab");
        if (!signed.isFile() || Files.isSymbolicLink(signed.toPath()) ||
                !signed.getCanonicalFile().getParentFile().equals(folder.getCanonicalFile())) {
            throw new IOException("Подписанный AAB не найден. Сначала соберите и подпишите AAB.");
        }
        if (signed.length() < 100 || signed.length() > MAX_AAB_BYTES) {
            throw new IOException("Некорректный размер AAB: " + signed.length());
        }
        return signed;
    }

    private void chooseDestination() {
        try {
            File source = signedBundle();
            status.setText("Подписанный AAB найден:\n" + source.getName() +
                    "\n" + source.length() + " байт\n\nВыберите место сохранения. " +
                    "Перед публикацией нужно проверить формат через Bundletool.");
            Intent save = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            save.addCategory(Intent.CATEGORY_OPENABLE);
            save.setType("application/octet-stream");
            save.putExtra(Intent.EXTRA_TITLE, source.getName());
            startActivityForResult(save, REQUEST_CREATE_AAB);
        } catch (Exception error) {
            showError(error.getMessage());
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_CREATE_AAB) return;
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            status.setText("Экспорт AAB отменён.");
            return;
        }
        final Uri uri = data.getData();
        if (!"content".equals(uri.getScheme())) {
            showError("Выбранное хранилище не предоставило безопасный content URI");
            return;
        }
        export(uri);
    }

    /** A JarFile verifier only succeeds after every signed file is fully read. */
    private static int verifyJarAndBundle(File file) throws Exception {
        if (!file.isFile() || file.length() > MAX_AAB_BYTES) {
            throw new IOException("Размер AAB недопустим");
        }
        Set<String> seen = new HashSet<String>();
        boolean config = false, manifest = false, resources = false, dex = false;
        int signedCount = 0;
        Certificate expected = null;
        try {
            KeyStore keys = KeyStore.getInstance("AndroidKeyStore");
            keys.load(null);
            expected = keys.getCertificate(KEY_ALIAS);
        } catch (Exception ignored) {
            // Verification still requires actual cryptographic signatures.
            // Missing local key doesn't invalidate an already exported AAB.
        }
        try (JarFile jar = new JarFile(file, true)) {
            Enumeration<JarEntry> entries = jar.entries();
            int count = 0;
            byte[] buffer = new byte[32768];
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                if (++count > MAX_ENTRIES) throw new IOException("Слишком много записей в AAB");
                String name = entry.getName();
                if (name == null || name.startsWith("/") || name.contains("\\") ||
                        name.contains("../") || name.equals("..") || name.indexOf('\0') >= 0 ||
                        !seen.add(name)) {
                    throw new IOException("Небезопасный или повторный путь в AAB");
                }
                if (entry.isDirectory()) continue;
                boolean signatureMetadata = name.startsWith("META-INF/");
                long size = 0;
                try (InputStream in = new BufferedInputStream(jar.getInputStream(entry))) {
                    int n;
                    while ((n = in.read(buffer)) != -1) {
                        size += n;
                        if (size > MAX_ENTRY_BYTES) throw new IOException("Слишком большая запись: " + name);
                    }
                }
                if (!signatureMetadata) {
                    Certificate[] certs = entry.getCertificates();
                    if (certs == null || certs.length == 0)
                        throw new IOException("Отсутствует проверенная JAR-подпись: " + name);
                    if (expected != null) {
                        boolean match = false;
                        for (Certificate cert : certs) {
                            if (MessageDigest.isEqual(expected.getEncoded(), cert.getEncoded())) {
                                match = true;
                                break;
                            }
                        }
                        if (!match) throw new IOException("Подпись AAB сделана другим сертификатом");
                    }
                    signedCount++;
                }
                if (name.equals("BundleConfig.pb")) config = size > 0;
                if (name.equals("base/manifest/AndroidManifest.xml")) manifest = size > 0;
                if (name.equals("base/resources.pb")) resources = size > 0;
                if (name.equals("base/dex/classes.dex")) dex = size > 0;
            }
        }
        if (!(config && manifest && resources && dex) || signedCount < 4)
            throw new IOException("Недостаточно обязательных подписанных записей AAB");
        return signedCount;
    }

    private static byte[] digestFile(File source) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new BufferedInputStream(new FileInputStream(source))) {
            byte[] buffer = new byte[32768];
            int n;
            long total = 0;
            while ((n = in.read(buffer)) != -1) {
                total += n;
                if (total > MAX_AAB_BYTES) throw new IOException("AAB превысил предел размера");
                digest.update(buffer, 0, n);
            }
        }
        return digest.digest();
    }

    private void export(final Uri uri) {
        if (copying) return;
        copying = true;
        status.setText("Проверяем JAR/CMS и сохраняем AAB…");
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                String error = null;
                long copied = 0;
                int entries = 0;
                try {
                    File source = signedBundle();
                    entries = verifyJarAndBundle(source);
                    byte[] expected = digestFile(source);
                    MessageDigest duringCopy = MessageDigest.getInstance("SHA-256");
                    OutputStream raw = app.getContentResolver().openOutputStream(uri, "wt");
                    if (raw == null) throw new IOException("Документ недоступен для записи");
                    try (InputStream in = new BufferedInputStream(new FileInputStream(source));
                         OutputStream out = new BufferedOutputStream(raw)) {
                        byte[] buffer = new byte[32768];
                        int n;
                        while ((n = in.read(buffer)) != -1) {
                            copied += n;
                            if (copied > MAX_AAB_BYTES) throw new IOException("AAB слишком большой");
                            duringCopy.update(buffer, 0, n);
                            out.write(buffer, 0, n);
                        }
                        out.flush();
                    }
                    if (copied != source.length() ||
                            !MessageDigest.isEqual(expected, duringCopy.digest()))
                        throw new IOException("Исходный AAB изменился во время экспорта");
                    MessageDigest check = MessageDigest.getInstance("SHA-256");
                    long reread = 0;
                    try (InputStream in = app.getContentResolver().openInputStream(uri)) {
                        if (in == null) throw new IOException("Экспортированный документ нельзя проверить");
                        byte[] buffer = new byte[32768];
                        int n;
                        while ((n = in.read(buffer)) != -1) {
                            reread += n;
                            if (reread > MAX_AAB_BYTES) throw new IOException("Слишком большой результат");
                            check.update(buffer, 0, n);
                        }
                    }
                    if (reread != copied || !MessageDigest.isEqual(expected, check.digest()))
                        throw new IOException("Контрольная сумма экспортированного AAB не совпадает");
                } catch (Exception e) {
                    error = e.getMessage() != null ? e.getMessage() : e.toString();
                }
                final String failure = error;
                final long size = copied;
                final int signedEntries = entries;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        copying = false;
                        if (isFinishing() || isDestroyed()) return;
                        if (failure != null) {
                            showError("Экспорт не подтверждён: " + failure +
                                    "\nВ выбранной папке может остаться неполный файл.");
                        } else {
                            exportedUri = uri;
                            status.setText("AAB сохранён!\n" + size + " байт\n" +
                                    signedEntries + " подписанных записей\n" +
                                    "SHA-256 экспортированной копии совпадает.\n\n" +
                                    "Bundletool validation: ЕЩЁ НЕ ПРОВЕРЕНО.");
                            offerShare();
                        }
                    }
                });
            }
        }, "dragon-aab-export").start();
    }

    private void offerShare() {
        new AlertDialog.Builder(this)
                .setTitle("AAB сохранён")
                .setMessage("Подпись JAR/CMS и контрольная сумма проверены. " +
                        "Формат ещё должен пройти официальную проверку Bundletool.\n\n" +
                        "AAB нельзя устанавливать напрямую как APK. " +
                        "Можно поделиться файлом для независимой проверки.")
                .setNegativeButton("Закрыть", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) { finish(); }
                })
                .setPositiveButton("Поделиться AAB", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) { share(); }
                })
                .show();
    }

    private void share() {
        if (exportedUri == null) return;
        try {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("application/octet-stream");
            send.putExtra(Intent.EXTRA_STREAM, exportedUri);
            send.setClipData(ClipData.newRawUri("CodeBox Dragon AAB", exportedUri));
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(send, "Передать подписанный AAB"));
        } catch (Exception e) {
            showError("Не удалось поделиться AAB: " + e.getMessage());
        }
    }

    private void showError(String message) {
        if (status != null) status.setText(message);
        new AlertDialog.Builder(this)
                .setTitle("CodeBox Dragon — экспорт AAB")
                .setMessage(message)
                .setPositiveButton("Понятно", null)
                .show();
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + .5f);
    }
}
