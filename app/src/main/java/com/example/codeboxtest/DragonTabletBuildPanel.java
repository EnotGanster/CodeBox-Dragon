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
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

/** Tablet build console. Existing Dragon builders/signers remain the source of truth. */
public final class DragonTabletBuildPanel extends LinearLayout {
    public interface EditorState {
        boolean hasUnsavedChanges();
        void focusEditor();
    }

    private static final int PURPLE = 0xFF6D35C2;
    private static final int NAVY = 0xFF1F3151;
    private static final int MUTED = 0xFF71809A;
    private static final int SOFT = 0xFFF2ECFB;
    private static final int OK = 0xFF1F8055;
    private final Activity activity;
    private final File project;
    private final EditorState editorState;
    private final TextView status;
    private final TextView log;
    private boolean busy;

    public DragonTabletBuildPanel(Activity activity, File project, EditorState editorState) {
        super(activity);
        if (activity == null || project == null || editorState == null) {
            throw new IllegalArgumentException("Нет Activity, проекта или редактора");
        }
        this.activity = activity;
        this.project = project;
        this.editorState = editorState;
        setOrientation(HORIZONTAL);
        setPadding(dp(9), dp(8), dp(9), dp(9));
        setBackground(bg(0xFFECE7F5, 17));
        final boolean shortWindow = activity.getResources().getConfiguration().screenHeightDp > 0
                && activity.getResources().getConfiguration().screenHeightDp < 500;
        final boolean wide = DragonTabletLayout.isWideWindow(activity) && !shortWindow;

        LinearLayout detail = new LinearLayout(activity);
        detail.setOrientation(VERTICAL);
        detail.setPadding(dp(12), dp(6), dp(11), dp(5));
        detail.setBackground(bg(Color.WHITE, 13));
        TextView title = label(wide ? "⚙  Сборка и журнал" : "⚙  Сборка", 15, NAVY, true);
        detail.addView(title);
        status = label("Готов к сборке · " + project.getName(), 12, MUTED, false);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.topMargin = dp(3);
        detail.addView(status, sp);
        log = label("Соберите APK или AAB. Готовый подписанный APK можно сразу установить через Android.",
                11, NAVY, false);
        log.setTextIsSelectable(true);
        log.setTypeface(Typeface.MONOSPACE);
        ScrollView logScroll = new ScrollView(activity);
        logScroll.addView(log);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, 0, 1);
        lp.topMargin = dp(5);
        detail.addView(logScroll, lp);

        if (wide) {
            LinearLayout.LayoutParams left = new LinearLayout.LayoutParams(0, -1, 1);
            left.rightMargin = dp(9);
            addView(detail, left);
            LinearLayout actions = new LinearLayout(activity);
            actions.setOrientation(VERTICAL);
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(dp(284), -1);
            addView(actions, ap);
            actions.addView(actionRow("▶  Собрать APK", "✍  Подписать APK", true),
                    new LinearLayout.LayoutParams(-1, 0, 1));
            actions.addView(actionRow("⬡  Собрать AAB", "⬇  Установить APK", false),
                    new LinearLayout.LayoutParams(-1, 0, 1));
            actions.addView(actionRow("📂  Открыть результат", "📋  Журнал", false),
                    new LinearLayout.LayoutParams(-1, 0, 1));
        } else {
            setOrientation(VERTICAL);
            if (shortWindow) {
                detail.setVisibility(View.GONE);
            }
            addView(detail, new LinearLayout.LayoutParams(-1, dp(shortWindow ? 0 : 55)));
            LinearLayout actionRow = new LinearLayout(activity);
            actionRow.setOrientation(HORIZONTAL);
            HorizontalScrollView scroll = new HorizontalScrollView(activity);
            scroll.setHorizontalScrollBarEnabled(false);
            scroll.addView(actionRow);
            addView(scroll, new LinearLayout.LayoutParams(-1, dp(51)));
            addAction(actionRow, "▶ Собрать APK", true);
            addAction(actionRow, "✍ Подписать", false);
            addAction(actionRow, "⬡ Собрать AAB", false);
            addAction(actionRow, "⬇ Установить APK", false);
            addAction(actionRow, "📂 Результат", false);
            addAction(actionRow, "📋 Журнал", false);
        }
    }

    private LinearLayout actionRow(String left, String right, boolean primary) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        addAction(row, left, primary);
        addAction(row, right, !primary && right.contains("Установить"));
        // Return to caller; parent is set by constructor.
        return row;
    }

    private void addAction(LinearLayout row, final String title, boolean primary) {
        TextView button = label(title, 11, primary ? Color.WHITE : PURPLE, true);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(5), dp(7), dp(5), dp(7));
        button.setMinHeight(dp(37));
        button.setBackground(bg(primary ? PURPLE : SOFT, 10));
        LinearLayout.LayoutParams p;
        if (DragonTabletLayout.isWideWindow(activity)) {
            p = new LinearLayout.LayoutParams(0, -1, 1);
        } else {
            p = new LinearLayout.LayoutParams(-2, -1);
        }
        p.rightMargin = dp(5);
        row.addView(button, p);
        button.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { handle(title); }
        });
    }

    private void handle(String title) {
        if (title.contains("Собрать APK")) { startApk(); return; }
        if (title.contains("Подписать")) { signApk(); return; }
        if (title.contains("Собрать AAB")) { startAab(); return; }
        if (title.contains("Установить APK")) {
            if (busy) { notice("Дождитесь окончания сборки"); return; }
            DragonTabletApkInstaller.install(activity, project, new DragonTabletApkInstaller.Observer() {
                @Override public void onMessage(String message) { showMessage(message); }
            });
            return;
        }
        if (title.contains("Результат")) { openResult(); return; }
        if (title.contains("Журнал")) { copyLog(); }
    }

    private boolean begin(String message) {
        if (busy) { notice("Другая операция уже выполняется"); return false; }
        if (editorState.hasUnsavedChanges()) {
            new AlertDialog.Builder(activity)
                    .setTitle("Есть несохранённые изменения")
                    .setMessage("Перед сборкой сохраните изменённые файлы в редакторе. Черновики ещё не включены в проект.")
                    .setPositiveButton("К редактору", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface dialog, int which) { editorState.focusEditor(); }
                    })
                    .setNegativeButton("Отмена", null)
                    .show();
            return false;
        }
        busy = true;
        status.setText(message);
        status.setTextColor(PURPLE);
        log.setText("Выполняется операция…\nПроект: " + project.getName());
        return true;
    }

    private interface Task { Result run() throws Exception; }
    private static final class Result {
        final boolean success;
        final String report;
        final File output;
        Result(boolean success, String report, File output) {
            this.success = success;
            this.report = report;
            this.output = output;
        }
    }
    private void execute(final Task task) {
        new Thread(new Runnable() {
            @Override public void run() {
                Result result;
                try { result = task.run(); }
                catch (Throwable error) { result = new Result(false, "Ошибка: " + error, null); }
                final Result done = result;
                activity.runOnUiThread(new Runnable() {
                    @Override public void run() {
                        busy = false;
                        if (activity.isFinishing() || activity.isDestroyed()) return;
                        status.setText(done.success ? "✓ Операция завершена" : "! Операция не завершена");
                        status.setTextColor(done.success ? OK : 0xFFAB6526);
                        log.setText(done.report);
                        if (done.success && done.output != null) notice("Готово: " + done.output.getName());
                    }
                });
            }
        }, "dragon-tablet-build").start();
    }

    private void startApk() {
        if (!begin("AAPT2 → ECJ → D8 → APK → v2…")) return;
        execute(new Task() {
            @Override public Result run() {
                DragonApkBuildFlow.Result result =
                        DragonApkBuildFlow.buildAndSign(activity.getApplicationContext(), project);
                return new Result(result.success, result.details, result.signedApk);
            }
        });
    }

    private void signApk() {
        if (!begin("Подпись существующего unsigned APK…")) return;
        execute(new Task() {
            @Override public Result run() throws Exception {
                File parent = outputDirectory();
                File unsigned = new File(parent, project.getName() + "-unsigned.apk");
                if (!unsigned.isFile() || Files.isSymbolicLink(unsigned.toPath())) {
                    throw new IOException("Нет неподписанного APK. Сначала нажмите «Собрать APK».");
                }
                DragonApkV2Signer.Result result =
                        DragonApkV2Signer.sign(activity.getApplicationContext(), unsigned);
                return new Result(result.success, result.details, result.signedApk);
            }
        });
    }

    private void startAab() {
        if (!begin("AAB protobuf → контейнер → JAR/CMS…")) return;
        execute(new Task() {
            @Override public Result run() {
                Context app = activity.getApplicationContext();
                StringBuilder details = new StringBuilder("CodeBox Dragon — планшетная сборка AAB\n\n");
                DragonAabModuleBuilder.Result module = DragonAabModuleBuilder.prepare(app, project);
                details.append(module.details).append("\n\n");
                if (!module.success || module.baseModuleZip == null) {
                    return new Result(false, details.toString(), null);
                }
                DragonAabArchiveBuilder.Result archive =
                        DragonAabArchiveBuilder.assemble(app, module.baseModuleZip);
                details.append(archive.details).append("\n\n");
                if (!archive.success || archive.unsignedBundle == null) {
                    return new Result(false, details.toString(), null);
                }
                DragonAabJarSigner.Result signed =
                        DragonAabJarSigner.sign(app, archive.unsignedBundle);
                details.append(signed.details).append("\n\n");
                if (signed.success && signed.signedBundle != null) {
                    details.append("Подписанный AAB создан. Для проверки конкретного AAB откройте Bundletool validate в модуле сборки.\n");
                }
                return new Result(signed.success, details.toString(), signed.signedBundle);
            }
        });
    }

    private File outputDirectory() throws IOException {
        String name = project.getName();
        if (!name.matches("[A-Za-z][A-Za-z0-9_]{0,49}")) {
            throw new IOException("Некорректное имя проекта");
        }
        File root = new File(activity.getFilesDir(), "build-output").getCanonicalFile();
        File target = new File(root, name).getCanonicalFile();
        if (!target.getParentFile().equals(root) || !target.isDirectory()
                || Files.isSymbolicLink(target.toPath())) {
            throw new IOException("Папка результата сборки недоступна");
        }
        return target;
    }

    private void openResult() {
        File folder;
        try { folder = outputDirectory(); }
        catch (Exception ex) { notice("Пока нет результата. Сначала соберите проект."); return; }
        final boolean apk = new File(folder, project.getName() + "-signed.apk").isFile()
                || new File(folder, project.getName() + "-bundletool-universal.apk").isFile();
        final boolean aab = new File(folder, project.getName() + "-signed.aab").isFile();
        if (!apk && !aab) { notice("Подписанных APK/AAB пока нет"); return; }
        if (apk && !aab) { openApkExport(); return; }
        if (aab && !apk) { openAabExport(); return; }
        new AlertDialog.Builder(activity)
                .setTitle("Открыть результат")
                .setItems(new String[]{"Подписанный APK / universal APK", "Подписанный AAB"},
                        new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface dialog, int which) {
                                if (which == 0) openApkExport(); else openAabExport();
                            }
                        }).show();
    }
    private void openApkExport() {
        Intent intent = new Intent(activity, DragonApkExportActivity.class);
        intent.putExtra(DragonApkExportActivity.EXTRA_PROJECT_NAME, project.getName());
        activity.startActivity(intent);
    }
    private void openAabExport() {
        Intent intent = new Intent(activity, DragonAabExportActivity.class);
        intent.putExtra(DragonAabExportActivity.EXTRA_PROJECT_NAME, project.getName());
        activity.startActivity(intent);
    }
    private void copyLog() {
        String text = log.getText().toString();
        ClipboardManager cb = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cb != null) {
            cb.setPrimaryClip(ClipData.newPlainText("CodeBox Dragon — сборка", text));
            notice("Журнал скопирован");
        }
    }
    private void showMessage(String message) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        status.setText(message);
    }
    private void notice(String text) { Toast.makeText(activity, text, Toast.LENGTH_LONG).show(); }
    private TextView label(String s, int size, int color, boolean bold) {
        TextView view = new TextView(activity);
        view.setText(s);
        view.setTextColor(color);
        view.setTextSize(size);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }
    private int dp(float n) { return DragonTabletLayout.dp(activity, n); }
    private GradientDrawable bg(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }
}
