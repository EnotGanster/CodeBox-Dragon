package com.example.codeboxtest;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Window;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;

/** Project overview with an illustrated four-action popup menu. */
public final class ProjectsScreen {
    public interface Listener {
        void onBack();
        void onCreateProject();
        void onOpenProject(File project);
        void onDeleteProject(File project);
        void onImportZip(File project);
        void onSendProjectToLibrary(File project);
    }

    private static final int BG = 0xFFF4F6FA;
    private static final int PRIMARY = 0xFF8059B2;
    private static final int TEXT = 0xFF172B4D;
    private static final int MUTED = 0xFF64748B;
    private final Activity activity;
    private final ProjectManager manager;
    private final Listener listener;
    private final FrameLayout view;
    private final LinearLayout list;
    private volatile boolean exportRunning;

    public ProjectsScreen(Activity activity, ProjectManager manager, Listener listener) {
        if (activity == null || manager == null || listener == null) {
            throw new IllegalArgumentException("Activity, ProjectManager и Listener обязательны");
        }
        this.activity = activity;
        this.manager = manager;
        this.listener = listener;
        view = new FrameLayout(activity);
        view.setBackgroundColor(BG);
        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        view.addView(page, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(20), dp(14), dp(20), dp(12));
        TextView back = label("❮", 25, TEXT, true);
        back.setGravity(Gravity.CENTER);
        back.setBackground(background(Color.WHITE, 18));
        header.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { listener.onBack(); }
        });
        LinearLayout titles = new LinearLayout(activity);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -2, 1);
        tp.leftMargin = dp(14);
        titles.addView(label("Мои проекты", 22, TEXT, true));
        titles.addView(label("Все Android-проекты в одном месте", 12, MUTED, false));
        header.addView(titles, tp);
        page.addView(header);

        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(20), dp(12), dp(20), dp(18));
        scroll.addView(list);
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        TextView create = label("＋  Создать проект", 17, Color.WHITE, true);
        create.setGravity(Gravity.CENTER);
        create.setBackground(background(PRIMARY, 20));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, dp(56));
        cp.setMargins(dp(20), dp(8), dp(20), dp(20));
        page.addView(create, cp);
        create.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { listener.onCreateProject(); }
        });
        refresh();
    }

    public View getView() { return view; }

    public void refresh() {
        list.removeAllViews();
        File[] projects;
        try { projects = manager.listProjects(); }
        catch (IOException e) {
            list.addView(label("Ошибка загрузки проектов: " + e.getMessage(), 15, TEXT, false));
            return;
        }
        list.addView(label("Всего проектов: " + projects.length, 14, PRIMARY, true));
        TextView heading = label("Рабочее пространство", 18, TEXT, true);
        heading.setPadding(0, dp(17), 0, dp(12));
        list.addView(heading);
        if (projects.length == 0) list.addView(label("Проектов пока нет. Создайте первый проект.", 15, MUTED, false));
        for (File project : projects) addProjectCard(project);
    }

    private void addProjectCard(final File project) {
        LinearLayout card = new LinearLayout(activity);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(16), dp(10), dp(16));
        card.setBackground(background(Color.WHITE, 22));
        card.setElevation(dp(2));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
        cp.bottomMargin = dp(12);
        list.addView(card, cp);

        TextView icon = label("📱", 25, PRIMARY, false);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(background(0xFFF0E8FF, 16));
        card.addView(icon, new LinearLayout.LayoutParams(dp(54), dp(58)));
        LinearLayout info = new LinearLayout(activity);
        info.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(0, -2, 1);
        ip.leftMargin = dp(12);
        card.addView(info, ip);
        info.addView(label(project.getName(), 18, TEXT, true));
        File[] children = project.listFiles();
        info.addView(label("Android Java · " + (children == null ? 0 : children.length)
                + " элементов", 12, MUTED, false));
        TextView open = label("Открыть проект", 14, PRIMARY, true);
        open.setPadding(0, dp(8), 0, 0);
        info.addView(open);

        TextView menu = label("⋮", 26, TEXT, true);
        menu.setGravity(Gravity.CENTER);
        menu.setContentDescription("Действия с проектом " + project.getName());
        card.addView(menu, new LinearLayout.LayoutParams(dp(40), dp(50)));
        menu.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View anchor) { showMenu(anchor, project); }
        });
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { listener.onOpenProject(project); }
        });
        card.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) { listener.onDeleteProject(project); return true; }
        });
    }

    /**
     * Menu is pinned to the upper-right corner of the project screen,
     * regardless of which project's three-dot button was pressed.
     * A scrolling container keeps every action reachable on short screens.
     */
    private void showMenu(View anchor, final File project) {
        final int screenWidth = view.getWidth() > 0
                ? view.getWidth() : activity.getResources().getDisplayMetrics().widthPixels;
        final int width = Math.min(dp(318), Math.max(dp(1), screenWidth - dp(28)));

        final LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(10), dp(10), dp(10), dp(10));
        body.setBackground(background(Color.WHITE, 21));

        final ScrollView scroller = new ScrollView(activity);
        scroller.setFillViewport(false);
        scroller.setVerticalScrollBarEnabled(false);
        scroller.addView(body, new ScrollView.LayoutParams(-1, -2));

        final PopupWindow popup = new PopupWindow(scroller, width, -2, true);
        popup.setBackgroundDrawable(background(Color.WHITE, 21));
        popup.setElevation(dp(9));
        popup.setOutsideTouchable(true);

        addMenuAction(body, "✓", "Открыть", 0xFF158A40, 0xFFE7F7EB, popup,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { listener.onOpenProject(project); }
                });
        addMenuAction(body, "✕", "Удалить", 0xFFBF3636, 0xFFFFECEC, popup,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { listener.onDeleteProject(project); }
                });
        addMenuAction(body, "📦", "Импортировать из ZIP", TEXT, 0xFFF6F6FA, popup,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { listener.onImportZip(project); }
                });
        addMenuAction(body, "↥", "Экспортировать в ZIP", PRIMARY, 0xFFF1E9FA, popup,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { showExportDialog(project); }
                });
        addMenuAction(body, "🧑📚", "Отправить в библиотеку проектов", PRIMARY, 0xFFF1E9FA,
                popup, new View.OnClickListener() {
                    @Override public void onClick(View v) { listener.onSendProjectToLibrary(project); }
                });

        // Measure the complete list, then constrain it to the available screen height.
        body.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        final int screenHeight = view.getHeight() > 0
                ? view.getHeight() : activity.getResources().getDisplayMetrics().heightPixels;
        final int maxHeight = Math.max(dp(120), screenHeight - dp(28));
        popup.setHeight(Math.min(body.getMeasuredHeight(), maxHeight));

        // Coordinates are relative to the app window; the system status bar stays visible.
        popup.showAtLocation(view, Gravity.TOP | Gravity.RIGHT, dp(14), dp(14));
    }

    private void addMenuAction(LinearLayout parent, String icon, String title, int tint, int fill,
                               final PopupWindow popup, final View.OnClickListener action) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(8), dp(9), dp(8));
        row.setBackground(background(fill, 14));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
        rp.bottomMargin = dp(5);
        parent.addView(row, rp);
        TextView symbol = label(icon, icon.length() > 2 ? 16 : 22, tint, true);
        symbol.setGravity(Gravity.CENTER);
        row.addView(symbol, new LinearLayout.LayoutParams(dp(43), dp(46)));
        TextView titleView = label(title, 15, tint, true);
        titleView.setPadding(dp(7), 0, 0, 0);
        row.addView(titleView, new LinearLayout.LayoutParams(0, -2, 1));
        row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { popup.dismiss(); action.onClick(v); }
        });
    }

    /** Exports without changing MainActivity's Listener contract. */
    private void showExportDialog(final File project) {
        if (exportRunning) {
            Toast.makeText(activity, "Экспорт уже выполняется", Toast.LENGTH_SHORT).show();
            return;
        }
        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(20), dp(22), dp(20), dp(21));
        panel.setBackground(roundedGradient(0xFFFFFFFF, 0xFFF7F3FD, 25,
                0xFFE6DAF4, 1));

        LinearLayout heading = new LinearLayout(activity);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView symbol = label("📦", 30, PRIMARY, false);
        symbol.setGravity(Gravity.CENTER);
        symbol.setBackground(background(0xFFEEE3FA, 17));
        heading.addView(symbol, new LinearLayout.LayoutParams(dp(58), dp(60)));
        LinearLayout titleGroup = new LinearLayout(activity);
        titleGroup.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, -2, 1f);
        titleParams.leftMargin = dp(12);
        heading.addView(titleGroup, titleParams);
        titleGroup.addView(label("Экспорт проекта", 20, TEXT, true));
        titleGroup.addView(label("Сохранить исходники в ZIP", 12, MUTED, false));
        panel.addView(heading);

        TextView projectName = label("Проект: «" + project.getName() + "»", 16, TEXT, true);
        projectName.setPadding(0, dp(20), 0, dp(8));
        panel.addView(projectName);
        TextView description = label(
                "Архив будет содержать файлы проекта. Временные папки сборки и "+
                "служебные данные Git не включаются.", 14, MUTED, false);
        panel.addView(description);
        TextView destination = label(Build.VERSION.SDK_INT >= 29
                ? "📁  Сохранение: Загрузки / CodeBoxDragon"
                : "📁  Сохранение: папка Downloads приложения", 13, PRIMARY, true);
        destination.setPadding(dp(11), dp(12), dp(11), dp(12));
        destination.setBackground(background(0xFFF0E9F9, 12));
        LinearLayout.LayoutParams destinationParams = new LinearLayout.LayoutParams(-1, -2);
        destinationParams.topMargin = dp(17);
        panel.addView(destination, destinationParams);

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(-1, dp(54));
        actionParams.topMargin = dp(22);
        panel.addView(actions, actionParams);
        TextView cancel = exportButton("ОТМЕНА", false);
        actions.addView(cancel, new LinearLayout.LayoutParams(0, -1, 1f));
        TextView save = exportButton("СОХРАНИТЬ", true);
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(0, -1, 1.12f);
        saveParams.leftMargin = dp(10);
        actions.addView(save, saveParams);
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });
        save.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                dialog.dismiss();
                exportProjectAsync(project);
            }
        });
        dialog.setContentView(panel);
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setLayout(Math.min(dp(420),
                    activity.getResources().getDisplayMetrics().widthPixels - dp(24)),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private TextView exportButton(String title, boolean primary) {
        TextView button = label(title, 14, primary ? Color.WHITE : TEXT, true);
        button.setGravity(Gravity.CENTER);
        GradientDrawable gradient = roundedGradient(
                primary ? 0xFF9D75CD : 0xFFFFFFFF,
                primary ? 0xFF7243A8 : 0xFFE5E8F0,
                16, primary ? 0xFF7041A2 : 0xFFD3D8E2, 1);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(
                primary ? 0x40FFFFFF : 0x208059B2), gradient, null));
        button.setElevation(dp(4));
        return button;
    }

    private GradientDrawable roundedGradient(int top, int bottom, int radius,
                                             int stroke, int strokeWidth) {
        GradientDrawable result = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, bottom});
        result.setCornerRadius(dp(radius));
        result.setStroke(dp(strokeWidth), stroke);
        return result;
    }

    /** The ZIP is created fully in a private temp file before copying to Downloads. */
    private void exportProjectAsync(final File selected) {
        if (exportRunning) return;
        exportRunning = true;
        final AlertDialog progress = new AlertDialog.Builder(activity)
                .setTitle("Экспорт ZIP")
                .setMessage("Создаём архив и сохраняем в Загрузки…")
                .setView(new ProgressBar(activity))
                .setCancelable(false)
                .create();
        progress.show();
        final Context appContext = activity.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                ExportOutcome outcome = null;
                Exception problem = null;
                try {
                    File safe = manager.findProject(selected.getName());
                    outcome = performExport(appContext, safe);
                } catch (Exception error) {
                    problem = error;
                }
                final ExportOutcome result = outcome;
                final Exception failure = problem;
                activity.runOnUiThread(new Runnable() {
                    @Override public void run() {
                        exportRunning = false;
                        if (progress.isShowing()) progress.dismiss();
                        if (activity.isFinishing() || activity.isDestroyed()) return;
                        if (failure != null) {
                            new AlertDialog.Builder(activity)
                                    .setTitle("Ошибка экспорта ZIP")
                                    .setMessage(failure.getMessage() == null
                                            ? failure.toString() : failure.getMessage())
                                    .setPositiveButton("Понятно", null).show();
                            return;
                        }
                        new AlertDialog.Builder(activity)
                                .setTitle("ZIP сохранён")
                                .setMessage("Архив: " + result.name
                                        + "\nФайлов: " + result.files
                                        + "\nРазмер ZIP: " + result.archiveBytes + " байт"
                                        + "\n\n" + result.location)
                                .setPositiveButton("Готово", null).show();
                    }
                });
            }
        }, "dragon-project-zip-export").start();
    }

    private static final class ExportOutcome {
        final String name;
        final int files;
        final long archiveBytes;
        final String location;
        ExportOutcome(String name, int files, long archiveBytes, String location) {
            this.name = name;
            this.files = files;
            this.archiveBytes = archiveBytes;
            this.location = location;
        }
    }

    private static ExportOutcome performExport(Context context, File project)
            throws IOException {
        String safeName = project.getName().replaceAll("[^a-zA-Z0-9_.-]", "_");
        if (safeName.length() == 0) safeName = "Project";
        String date = new SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US)
                .format(new Date());
        String archiveName = safeName + "_" + date + ".zip";
        if (Build.VERSION.SDK_INT < 29) {
            File root = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            if (root == null) throw new IOException("Папка для экспорта недоступна");
            File directory = new File(root, "CodeBoxDragon");
            if (!directory.isDirectory() && !directory.mkdirs()) {
                throw new IOException("Не удалось создать папку CodeBoxDragon");
            }
            File output = new File(directory, archiveName);
            DragonProjectZipExporter.Result result =
                    DragonProjectZipExporter.export(project, output);
            return new ExportOutcome(archiveName, result.files, result.archiveBytes,
                    "Папка приложения: " + directory.getAbsolutePath());
        }
        File temporary = File.createTempFile("dragon-export-", ".zip", context.getCacheDir());
        try {
            DragonProjectZipExporter.Result result =
                    DragonProjectZipExporter.export(project, temporary);
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, archiveName);
            values.put(MediaStore.MediaColumns.MIME_TYPE, "application/zip");
            values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/CodeBoxDragon/");
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
            ContentResolver resolver = context.getContentResolver();
            Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) throw new IOException("Android не создал файл в Загрузках");
            boolean published = false;
            try {
                long written = 0L;
                try (InputStream input = new FileInputStream(temporary);
                     OutputStream output = resolver.openOutputStream(uri, "wt")) {
                    if (output == null) throw new IOException("Не удалось записать ZIP в Загрузки");
                    byte[] buffer = new byte[64 * 1024];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        output.write(buffer, 0, count);
                        written += count;
                    }
                    output.flush();
                }
                if (written != result.archiveBytes) {
                    throw new IOException("Экспорт неполный: записано " + written
                            + " из " + result.archiveBytes + " байт");
                }
                ContentValues ready = new ContentValues();
                ready.put(MediaStore.MediaColumns.IS_PENDING, 0);
                if (resolver.update(uri, ready, null, null) < 1) {
                    throw new IOException("Не удалось завершить сохранение ZIP");
                }
                published = true;
                return new ExportOutcome(archiveName, result.files, result.archiveBytes,
                        "Папка: Загрузки/CodeBoxDragon");
            } finally {
                if (!published) {
                    try { resolver.delete(uri, null, null); }
                    catch (Exception ignored) { }
                }
            }
        } finally {
            temporary.delete();
        }
    }

    private GradientDrawable background(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private TextView label(String value, int size, int color, boolean bold) {
        TextView text = new TextView(activity);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        if (bold) text.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return text;
    }

    private int dp(float value) {
        return (int) (value * activity.getResources().getDisplayMetrics().density + 0.5f);
    }
}