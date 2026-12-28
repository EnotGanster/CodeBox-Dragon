package com.example.codeboxtest;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;

/**
 * Project explorer for Codibox Dragon.
 *
 * Stage 19.4:
 * - replaces the "МОИ ФАЙЛЫ" text with the approved Chinese-style dragon
 * - uses compact project header controls and a four-button bottom action bar
 * - retains project browsing, navigation, library and build menu callbacks
 */
public final class ProjectExplorerScreen {

    public interface Listener {
        void onExplorerBack();
        void onExplorerFileSelected(File file);
        void onExplorerOpenLibrary();
    }

    public interface ProjectActionsListener {
        void onCheckProject(File project);
        void onCodeLibrary(File project);
        void onBuildProject(File project);
        void onChooseAndroidJar(File project);
        void onChooseToolchainZip(File project);
    }

    private static final int BG = 0xFFFBF9FF;
    private static final int CARD = 0xFFFFFFFF;
    private static final int PRIMARY = 0xFF680DCC;
    private static final int PRIMARY_LIGHT = 0xFFF0E9FA;
    private static final int TEXT = 0xFF1F2746;
    private static final int MUTED = 0xFF7F7F8C;
    private static final int BLUE = 0xFF7042BF;
    private static final int GREEN = 0xFF7143B6;
    private static final int PINK = 0xFF53358E;

    private final Activity activity;
    private final File projectRoot;
    private final Listener listener;

    private final FrameLayout rootView;
    private final TextView subtitleView;
    private final TextView pathView;
    private final LinearLayout listContainer;

    private File currentDir;

    public ProjectExplorerScreen(Activity activity, File projectRoot, Listener listener) throws IOException {
        if (activity == null || projectRoot == null || listener == null) {
            throw new IllegalArgumentException("Activity, projectRoot и listener обязательны");
        }
        this.activity = activity;
        this.projectRoot = projectRoot.getCanonicalFile();
        this.listener = listener;
        this.currentDir = this.projectRoot;

        rootView = new FrameLayout(activity);
        rootView.setBackgroundColor(BG);

        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        rootView.addView(page, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        // Compact single-line header, even when Android uses a large font scale.
        header.setPadding(dp(5),dp(6),dp(5),dp(6));
        page.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView back = squareButton("❮", PRIMARY, PRIMARY_LIGHT);
        back.setTextSize(23);
        back.setContentDescription("Назад");
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!goUp()) listener.onExplorerBack();
            }
        });
        header.addView(back, new LinearLayout.LayoutParams(dp(44), dp(50)));

        LinearLayout titles = new LinearLayout(activity);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titlesParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titlesParams.leftMargin = dp(5);
        titlesParams.rightMargin = dp(10);
        header.addView(titles, titlesParams);

        TextView title = label(projectRoot.getName(), 21, TEXT, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setAutoSizeTextTypeUniformWithConfiguration(
                13, 21, 1, TypedValue.COMPLEX_UNIT_SP);
        titles.addView(title);

        subtitleView = label("Файлы проекта", 13, MUTED, false);
        subtitleView.setSingleLine(true);
        subtitleView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        subtitleParams.topMargin = dp(4);
        titles.addView(subtitleView, subtitleParams);

        pathView = label("", 11, PRIMARY, true);
        pathView.setSingleLine(true);
        pathView.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        LinearLayout.LayoutParams pathParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        pathParams.topMargin = dp(6);
        titles.addView(pathView, pathParams);

        TextView menu = squareButton("⋮", PRIMARY, PRIMARY_LIGHT);
        menu.setTextSize(23);
        menu.setContentDescription("Меню проекта");
        menu.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showActionsMenu(v); }
        });
        if(activity instanceof MainActivity){
            DragonStudio studio=((MainActivity)activity).studio;
            header.addView(studio.runButton(projectRoot,null,DragonStudio.V),dp(94),dp(46));
        }
        header.addView(menu, new LinearLayout.LayoutParams(dp(44), dp(50)));

        LinearLayout divider = new LinearLayout(activity);
        if(activity instanceof MainActivity){
            DragonStudio studio=((MainActivity)activity).studio;
            divider.setBackground(new android.graphics.drawable.BitmapDrawable(activity.getResources(),studio.art(true,510,0,806,150)));
            divider.setMinimumHeight(dp(60));
            divider.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
        }
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        dividerParams.setMargins(dp(18), dp(9), dp(18), dp(12));
        page.addView(divider, dividerParams);

        ScrollView scrollView = new ScrollView(activity);
        scrollView.setFillViewport(true);
        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        page.addView(scrollView, scrollParams);

        listContainer = new LinearLayout(activity);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        listContainer.setPadding(dp(18), 0, dp(18), dp(18));
        scrollView.addView(listContainer, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        // Four equal-width controls: never require horizontal scrolling.
        LinearLayout bottomRow = new LinearLayout(activity);
        bottomRow.setOrientation(LinearLayout.HORIZONTAL);
        bottomRow.setGravity(Gravity.CENTER_VERTICAL);
        bottomRow.setPadding(dp(12), dp(8), dp(12), dp(16));
        page.addView(bottomRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView up = bottomAction("↑", BLUE);
        up.setTextSize(34);
        up.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);
        up.setContentDescription("Вверх");
        up.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!goUp()) listener.onExplorerBack();
            }
        });
        bottomRow.addView(up, actionParams(0));

        View createFile = fileIconButton();
        createFile.setContentDescription("Создать файл");
        createFile.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { askCreateFile(); }
        });
        bottomRow.addView(createFile, actionParams(12));

        TextView createFolder = bottomAction("Папка", GREEN);
        createFolder.setTextSize(15);
        createFolder.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);
        createFolder.setContentDescription("Создать папку");
        createFolder.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { askCreateFolder(); }
        });
        bottomRow.addView(createFolder, actionParams(12));

        TextView palette = bottomAction("🎨", PINK);
        palette.setTextSize(31);
        palette.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);
        palette.setContentDescription("Графический редактор");
        palette.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Toast.makeText(activity,
                        "Графический редактор подключим следующим этапом",
                        Toast.LENGTH_SHORT).show();
            }
        });
        bottomRow.addView(palette, actionParams(12));

        refresh();
    }

    public View getView() {
        return rootView;
    }

    public String getRelativePath() {
        try {
            String root = projectRoot.getCanonicalPath();
            String current = currentDir.getCanonicalPath();
            if (root.equals(current)) return "";
            String prefix = root + File.separator;
            if (!current.startsWith(prefix)) return "";
            return current.substring(prefix.length());
        } catch (IOException e) {
            return "";
        }
    }

    public void restoreRelativePath(String path) {
        if (path == null || path.trim().length() == 0) {
            currentDir = projectRoot;
            refresh();
            return;
        }
        try {
            File candidate = new File(projectRoot, path).getCanonicalFile();
            if (candidate.isDirectory() && isInsideProject(candidate)) {
                currentDir = candidate;
            } else {
                currentDir = projectRoot;
            }
        } catch (IOException e) {
            currentDir = projectRoot;
        }
        refresh();
    }

    private void refresh() {
        listContainer.removeAllViews();
        updatePathCaption();

        File[] children = safeList(currentDir);
        if (children.length == 0) {
            TextView empty = label("Папка пуста. Создайте файл или папку.", 15, MUTED, false);
            empty.setPadding(dp(8), dp(8), dp(8), dp(8));
            listContainer.addView(empty);
            return;
        }
        for (File file : children) {
            listContainer.addView(createEntry(file));
        }
    }

    private void updatePathCaption() {
        String rel = getRelativePath();
        if (rel.length() == 0) {
            pathView.setText("Корень проекта");
        } else {
            pathView.setText(rel.replace(File.separatorChar, '/'));
        }
    }

    private View createEntry(final File file) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackground(rounded(CARD, 22, 0x14000000, 1));
        card.setElevation(dp(2));

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(10);
        card.setLayoutParams(params);

        TextView icon = label(file.isDirectory() ? "📁" : iconForFile(file.getName()), 24,
                file.isDirectory() ? 0xFFE09A00 : PRIMARY, false);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(36), dp(36));
        card.addView(icon, iconParams);

        LinearLayout middle = new LinearLayout(activity);
        middle.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams middleParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        middleParams.leftMargin = dp(12);
        card.addView(middle, middleParams);

        TextView name = label(file.getName(), 18, TEXT, true);
        middle.addView(name);

        TextView sub = label(file.isDirectory()
                ? describeDirectory(file)
                : describeFile(file), 13, MUTED, false);
        LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        subParams.topMargin = dp(4);
        middle.addView(sub, subParams);

        TextView arrow = label(file.isDirectory() ? "❯" : "✎", 22, PRIMARY, true);
        arrow.setGravity(Gravity.CENTER);
        card.addView(arrow, new LinearLayout.LayoutParams(dp(34), dp(34)));

        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (file.isDirectory()) {
                    currentDir = file;
                    refresh();
                } else {
                    listener.onExplorerFileSelected(file);
                }
            }
        });
        return card;
    }

    private String describeDirectory(File dir) {
        File[] files = safeList(dir);
        return files.length + " элементов";
    }

    private String describeFile(File file) {
        long size = file.length();
        String unit = " Б";
        double value = size;
        if (value >= 1024) {
            value /= 1024d;
            unit = " КБ";
        }
        if (value >= 1024) {
            value /= 1024d;
            unit = " МБ";
        }
        String text = unit.equals(" Б") ? String.valueOf((long) value)
                : String.format(java.util.Locale.US, "%.1f", value);
        return extensionLabel(file.getName()) + " · " + text + unit;
    }

    private String extensionLabel(String name) {
        int dot = name.lastIndexOf('.');
        if (dot <= 0 || dot >= name.length() - 1) return "Файл";
        return name.substring(dot + 1).toUpperCase();
    }

    private File[] safeList(File dir) {
        try {
            if (!isInsideProject(dir) || !dir.isDirectory()) return new File[0];
            File[] files = dir.listFiles();
            if (files == null) return new File[0];
            ArrayList<File> visible = new ArrayList<File>();
            for (File file : files) {
                if (!isInsideProject(file)) continue;
                String name = file.getName();
                if (name.startsWith(".")) continue;
                visible.add(file);
            }
            File[] result = visible.toArray(new File[visible.size()]);
            Arrays.sort(result, new Comparator<File>() {
                @Override public int compare(File a, File b) {
                    if (a.isDirectory() && !b.isDirectory()) return -1;
                    if (!a.isDirectory() && b.isDirectory()) return 1;
                    return a.getName().compareToIgnoreCase(b.getName());
                }
            });
            return result;
        } catch (IOException e) {
            return new File[0];
        }
    }

    private boolean isInsideProject(File file) throws IOException {
        String root = projectRoot.getCanonicalPath();
        String path = file.getCanonicalPath();
        return path.equals(root) || path.startsWith(root + File.separator);
    }

    /**
     * Goes to the parent folder. Returns false only at project root, so
     * MainActivity can return to "Мои проекты" when Back is pressed there.
     */
    public boolean goUp() {
        try {
            File canonicalRoot = projectRoot.getCanonicalFile();
            File current = currentDir.getCanonicalFile();
            if (canonicalRoot.equals(current)) return false;
            File parent = current.getParentFile();
            if (parent != null && isInsideProject(parent) && parent.isDirectory()) {
                currentDir = parent;
                refresh();
                return true;
            }
            currentDir = projectRoot;
            refresh();
            return true;
        } catch (IOException e) {
            Toast.makeText(activity, e.getMessage(), Toast.LENGTH_SHORT).show();
            return true;
        }
    }

    private void askCreateFolder() {
        askForName("Новая папка", "Введите имя папки", new NameAction() {
            @Override public void onName(String name) throws IOException {
                ensureSafeSimpleName(name);
                File dir = new File(currentDir, name).getCanonicalFile();
                if (!isInsideProject(dir)) throw new IOException("Путь вне проекта");
                if (dir.exists()) throw new IOException("Папка уже существует");
                if (!dir.mkdir()) throw new IOException("Не удалось создать папку");
                refresh();
            }
        });
    }

    private void askCreateFile() {
        askForName("Новый файл", "Введите имя файла", new NameAction() {
            @Override public void onName(String name) throws IOException {
                ensureSafeSimpleName(name);
                File file = new File(currentDir, name).getCanonicalFile();
                if (!isInsideProject(file)) throw new IOException("Путь вне проекта");
                if (file.exists()) throw new IOException("Файл уже существует");
                writeEmptyFile(file);
                refresh();
            }
        });
    }

    private void askForName(String title, String hint, final NameAction action) {
        final EditText input = new EditText(activity);
        input.setHint(hint);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setSingleLine(true);
        int pad = dp(12);
        input.setPadding(pad, pad, pad, pad);
        final AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(title)
                .setView(input)
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Создать", null)
                .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String name = input.getText() == null ? "" : input.getText().toString().trim();
                try {
                    action.onName(name);
                    dialog.dismiss();
                } catch (IOException error) {
                    input.setError(error.getMessage());
                }
            }
        });
    }

    private void ensureSafeSimpleName(String name) throws IOException {
        if (name == null || name.trim().length() == 0) {
            throw new IOException("Введите имя");
        }
        if (name.indexOf('/') >= 0 || name.indexOf('\\') >= 0) {
            throw new IOException("Используйте только имя без путей");
        }
        if (name.equals(".") || name.equals("..") || name.contains("..")) {
            throw new IOException("Некорректное имя");
        }
        if (name.length() > 80) {
            throw new IOException("Слишком длинное имя");
        }
    }

    private void writeEmptyFile(File file) throws IOException {
        File parent = file.getParentFile();
        if (parent == null || !parent.isDirectory()) {
            throw new IOException("Папка недоступна");
        }
        try (FileOutputStream output = new FileOutputStream(file)) {
            output.write(new byte[0]);
            output.getFD().sync();
        }
    }

    private void showActionsMenu(View anchor) {
        DragonStudio studio=((MainActivity)activity).studio;
        new DragonMenu(studio,projectRoot.getName(),"Файлы проекта").project(projectRoot,true);
    }

    /** White outline document icon, drawn without extra drawable resources. */
    private View fileIconButton() {
        View result = new View(activity) {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                float length = Math.min(getWidth(), getHeight()) * 0.43f;
                float left = (getWidth() - length) / 2f;
                float top = (getHeight() - length) / 2f;
                paint.setColor(Color.WHITE);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(dp(2), length * .075f));
                paint.setStrokeJoin(Paint.Join.ROUND);
                paint.setStrokeCap(Paint.Cap.ROUND);
                Path outline = new Path();
                outline.moveTo(left + length * .16f, top + length * .05f);
                outline.lineTo(left + length * .69f, top + length * .05f);
                outline.lineTo(left + length * .91f, top + length * .28f);
                outline.lineTo(left + length * .91f, top + length * .95f);
                outline.lineTo(left + length * .16f, top + length * .95f);
                outline.close();
                canvas.drawPath(outline, paint);
                Path fold = new Path();
                fold.moveTo(left + length * .68f, top + length * .06f);
                fold.lineTo(left + length * .68f, top + length * .29f);
                fold.lineTo(left + length * .90f, top + length * .29f);
                canvas.drawPath(fold, paint);
                canvas.drawLine(left + length * .30f, top + length * .52f,
                        left + length * .74f, top + length * .52f, paint);
                canvas.drawLine(left + length * .30f, top + length * .70f,
                        left + length * .68f, top + length * .70f, paint);
            }
        };
        result.setBackground(rounded(PRIMARY, 21, 0x00000000, 0));
        return result;
    }

    private TextView squareButton(String text, int textColor, int fill) {
        TextView button = label(text, 24, textColor, true);
        button.setGravity(Gravity.CENTER);
        button.setBackground(rounded(fill, 22, 0x00000000, 0));
        return button;
    }

    private TextView bottomAction(String text, int fill) {
        TextView view = label(text, 14, Color.WHITE, true);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(2), 0, dp(2), 0);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setAutoSizeTextTypeUniformWithConfiguration(
                11, 15, 1, TypedValue.COMPLEX_UNIT_SP);
        view.setBackground(rounded(fill, 21, 0x00000000, 0));
        return view;
    }

    private LinearLayout.LayoutParams actionParams(int leftMarginDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, dp(62), 1f);
        if (leftMarginDp > 0) params.leftMargin = dp(6);
        return params;
    }

    private TextView label(String text, int sizeSp, int color, boolean bold) {
        TextView view = new TextView(activity);
        view.setText(text);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private GradientDrawable rounded(int fill, int radiusDp, int strokeColor, int strokeDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0) drawable.setStroke(dp(strokeDp), strokeColor);
        return drawable;
    }

    private String iconForFile(String name) {
        String lower = name == null ? "" : name.toLowerCase(java.util.Locale.ROOT);
        if (lower.endsWith(".java")) return "☕";
        if (lower.endsWith(".xml")) return "◫";
        if (lower.endsWith(".gradle")) return "⚙";
        if (lower.endsWith(".txt")) return "📝";
        if (lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg")
                || lower.endsWith(".webp")) return "🖼";
        if (lower.endsWith(".zip")) return "🗜";
        return "📄";
    }

    private int dp(float value) {
        return (int) (value * activity.getResources().getDisplayMetrics().density + 0.5f);
    }

    private interface NameAction {
        void onName(String name) throws IOException;
    }
}
