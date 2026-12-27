package com.example.codeboxtest;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.widget.ScrollView;
import android.app.PendingIntent;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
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
import java.security.MessageDigest;
import java.util.zip.ZipFile;
import java.util.UUID;

/**
 * CodeBox Dragon — independent APK save/install actions.
 *
 * Exports either the standard signed APK or Bundletool's signed universal APK
 * made from AAB. Save uses SAF; install uses PackageInstaller sessions.
 *
 * Does not rebuild, modify, re-sign, or install an APK silently.
 */
public final class DragonApkExportActivity extends Activity {
    public static final String EXTRA_PROJECT_NAME = "dragon_export_project_name";

    private static final int REQUEST_CREATE_APK = 8011;
    private static final int REQUEST_UNKNOWN_SOURCES = 8012;
    public static final String EXTRA_ACTION = "dragon_apk_action";
    public static final String ACTION_SAVE = "save";
    public static final String ACTION_INSTALL = "install";
    public static final String EXTRA_STANDARD_ONLY = "dragon_apk_standard_only";
    private static final String CALLBACK_ACTION = "com.example.codeboxtest.APK_INSTALL_STATUS";
    private static final String EXTRA_TOKEN = "dragon_install_token";
    private static final String SESSION_PREFS = "dragon_apk_install_sessions";

    private static final int MODE_NOT_SELECTED = -1;
    private static final int MODE_STANDARD = 0;
    private static final int MODE_BUNDLETOOL_UNIVERSAL = 1;

    private static final long MAX_APK_BYTES = 1024L * 1024L * 1024L;

    private String projectName;
    private int selectedMode = MODE_NOT_SELECTED;
    private String operation;
    private boolean standardOnly;
    private boolean pickerOpen;
    private boolean permissionPending;
    private boolean installStarted;
    private boolean completed;
    private TextView status;
    private LinearLayout progressPage;
    private boolean readyScreenEntry;
    private static final String EXTRA_READY_SCREEN = "dragon_apk_ready_screen";
    private volatile boolean copying;

    @Override
    public void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        String incoming = getIntent() == null ? null
                : getIntent().getStringExtra(EXTRA_PROJECT_NAME);
        projectName = savedState == null ? incoming
                : savedState.getString("project", incoming);

        operation = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_ACTION);
        standardOnly = getIntent() != null && getIntent().getBooleanExtra(EXTRA_STANDARD_ONLY, false);
        readyScreenEntry = (!ACTION_SAVE.equals(operation) && !ACTION_INSTALL.equals(operation))
                || (getIntent() != null && getIntent().getBooleanExtra(EXTRA_READY_SCREEN, false));
        if (savedState != null) {
            readyScreenEntry = savedState.getBoolean("ready_screen_entry", readyScreenEntry);
            operation = savedState.getString("operation", operation);
            standardOnly = savedState.getBoolean("standard_only", standardOnly);
            selectedMode = savedState.getInt("selected_mode", MODE_NOT_SELECTED);
            pickerOpen = savedState.getBoolean("picker_open", false);
            permissionPending = savedState.getBoolean("permission_pending", false);
            installStarted = savedState.getBoolean("install_started", false);
            completed = savedState.getBoolean("completed", false);
        }

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(0xFFF5F4FA);
        page.setGravity(Gravity.CENTER);
        int padding = dp(24);
        page.setPadding(padding, padding, padding, padding);
        status = new TextView(this);
        status.setTextSize(17);
        status.setTextColor(0xFF213252);
        status.setGravity(Gravity.CENTER);
        page.addView(status, new LinearLayout.LayoutParams(-1, -2));
        progressPage = page;
        setContentView(progressPage);

        if (!isSafeProjectName(projectName)) {
            showError("Недопустимое имя проекта");
            return;
        }
        if (savedState == null && getIntent() != null
                && CALLBACK_ACTION.equals(getIntent().getAction())) {
            handleInstallStatus(getIntent());
        } else if (completed) {
            showCompleted(savedState.getString("status_text", "Операция завершена."));
        } else if (pickerOpen) {
            status.setText("Выберите место для сохранения APK в системном окне Android.");
        } else if (permissionPending) {
            status.setText("Ожидаем разрешение на установку Android…");
        } else if (installStarted) {
            status.setText("Ожидаем результат установки Android…");
        } else if (savedState != null && savedState.getBoolean("copying", false)) {
            // The old worker may still be writing; never start a second export automatically.
            showCompleted("Экран был пересоздан во время сохранения. Проверьте выбранный файл.");
        } else if (ACTION_SAVE.equals(operation) || ACTION_INSTALL.equals(operation)) {
            chooseRequestedApk();
        } else {
            chooseOperation();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        out.putString("project", projectName);
        out.putBoolean("ready_screen_entry", readyScreenEntry);
        out.putInt("selected_mode", selectedMode);
        out.putBoolean("picker_open", pickerOpen);
        out.putString("operation", operation);
        out.putBoolean("standard_only", standardOnly);
        out.putBoolean("permission_pending", permissionPending);
        out.putBoolean("install_started", installStarted);
        out.putBoolean("completed", completed);
        out.putBoolean("copying", copying);
        if (status != null) out.putString("status_text", status.getText().toString());
        super.onSaveInstanceState(out);
    }

    // Opening the exporter without an explicit action displays the ready APK screen.
    private void chooseOperation() {
        operation = null;
        selectedMode = MODE_NOT_SELECTED;
        completed = false;
        status.setText("");

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(0xFFF5F4FA);
        page.setPadding(dp(16), dp(16), dp(16), dp(16));
        setContentView(page);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = apkLabel("❮", 25, 0xFF6135A9, true);
        back.setGravity(Gravity.CENTER);
        back.setContentDescription("Назад");
        back.setBackground(apkRipple(0xFFECE4FA, 0x226135A9, 14));
        back.setFocusable(true);
        top.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) { finish(); }
        });
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.addView(apkLabel("Готовые APK", 21, 0xFF213252, true));
        names.addView(apkLabel(projectName, 13, 0xFF6C7789, false));
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, -2, 1);
        np.leftMargin = dp(12);
        top.addView(names, np);
        page.addView(top, new LinearLayout.LayoutParams(-1, -2));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, 0, 1);
        sp.topMargin = dp(14);
        page.addView(scroll, sp);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, 0, 0, dp(12));
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(18), dp(18), dp(18), dp(18));
        GradientDrawable gradient = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF8653DB, 0xFF4D269F});
        gradient.setCornerRadius(dp(20));
        header.setBackground(gradient);
        header.addView(apkLabel("CODEBOX DRAGON  ·  OFFLINE", 11, 0xFFF0E6FF, true));
        apkAdd(header, apkLabel("Результаты сборки", 23, Color.WHITE, true), 8);
        apkAdd(header, apkLabel("Сохраните APK или установите его напрямую.",
                13, 0xFFF0E6FF, false), 6);
        body.addView(header, new LinearLayout.LayoutParams(-1, -2));

        // Standard APK is always listed first. Existing universal APK is kept available.
        int count = addReadyApk(body, MODE_STANDARD, "Обычный APK");
        if (!standardOnly) {
            count += addReadyApk(body, MODE_BUNDLETOOL_UNIVERSAL, "APK из AAB · Bundletool");
        }
        if (count == 0) {
            TextView empty = apkLabel("Готовые APK не найдены. Вернитесь к сборке проекта.",
                    15, 0xFF6C7789, false);
            empty.setPadding(dp(16), dp(16), dp(16), dp(16));
            empty.setBackground(apkShape(Color.WHITE, 16));
            apkAdd(body, empty, 14);
        }
    }

    private int addReadyApk(LinearLayout body, final int mode, String variant) {
        final File apk;
        try {
            apk = findApk(mode);
        } catch (Exception error) {
            return 0;
        }
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setBackground(apkShape(Color.WHITE, 20));
        apkAdd(body, card, 14);
        card.addView(apkLabel(variant, 13, 0xFF6135A9, true));
        apkAdd(card, apkLabel(apk.getName(), 18, 0xFF213252, true), 6);
        apkAdd(card, apkLabel("Размер: " + apk.length() + " байт", 13, 0xFF6C7789, false), 5);
        apkAdd(card, apkLabel("Готов к сохранению или установке", 13, 0xFF287A51, true), 6);

        View save = apkAction("↓", "Сохранить APK", "Выбрать папку и сохранить файл", false);
        apkAdd(card, save, 14);
        save.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) { startReadyAction(mode, ACTION_SAVE); }
        });
        View install = apkAction("▶", "Установить APK", "Установка без экспорта файла", true);
        apkAdd(card, install, 10);
        install.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) { startReadyAction(mode, ACTION_INSTALL); }
        });
        return 1;
    }

    private void startReadyAction(int mode, String action) {
        if (copying || installStarted || pickerOpen || permissionPending || operation != null) return;
        operation = action;
        setContentView(progressPage);
        dispatchApk(mode);
    }

    private void closeOperation() {
        if (readyScreenEntry && isSafeProjectName(projectName)
                && !copying && !installStarted && !pickerOpen && !permissionPending) {
            chooseOperation();
        } else {
            finish();
        }
    }

    private View apkAction(String symbol, String title, String subtitle, boolean primary) {
        int foreground = primary ? Color.WHITE : 0xFF6135A9;
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(12), dp(12), dp(12), dp(12));
        row.setMinimumHeight(dp(76));
        row.setFocusable(true);
        row.setClickable(true);
        row.setContentDescription(title + ". " + subtitle);
        row.setBackground(apkRipple(primary ? 0xFF6135A9 : 0xFFF0E9FB,
                primary ? 0x33FFFFFF : 0x226135A9, 16));

        TextView icon = apkLabel(symbol, 24, foreground, true);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(apkShape(primary ? 0x22FFFFFF : 0xFFE4D7F8, 12));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(icon, new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.addView(apkLabel(title, 16, foreground, true));
        apkAdd(labels, apkLabel(subtitle, 12, primary ? 0xFFF0E6FF : 0xFF6C6480, false), 4);
        labels.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.leftMargin = dp(10);
        row.addView(labels, lp);
        TextView arrow = apkLabel("›", 23, foreground, false);
        arrow.setGravity(Gravity.CENTER);
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(arrow, new LinearLayout.LayoutParams(dp(20), -2));
        return row;
    }

    private TextView apkLabel(String text, int size, int color, boolean bold) {
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextSize(size);
        label.setTextColor(color);
        if (bold) label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return label;
    }

    private GradientDrawable apkShape(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private RippleDrawable apkRipple(int color, int ripple, int radius) {
        return new RippleDrawable(ColorStateList.valueOf(ripple),
                apkShape(color, radius), apkShape(Color.WHITE, radius));
    }

    private void apkAdd(LinearLayout parent, View child, int margin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(margin);
        parent.addView(child, lp);
    }

    private void chooseRequestedApk() {
        if (standardOnly) dispatchApk(MODE_STANDARD);
        else chooseApkVersion();
    }

    private void dispatchApk(int mode) {
        selectedMode = mode;
        if (ACTION_INSTALL.equals(operation)) checkInstallPermission();
        else chooseDestination(mode);
    }

    /** Both build pipelines remain available. */
    private void chooseApkVersion() {
        File standard = null;
        File universal = null;
        String standardProblem = null;
        String universalProblem = null;

        try {
            standard = findApk(MODE_STANDARD);
        } catch (Exception error) {
            standardProblem = error.getMessage();
        }
        try {
            universal = findApk(MODE_BUNDLETOOL_UNIVERSAL);
        } catch (Exception error) {
            universalProblem = error.getMessage();
        }

        if (standard != null && universal != null) {
            final String[] options = new String[] {
                    "Обычный APK — " + standard.getName(),
                    "APK из AAB (Bundletool) — " + universal.getName()
            };
            status.setText("Проект: " + projectName
                    + "\n\nВыберите APK для " + (ACTION_INSTALL.equals(operation) ? "установки." : "сохранения."));
            new AlertDialog.Builder(this)
                    .setTitle(ACTION_INSTALL.equals(operation) ? "Какой APK установить?" : "Какой APK сохранить?")
                    .setItems(options, new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface dialog, int which) {
                            dispatchApk(which == 1
                                    ? MODE_BUNDLETOOL_UNIVERSAL : MODE_STANDARD);
                        }
                    })
                    .setNegativeButton("Отмена", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface dialog, int which) {
                            finish();
                        }
                    })
                    .setOnCancelListener(new DialogInterface.OnCancelListener() {
                        @Override public void onCancel(DialogInterface dialog) {
                            finish();
                        }
                    })
                    .show();
        } else if (universal != null) {
            dispatchApk(MODE_BUNDLETOOL_UNIVERSAL);
        } else if (standard != null) {
            dispatchApk(MODE_STANDARD);
        } else {
            showError("Не найден готовый подписанный APK для проекта " + projectName
                    + ".\n\nОбычный APK: " + safeMessage(standardProblem)
                    + "\n\nAPK из AAB: " + safeMessage(universalProblem)
                    + "\n\nСначала выполните соответствующую сборку.");
        }
    }

    /** Creates an external document without requiring broad storage access. */
    private void chooseDestination(int mode) {
        try {
            File apk = findApk(mode);
            selectedMode = mode;
            String variant = mode == MODE_BUNDLETOOL_UNIVERSAL
                    ? "APK из AAB (Bundletool)" : "Обычный подписанный APK";
            status.setText(variant + "\n" + apk.getName()
                    + "\nРазмер: " + apk.length()
                    + " байт\n\nВыберите папку для сохранения.");

            Intent create = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            create.addCategory(Intent.CATEGORY_OPENABLE);
            create.setType("application/vnd.android.package-archive");
            create.putExtra(Intent.EXTRA_TITLE, apk.getName());
            pickerOpen = true;
            startActivityForResult(create, REQUEST_CREATE_APK);
        } catch (Exception error) {
            pickerOpen = false;
            showError("Нельзя экспортировать APK: " + safeMessage(error.getMessage()));
        }
    }

    /** Checks that the selected build artifact is inside Dragon's own output. */
    private File findApk(int mode) throws IOException {
        if (!isSafeProjectName(projectName)) {
            throw new IOException("Недопустимое имя проекта");
        }
        if (mode != MODE_STANDARD && mode != MODE_BUNDLETOOL_UNIVERSAL) {
            throw new IOException("Не выбран вид APK");
        }
        File filesRoot = getFilesDir().getCanonicalFile();
        File outputRoot = new File(filesRoot, "build-output");
        if (!outputRoot.isDirectory()
                || Files.isSymbolicLink(outputRoot.toPath())
                || !outputRoot.getCanonicalFile().getParentFile().equals(filesRoot)) {
            throw new IOException("Каталог build-output отсутствует или небезопасен");
        }

        File projectOutput = new File(outputRoot, projectName);
        if (!projectOutput.isDirectory()
                || Files.isSymbolicLink(projectOutput.toPath())
                || !projectOutput.getCanonicalFile().getParentFile()
                .equals(outputRoot.getCanonicalFile())) {
            throw new IOException("Каталог результата проекта отсутствует или небезопасен");
        }

        String suffix = mode == MODE_BUNDLETOOL_UNIVERSAL
                ? "-bundletool-universal.apk" : "-signed.apk";
        File apk = new File(projectOutput, projectName + suffix);
        if (!apk.isFile() || Files.isSymbolicLink(apk.toPath())
                || !apk.getCanonicalFile().getParentFile()
                .equals(projectOutput.getCanonicalFile())) {
            throw new IOException(mode == MODE_BUNDLETOOL_UNIVERSAL
                    ? "Universal APK ещё не создан. Запустите «ТЕСТ APK ИЗ AAB (BUNDLETOOL)»."
                    : "Обычный подписанный APK ещё не создан.");
        }
        if (apk.length() < 100 || apk.length() > MAX_APK_BYTES) {
            throw new IOException("Некорректный размер APK: " + apk.length());
        }
        try (ZipFile zip = new ZipFile(apk)) {
            if (zip.getEntry("AndroidManifest.xml") == null
                    || zip.getEntry("classes.dex") == null) {
                throw new IOException("В APK отсутствует AndroidManifest.xml или classes.dex");
            }
        }
        return apk;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_CREATE_APK) {
            pickerOpen = false;
            if (resultCode != RESULT_OK || data == null || data.getData() == null) {
                closeOperation();
                return;
            }
            Uri uri = data.getData();
            if (!"content".equals(uri.getScheme())) {
                showError("Выбранное хранилище не предоставило content URI");
                return;
            }
            copyApk(uri);
        } else if (requestCode == REQUEST_UNKNOWN_SOURCES) {
            permissionPending = false;
            if (getPackageManager().canRequestPackageInstalls()) {
                startDirectInstall();
            } else {
                showCompleted("Установка отменена: разрешение Android не предоставлено.");
            }
        }
    }

    /** Copies the chosen APK and compares its SHA-256 with the exported file. */
    private void copyApk(final Uri uri) {
        if (copying) return;
        copying = true;
        status.setText("Экспортируем выбранный APK…");
        final android.content.Context app = getApplicationContext();
        final int mode = selectedMode;

        new Thread(new Runnable() {
            @Override public void run() {
                String failure = null;
                long copied = 0;
                try {
                    File source = findApk(mode);
                    long expected = source.length();
                    MessageDigest originalHash = MessageDigest.getInstance("SHA-256");

                    OutputStream raw = app.getContentResolver().openOutputStream(uri, "wt");
                    if (raw == null) throw new IOException("Не удалось открыть выбранный документ");
                    try (InputStream in = new BufferedInputStream(new FileInputStream(source));
                         OutputStream out = new BufferedOutputStream(raw)) {
                        byte[] buffer = new byte[32768];
                        int n;
                        while ((n = in.read(buffer)) != -1) {
                            copied += n;
                            if (copied > MAX_APK_BYTES) {
                                throw new IOException("Превышен лимит размера APK");
                            }
                            originalHash.update(buffer, 0, n);
                            out.write(buffer, 0, n);
                        }
                        out.flush();
                    }
                    if (copied != expected) {
                        throw new IOException("Исходный APK изменился во время экспорта");
                    }

                    MessageDigest exportedHash = MessageDigest.getInstance("SHA-256");
                    long checked = 0;
                    try (InputStream in = new BufferedInputStream(
                            app.getContentResolver().openInputStream(uri))) {
                        byte[] buffer = new byte[32768];
                        int n;
                        while ((n = in.read(buffer)) != -1) {
                            checked += n;
                            if (checked > MAX_APK_BYTES) {
                                throw new IOException("Экспортированный файл слишком большой");
                            }
                            exportedHash.update(buffer, 0, n);
                        }
                    }
                    if (checked != copied || !MessageDigest.isEqual(
                            originalHash.digest(), exportedHash.digest())) {
                        throw new IOException("Проверка SHA-256 экспортированного APK не пройдена");
                    }
                } catch (Exception error) {
                    failure = safeMessage(error.getMessage());
                }

                final String errorText = failure;
                final long bytes = copied;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        copying = false;
                        if (isFinishing() || isDestroyed()) return;
                        if (errorText != null) {
                            showError("Ошибка экспорта: " + errorText
                                    + "\n\nПроверьте выбранный файл: он может быть неполным.");
                        } else {
                            showCompleted("APK сохранён!\n" + bytes
                                    + " байт\nSHA-256 совпадает.\n\n"
                                    + "Установка не запускалась.");
                        }
                    }
                });
            }
        }, "dragon-apk-export-14-1").start();
    }

    private void showCompleted(String message) {
        completed = true;
        status.setText(message);
        new AlertDialog.Builder(this)
                .setTitle("CodeBox Dragon")
                .setMessage(message)
                .setPositiveButton("Закрыть", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) { closeOperation(); }
                })
                .setOnCancelListener(new DialogInterface.OnCancelListener() {
                    @Override public void onCancel(DialogInterface dialog) { closeOperation(); }
                }).show();
    }

    private void checkInstallPermission() {
        try {
            findApk(selectedMode);
        } catch (Exception error) {
            showError("Нельзя установить APK: " + safeMessage(error.getMessage()));
            return;
        }
        if (!getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(this)
                    .setTitle("Разрешение на установку")
                    .setMessage("Разрешите CodeBox Dragon устанавливать приложения из этого источника.")
                    .setNegativeButton("Отмена", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface dialog, int which) { closeOperation(); }
                    })
                    .setOnCancelListener(new DialogInterface.OnCancelListener() {
                        @Override public void onCancel(DialogInterface dialog) { closeOperation(); }
                    })
                    .setPositiveButton("Открыть настройки", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface dialog, int which) {
                            try {
                                permissionPending = true;
                                Intent settings = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                        Uri.parse("package:" + getPackageName()));
                                startActivityForResult(settings, REQUEST_UNKNOWN_SOURCES);
                            } catch (Exception error) {
                                permissionPending = false;
                                showError("Не удалось открыть настройки: " + error);
                            }
                        }
                    }).show();
        } else {
            startDirectInstall();
        }
    }

    // PackageInstaller stages the existing APK privately. No Downloads copy, SAF
    // picker, new content provider, re-signing or broad storage permission.
    private void startDirectInstall() {
        if (installStarted || copying) return;
        installStarted = true;
        status.setText("Подготавливаем APK к установке Android…");
        final Context app = getApplicationContext();
        final int mode = selectedMode;
        new Thread(new Runnable() {
            @Override public void run() {
                PackageInstaller installer = app.getPackageManager().getPackageInstaller();
                SharedPreferences prefs = app.getSharedPreferences(SESSION_PREFS, MODE_PRIVATE);
                int id = -1;
                PendingIntent callback = null;
                boolean committed = false;
                try {
                    File source = findApk(mode);
                    long expected = source.length();
                    PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                            PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                    params.setSize(expected);
                    if (Build.VERSION.SDK_INT >= 31) {
                        params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
                    }
                    id = installer.createSession(params);
                    String token = UUID.randomUUID().toString();
                    if (!prefs.edit().putString("session_" + id, token).commit()) {
                        throw new IOException("Не удалось сохранить состояние установки");
                    }
                    Intent result = new Intent(app, DragonApkExportActivity.class);
                    result.setAction(CALLBACK_ACTION);
                    result.setData(Uri.parse("codebox-dragon://install/" + id));
                    result.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    result.putExtra(EXTRA_PROJECT_NAME, projectName);
                    result.putExtra(EXTRA_ACTION, ACTION_INSTALL);
                    result.putExtra(EXTRA_READY_SCREEN, readyScreenEntry);
                    result.putExtra(EXTRA_TOKEN, token);
                    int flags = PendingIntent.FLAG_UPDATE_CURRENT;
                    if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
                    callback = PendingIntent.getActivity(app, id, result, flags);
                    try (PackageInstaller.Session session = installer.openSession(id)) {
                        try (InputStream in = new BufferedInputStream(new FileInputStream(source));
                             OutputStream out = session.openWrite("base.apk", 0, expected)) {
                            byte[] buffer = new byte[65536];
                            long copied = 0;
                            int n;
                            while ((n = in.read(buffer)) != -1) {
                                copied += n;
                                if (copied > expected || copied > MAX_APK_BYTES) {
                                    throw new IOException("Исходный APK изменился");
                                }
                                out.write(buffer, 0, n);
                            }
                            if (copied != expected) throw new IOException("APK скопирован не полностью");
                            session.fsync(out);
                        }
                        session.commit(callback.getIntentSender());
                        committed = true;
                    }
                } catch (Exception error) {
                    if (!committed) {
                        if (callback != null) callback.cancel();
                        if (id >= 0) {
                            try { installer.abandonSession(id); } catch (Exception ignored) { }
                            prefs.edit().remove("session_" + id).apply();
                        }
                    }
                    final String failure = safeMessage(error.getMessage());
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            installStarted = false;
                            if (!isFinishing() && !isDestroyed()) showError("Ошибка установки: " + failure);
                        }
                    });
                }
            }
        }, "dragon-apk-direct-install").start();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent != null && CALLBACK_ACTION.equals(intent.getAction())) {
            handleInstallStatus(intent);
        }
    }

    private void handleInstallStatus(Intent intent) {
        int id = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1);
        String token = intent.getStringExtra(EXTRA_TOKEN);
        SharedPreferences prefs = getSharedPreferences(SESSION_PREFS, MODE_PRIVATE);
        if (id < 0 || token == null || !token.equals(prefs.getString("session_" + id, null))) {
            showError("Недействительный ответ установщика Android.");
            return;
        }
        int result = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (result == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            installStarted = true;
            Intent confirmation = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirmation != null) {
                try {
                    status.setText("Подтвердите установку в системном окне Android.");
                    startActivity(confirmation);
                    return;
                } catch (Exception error) {
                    status.setText("Не удалось открыть системное подтверждение: " + safeMessage(error.getMessage()));
                }
            }
            try { getPackageManager().getPackageInstaller().abandonSession(id); }
            catch (Exception ignored) { }
            prefs.edit().remove("session_" + id).apply();
            installStarted = false;
            showError("Android не предоставил доступное окно подтверждения установки.");
            return;
        }
        prefs.edit().remove("session_" + id).apply();
        installStarted = false;
        if (result == PackageInstaller.STATUS_SUCCESS) {
            showCompleted("Android подтвердил успешную установку APK.");
        } else if (result == PackageInstaller.STATUS_FAILURE_ABORTED) {
            showCompleted("Установка отменена.");
        } else {
            showError("Установка не выполнена (код " + result + "): "
                    + safeMessage(intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)));
        }
    }

    private void showError(String message) {
        if (status != null) status.setText(message);
        new AlertDialog.Builder(this)
                .setTitle("CodeBox Dragon — APK")
                .setMessage(message)
                .setPositiveButton("Закрыть", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        finish();
                    }
                })
                .show();
    }

    private static String safeMessage(String message) {
        return message == null || message.trim().isEmpty()
                ? "неизвестная ошибка" : message;
    }

    private static boolean isSafeProjectName(String name) {
        return name != null && name.matches("[A-Za-z][A-Za-z0-9_]{0,49}");
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
