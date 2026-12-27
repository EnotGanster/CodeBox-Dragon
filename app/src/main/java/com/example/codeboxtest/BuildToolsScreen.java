package com.example.codeboxtest;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Only build/export controls belong here. All self-tests, installers, key
 * checks and toolchain diagnostics are on DragonSettingsScreen.
 * Proven DragonApkBuildFlow and signer are used unchanged.
 */
public final class BuildToolsScreen {
    public interface Listener {
        void onBuildToolsBack();
        void onChooseAndroidJar(File project);
        void onChooseToolchainZip(File project);
    }

    private static final int PURPLE = 0xFF6135A9;
    private static final int PURPLE_DARK = 0xFF422178;
    private static final int NAVY = 0xFF213252;
    private static final int MUTED = 0xFF6C7789;
    private static final int BG = 0xFFF5F4FA;

    private final Activity activity;
    private final File project;
    private final Listener listener;
    private final LinearLayout root;
    private final TextView report;
    private final TextView status;
    private final ScrollView page;
    private final AtomicBoolean busy = new AtomicBoolean(false);
    private final Button buildButton;
    private final Button prepareAabButton;
    private final Button assembleAabButton;
    private final Button signAabButton;

    public BuildToolsScreen(Activity activity, File project, Listener listener) {
        if (activity == null || project == null || listener == null)
            throw new IllegalArgumentException("Не указан экран, проект или обработчик");
        this.activity = activity;
        this.project = project;
        this.listener = listener;
        root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        page = new ScrollView(activity);
        page.setFillViewport(true);
        root.addView(page, new LinearLayout.LayoutParams(-1, -1));
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(17), dp(16), dp(24));
        page.addView(body);

        LinearLayout header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = label("❮", 25, PURPLE, true);
        back.setGravity(Gravity.CENTER);
        back.setBackground(shape(0xFFECE4FA, 14));
        header.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) { BuildToolsScreen.this.listener.onBuildToolsBack(); }
        });
        LinearLayout names = new LinearLayout(activity);
        names.setOrientation(LinearLayout.VERTICAL);
        names.addView(label("Сборка проекта", 21, NAVY, true));
        names.addView(label(project.getName(), 13, MUTED, false));
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, -2, 1);
        np.leftMargin = dp(12);
        header.addView(names, np);
        body.addView(header);

        LinearLayout hero = card();
        GradientDrawable gradient = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF8653DB, 0xFF4D269F});
        gradient.setCornerRadius(dp(24));
        hero.setBackground(gradient);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2);
        hp.topMargin = dp(18);
        body.addView(hero, hp);
        add(hero, label("CODEBOX DRAGON  ·  OFFLINE", 11, 0xFFF1E8FF, true), 0);
        add(hero, label("Собрать Android APK", 22, Color.WHITE, true), dp(9));
        add(hero, label("AAPT2 → ECJ → D8 → ZIP → подпись v2", 13, 0xFFF2EBFF, false), dp(8));
        buildButton = new Button(activity);
        buildButton.setText("СОБРАТЬ APK");
        buildButton.setTextSize(16);
        buildButton.setAllCaps(false);
        buildButton.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        buildButton.setTextColor(PURPLE_DARK);
        buildButton.setBackground(shape(Color.WHITE, 14));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, dp(54));
        bp.topMargin = dp(18);
        hero.addView(buildButton, bp);
        buildButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) { startBuild(); }
        });
        status = label("Готов к сборке. Проверка среды — в «Настройках».", 12, 0xFFEDE5FC, false);
        add(hero, status, dp(10));

        LinearLayout aab = card();
        aab.addView(label("Android App Bundle (AAB)", 17, NAVY, true));
        add(aab, label("Рабочие этапы: AAPT2 protobuf → base-module.zip → "
                + "AAB → подпись JAR/CMS и криптографическая проверка. "
                + "До публикации необходима официальная проверка Bundletool.",
                13, MUTED, false), dp(7));
        prepareAabButton = new Button(activity);
        prepareAabButton.setText("ТЕСТ AAB: PROTO + BASE MODULE");
        prepareAabButton.setTextSize(13);
        prepareAabButton.setAllCaps(false);
        prepareAabButton.setTextColor(PURPLE_DARK);
        prepareAabButton.setBackground(shape(0xFFF0E9FB, 14));
        LinearLayout.LayoutParams aabBp = new LinearLayout.LayoutParams(-1, dp(49));
        aabBp.topMargin = dp(10);
        aab.addView(prepareAabButton, aabBp);
        prepareAabButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) { startAabModule(); }
        });
        assembleAabButton = new Button(activity);
        assembleAabButton.setText("ТЕСТ AAB: СОБРАТЬ КОНТЕЙНЕР");
        assembleAabButton.setTextSize(13);
        assembleAabButton.setAllCaps(false);
        assembleAabButton.setTextColor(PURPLE_DARK);
        assembleAabButton.setBackground(shape(0xFFF0E9FB, 14));
        LinearLayout.LayoutParams abp = new LinearLayout.LayoutParams(-1, dp(49));
        abp.topMargin = dp(9);
        aab.addView(assembleAabButton, abp);
        assembleAabButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) { startAabContainer(); }
        });
        signAabButton = new Button(activity);
        signAabButton.setText("СОБРАТЬ AAB (JAR/CMS)");
        signAabButton.setTextSize(14);
        signAabButton.setAllCaps(false);
        signAabButton.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        signAabButton.setTextColor(Color.WHITE);
        signAabButton.setBackground(shape(PURPLE, 14));
        LinearLayout.LayoutParams sbp = new LinearLayout.LayoutParams(-1, dp(54));
        sbp.topMargin = dp(12);
        aab.addView(signAabButton, sbp);
        signAabButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) { startAabSigning(); }
        });
        add(aab, label("AAB проверяется настоящим Bundletool. "
                + "Для теста установки используйте universal.apk из build-apks.", 12, MUTED, false), dp(10));
        TextView exportAab = actionButton("Экспортировать подписанный AAB");
        add(aab, exportAab, dp(10));
        TextView validateAab = actionButton("ПРОВЕРИТЬ AAB (BUNDLETOOL)");
        add(aab, validateAab, dp(9));
        validateAab.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startBundletoolValidation(); }
        });
        TextView buildApks = actionButton("ТЕСТ APK ИЗ AAB (BUNDLETOOL)");
        add(aab, buildApks, dp(9));
        buildApks.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startBundletoolBuildApks(); }
        });
        exportAab.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openAabExport(); }
        });
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-1, -2);
        ap.topMargin = dp(14);
        body.addView(aab, ap);

        LinearLayout export = card();
        export.addView(label("Готовый APK", 17, NAVY, true));
        add(export, label("Сохранить подписанный файл в Загрузки или открыть системный установщик.", 13, MUTED, false), dp(7));
        TextView exportButton = actionButton("Экспортировать / установить APK");
        add(export, exportButton, dp(12));
        exportButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) { openExport(); }
        });
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(-1, -2);
        ep.topMargin = dp(14);
        body.addView(export, ep);

        LinearLayout recovery = card();
        recovery.addView(label("Dragon Recovery", 17, NAVY, true));
        add(recovery, label("Диагностика, резервные копии и история файлов.", 13, MUTED, false), dp(7));
        TextView recoveryButton = actionButton("ЦЕНТР ВОССТАНОВЛЕНИЯ");
        add(recovery, recoveryButton, dp(10));
        recoveryButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (busy.get()) {
                    Toast.makeText(activity, "Дождитесь завершения сборки", Toast.LENGTH_SHORT).show();
                    return;
                }
                DragonRecoveryCenter.show(activity, project);
            }
        });
        LinearLayout.LayoutParams recoveryParams = new LinearLayout.LayoutParams(-1, -2);
        recoveryParams.topMargin = dp(14);
        body.addView(recovery, recoveryParams);

        LinearLayout logCard = card();
        LinearLayout logHeader = new LinearLayout(activity);
        logHeader.setGravity(Gravity.CENTER_VERTICAL);
        logHeader.addView(label("Журнал сборки", 17, NAVY, true),
                new LinearLayout.LayoutParams(0, -2, 1));
        TextView copy = label("Копировать", 13, PURPLE, true);
        copy.setPadding(dp(8), dp(10), 0, dp(10));
        logHeader.addView(copy);
        logCard.addView(logHeader);
        report = label("Нажмите «СОБРАТЬ APK». Тестирование системы и инструментов находится в «Настройках».",
                12, NAVY, false);
        report.setTextIsSelectable(true);
        report.setPadding(dp(12), dp(12), dp(12), dp(12));
        report.setBackground(shape(BG, 12));
        add(logCard, report, dp(9));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(14);
        body.addView(logCard, lp);
        copy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                ClipboardManager cb = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cb != null) {
                    cb.setPrimaryClip(ClipData.newPlainText("CodeBox Dragon APK log", report.getText()));
                    Toast.makeText(activity, "Журнал скопирован", Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    public View getView() { return root; }
    public File getProject() { return project; }
    /** Compatibility with existing installer callbacks in MainActivity. */
    public void refreshReport() {
        report.setText("Инструменты обновлены. Проверка проводится в разделе «Настройки»." );
    }

    private void startBuild() {
        if (!busy.compareAndSet(false, true)) {
            report.setText("Сборка уже выполняется.");
            return;
        }
        buildButton.setEnabled(false);
        prepareAabButton.setEnabled(false);
        assembleAabButton.setEnabled(false);
        signAabButton.setEnabled(false);
        status.setText("Выполняется полная автономная сборка…");
        report.setText("Компиляция AAPT2 → ECJ → D8, упаковка, подпись и проверка v2…");
        final Context app = activity.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                final DragonApkBuildFlow.Result result = DragonApkBuildFlow.buildAndSign(app, project);
                activity.runOnUiThread(new Runnable() {
                    @Override public void run() {
                        busy.set(false);
                        buildButton.setEnabled(true);
                        prepareAabButton.setEnabled(true);
                        assembleAabButton.setEnabled(true);
                        signAabButton.setEnabled(true);
                        if (activity.isFinishing() || activity.isDestroyed() || root.getParent() == null) return;
                        report.setText(result.details);
                        status.setText(result.success ? "APK собран, подписан и проверен" : "Ошибка — см. журнал");
                        if (result.success) {
                            new AlertDialog.Builder(activity)
                                    .setTitle("APK успешно собран")
                                    .setMessage("Проект: " + project.getName()
                                            + "\nФайл: " + result.signedApk.getName()
                                            + "\nРазмер: " + result.signedApk.length()
                                            + " байт\n\nЭкспортировать готовый APK?")
                                    .setNegativeButton("Позже", null)
                                    .setPositiveButton("Экспортировать", new DialogInterface.OnClickListener() {
                                        @Override public void onClick(DialogInterface dialog, int which) {
                                            openExport();
                                        }
                                    }).show();
                        }
                    }
                });
            }
        }, "dragon-apk-build").start();
    }

    private void startAabModule() {
        if (!busy.compareAndSet(false, true)) {
            Toast.makeText(activity, "Другая сборка ещё выполняется", Toast.LENGTH_SHORT).show();
            return;
        }
        buildButton.setEnabled(false);
        prepareAabButton.setEnabled(false);
        assembleAabButton.setEnabled(false);
        signAabButton.setEnabled(false);
        status.setText("Проверяем AAB protobuf и base module…");
        report.setText("AAPT2 --proto-format → base-module.zip. Это ещё НЕ готовый AAB.");
        final Context app = activity.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                final DragonAabModuleBuilder.Result result =
                        DragonAabModuleBuilder.prepare(app, project);
                activity.runOnUiThread(new Runnable() {
                    @Override public void run() {
                        busy.set(false);
                        buildButton.setEnabled(true);
                        prepareAabButton.setEnabled(true);
                        assembleAabButton.setEnabled(true);
                        signAabButton.setEnabled(true);
                        if (activity.isFinishing() || activity.isDestroyed() || root.getParent() == null) return;
                        report.setText(result.details);
                        status.setText(result.success ?
                                "AAB base-module.zip подготовлен" : "Ошибка AAB proto — см. журнал");
                        if (result.success) {
                            new AlertDialog.Builder(activity)
                                    .setTitle("Базовый модуль AAB готов")
                                    .setMessage("Создан: " + result.baseModuleZip.getName()
                                            + "\nРазмер: " + result.baseModuleZip.length()
                                            + " байт\n\nСледующий этап: Bundletool и подпись AAB. "
                                            + "Это ещё НЕ файл для Google Play.")
                                    .setPositiveButton("Понятно", null).show();
                        }
                    }
                });
            }
        }, "dragon-aab-proto").start();
    }


    /** Creates a locally assembled, unsigned AAB-format container for verification. */
    private void startAabContainer() {
        if (!busy.compareAndSet(false, true)) {
            Toast.makeText(activity, "Другая сборка ещё выполняется", Toast.LENGTH_SHORT).show();
            return;
        }
        buildButton.setEnabled(false);
        prepareAabButton.setEnabled(false);
        assembleAabButton.setEnabled(false);
        signAabButton.setEnabled(false);
        status.setText("Подготавливаем AAB и проверяем контейнер…");
        report.setText("AAPT2 protobuf → base-module.zip → BundleConfig.pb → неподписанный AAB. ");
        final Context app = activity.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                DragonAabModuleBuilder.Result module = DragonAabModuleBuilder.prepare(app, project);
                final DragonAabArchiveBuilder.Result result = module.success
                        ? DragonAabArchiveBuilder.assemble(app, module.baseModuleZip)
                        : null;
                final String details = module.details + (result == null ? ""
                        : "\n\n========== AAB КОНТЕЙНЕР ==========\n" + result.details);
                activity.runOnUiThread(new Runnable() {
                    @Override public void run() {
                        busy.set(false);
                        buildButton.setEnabled(true);
                        prepareAabButton.setEnabled(true);
                        assembleAabButton.setEnabled(true);
                        signAabButton.setEnabled(true);
                        if (activity.isFinishing() || activity.isDestroyed()
                                || root.getParent() == null) return;
                        report.setText(details);
                        boolean ok = result != null && result.success;
                        status.setText(ok ? "Неподписанный контейнер AAB подготовлен"
                                : "Подготовка AAB не завершена — см. журнал");
                        if (ok) {
                            new AlertDialog.Builder(activity)
                                    .setTitle("Структура AAB подготовлена")
                                    .setMessage("Файл: " + result.unsignedBundle.getName()
                                            + "\nРазмер: " + result.unsignedBundle.length()
                                            + " байт\n\nНе публикуйте этот файл: "
                                            + "нужны проверка Bundletool и подпись JAR/CMS.")
                                    .setPositiveButton("Понятно", null).show();
                        }
                    }
                });
            }
        }, "dragon-aab-container").start();
    }

    /** Full AAB test: prepare proto, assemble and sign; bundletool still required. */
    private void startAabSigning() {
        if (!busy.compareAndSet(false, true)) {
            Toast.makeText(activity, "Другая сборка ещё выполняется", Toast.LENGTH_SHORT).show();
            return;
        }
        buildButton.setEnabled(false);
        prepareAabButton.setEnabled(false);
        assembleAabButton.setEnabled(false);
        signAabButton.setEnabled(false);
        status.setText("Готовим и подписываем AAB…");
        report.setText("AAPT2 protobuf → base module → AAB → JAR/CMS подпись → проверка…");
        final Context app = activity.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                DragonAabModuleBuilder.Result module = DragonAabModuleBuilder.prepare(app, project);
                DragonAabArchiveBuilder.Result archive = module.success
                        ? DragonAabArchiveBuilder.assemble(app, module.baseModuleZip) : null;
                final DragonAabJarSigner.Result signature = archive != null && archive.success
                        ? DragonAabJarSigner.sign(app, archive.unsignedBundle) : null;
                StringBuilder details = new StringBuilder(module.details);
                if (archive != null) details.append("\n\n====== КОНТЕЙНЕР AAB ======\n")
                        .append(archive.details);
                if (signature != null) details.append("\n\n====== ПОДПИСЬ AAB ======\n")
                        .append(signature.details);
                final String log = details.toString();
                activity.runOnUiThread(new Runnable() {
                    @Override public void run() {
                        busy.set(false);
                        buildButton.setEnabled(true);
                        prepareAabButton.setEnabled(true);
                        assembleAabButton.setEnabled(true);
                        signAabButton.setEnabled(true);
                        if (activity.isFinishing() || activity.isDestroyed()
                                || root.getParent() == null) return;
                        report.setText(log);
                        boolean ok = signature != null && signature.success;
                        status.setText(ok ? "AAB подписан и проверен; Bundletool ещё не проверял"
                                : "AAB не готов — подробности в журнале");
                        if (ok) {
                            new AlertDialog.Builder(activity)
                                    .setTitle("AAB подписан (JAR/CMS)")
                                    .setMessage("Файл: " + signature.signedBundle.getName()
                                            + "\nРазмер: " + signature.signedBundle.length()
                                            + " байт\n\nКриптографическая подпись проверена. "
                                            + "Перед публикацией обязательна отдельная проверка Bundletool.")
                                    .setNegativeButton("Позже", null)
                                    .setPositiveButton("Экспортировать AAB", new DialogInterface.OnClickListener() {
                                        @Override public void onClick(DialogInterface dialog, int which) {
                                            openAabExport();
                                        }
                                    }).show();
                        }
                    }
                });
            }
        }, "dragon-aab-jar-sign").start();
    }

    /** Checks the signed AAB with genuine Bundletool, off the UI thread. */
    private void startBundletoolValidation() {
        if (!busy.compareAndSet(false, true)) {
            Toast.makeText(activity, "Другая операция ещё выполняется", Toast.LENGTH_SHORT).show();
            return;
        }
        buildButton.setEnabled(false);
        prepareAabButton.setEnabled(false);
        assembleAabButton.setEnabled(false);
        signAabButton.setEnabled(false);
        status.setText("Bundletool проверяет подписанный AAB…");
        report.setText("Проверка JAR/CMS → загрузка DEX Bundletool 1.18.2 → официальная validate.");
        final Context app = activity.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                final DragonBundletoolValidator.Result result =
                        DragonBundletoolValidator.validate(app, project);
                activity.runOnUiThread(new Runnable() {
                    @Override public void run() {
                        busy.set(false);
                        buildButton.setEnabled(true);
                        prepareAabButton.setEnabled(true);
                        assembleAabButton.setEnabled(true);
                        signAabButton.setEnabled(true);
                        if (activity.isFinishing() || activity.isDestroyed()
                                || root.getParent() == null) return;
                        report.setText(result.details);
                        status.setText(result.success
                                ? "Bundletool validate: OK"
                                : "Bundletool validate: ошибка — см. журнал");
                        if (result.success) {
                            new AlertDialog.Builder(activity)
                                    .setTitle("Bundletool: проверка пройдена")
                                    .setMessage("Подписанный AAB прошёл официальную проверку Bundletool. "
                                            + "Проверка требований Google Play — отдельный этап.")
                                    .setPositiveButton("Понятно", null).show();
                        }
                    }
                });
            }
        }, "dragon-bundletool-validate").start();
    }

    /** Real build-apks + APK signature verification on a worker thread. */
    private void startBundletoolBuildApks() {
        if (!busy.compareAndSet(false, true)) {
            Toast.makeText(activity, "Другая операция ещё выполняется", Toast.LENGTH_SHORT).show();
            return;
        }
        buildButton.setEnabled(false);
        prepareAabButton.setEnabled(false);
        assembleAabButton.setEnabled(false);
        signAabButton.setEnabled(false);
        status.setText("Bundletool создаёт универсальный APK из AAB…");
        report.setText("Bundletool validate → build-apks UNIVERSAL → apksig verify…");
        final Context app = activity.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                final DragonBundletoolApksBuilder.Result result =
                        DragonBundletoolApksBuilder.build(app, project);
                activity.runOnUiThread(new Runnable() {
                    @Override public void run() {
                        busy.set(false);
                        buildButton.setEnabled(true);
                        prepareAabButton.setEnabled(true);
                        assembleAabButton.setEnabled(true);
                        signAabButton.setEnabled(true);
                        if (activity.isFinishing() || activity.isDestroyed()
                                || root.getParent() == null) return;
                        report.setText(result.details);
                        status.setText(result.success
                                ? "Bundletool build-apks: OK"
                                : "Bundletool build-apks: ошибка — см. журнал");
                        if (result.success) {
                            new AlertDialog.Builder(activity)
                                    .setTitle("APK из AAB создан")
                                    .setMessage("Bundletool создал .apks и universal.apk. "
                                            + "Подпись APK проверена. "
                                            + "Фактическая установка ещё не проверена.\n\n"
                                            + "APK: " + result.universalApk.getName())
                                    .setPositiveButton("Понятно", null).show();
                        }
                    }
                });
            }
        }, "dragon-bundletool-build-apks").start();
    }

    private void openAabExport() {
        if (busy.get()) {
            Toast.makeText(activity, "Дождитесь завершения сборки", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent intent = new Intent(activity, DragonAabExportActivity.class);
        intent.putExtra(DragonAabExportActivity.EXTRA_PROJECT_NAME, project.getName());
        activity.startActivity(intent);
    }

    private void openExport() {
        if (busy.get()) {
            Toast.makeText(activity, "Дождитесь завершения сборки", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent intent = new Intent(activity, DragonApkExportActivity.class);
        intent.putExtra(DragonApkExportActivity.EXTRA_PROJECT_NAME, project.getName());
        activity.startActivity(intent);
    }

    private LinearLayout card() {
        LinearLayout view = new LinearLayout(activity);
        view.setOrientation(LinearLayout.VERTICAL);
        view.setPadding(dp(17), dp(17), dp(17), dp(17));
        view.setBackground(shape(Color.WHITE, 19));
        view.setElevation(dp(2));
        return view;
    }
    private TextView actionButton(String title) {
        TextView button = label(title, 15, PURPLE, true);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(12), dp(10), dp(12), dp(10));
        button.setMinHeight(dp(50));
        button.setBackground(shape(0xFFF0E9FB, 14));
        return button;
    }
    private TextView label(String text, int size, int color, boolean bold) {
        TextView label = new TextView(activity);
        label.setText(text);
        label.setTextColor(color);
        label.setTextSize(size);
        if (bold) label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return label;
    }
    private void add(LinearLayout parent, View child, int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = top;
        parent.addView(child, lp);
    }
    private GradientDrawable shape(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }
    private int dp(float value) {
        return (int) (value * activity.getResources().getDisplayMetrics().density + 0.5f);
    }
}
