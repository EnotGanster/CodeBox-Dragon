package com.example.codeboxtest;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/** A real, self-contained text editor for tablet windows; never edits without Save. */
public final class DragonTabletCodeEditor extends LinearLayout {
    public interface Actions {
        void onOpenBuild();
    }

    private static final int NAVY = 0xFF1D3051;
    private static final int PURPLE = 0xFF6736C5;
    private static final int SOFT = 0xFFF3EEFB;
    private static final int MAX_BYTES = 1024 * 1024;
    private static final int MAX_TABS = 8;
    private final Activity activity;
    private final File root;
    private final Actions actions;
    private final List<Tab> tabs = new ArrayList<Tab>();
    private final LinearLayout tabStrip;
    private final TextView fileTitle;
    private final EditText editor;
    private final TextView status;
    private final TextView bottomText;
    private final File sessionFile;
    private Tab active;
    private boolean updating;
    private boolean discardSession;
    private Runnable pendingSession;

    private static final class Tab {
        final File file;
        String baseline;
        String diskVersion;
        String draft;
        int cursor;
        Tab(File f, String s) { file = f; baseline = s; draft = s; diskVersion = fingerprint(s); }
        boolean dirty() { return !draft.equals(baseline); }
    }

    public DragonTabletCodeEditor(Activity activity, File projectRoot, Actions actions) {
        super(activity);
        this.activity = activity;
        this.root = projectRoot;
        this.actions = actions;
        this.sessionFile = new File(activity.getCacheDir(), "dragon-tablet-draft-" + id(projectRoot) + ".bin");
        setOrientation(VERTICAL);
        setBackgroundColor(0xFFFCFBFF);

        HorizontalScrollView stripScroll = new HorizontalScrollView(activity);
        stripScroll.setHorizontalScrollBarEnabled(false);
        tabStrip = new LinearLayout(activity);
        tabStrip.setOrientation(HORIZONTAL);
        tabStrip.setPadding(dp(8), dp(7), dp(8), dp(5));
        stripScroll.addView(tabStrip);
        addView(stripScroll, new LayoutParams(-1, dp(49)));

        LinearLayout toolbar = new LinearLayout(activity);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(11), dp(5), dp(11), dp(5));
        toolbar.setBackground(background(Color.WHITE, 10));
        fileTitle = label("Откройте файл из проводника", 13, NAVY, true);
        fileTitle.setSingleLine(true);
        fileTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        toolbar.addView(fileTitle, new LayoutParams(0, dp(38), 1));
        action(toolbar, "⌕", "Найти в файле", new OnClickListener() {
            @Override public void onClick(View v) { search(); }
        });
        action(toolbar, "💾", "Сохранить", new OnClickListener() {
            @Override public void onClick(View v) { saveActive(); }
        });
        addView(toolbar, new LayoutParams(-1, dp(52)));

        editor = new EditText(activity);
        editor.setTextColor(NAVY);
        editor.setTextSize(14);
        editor.setTypeface(Typeface.MONOSPACE);
        editor.setGravity(Gravity.TOP | Gravity.LEFT);
        editor.setSingleLine(false);
        editor.setHorizontallyScrolling(true);
        editor.setHorizontalScrollBarEnabled(true);
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        editor.setPadding(dp(16), dp(14), dp(16), dp(16));
        editor.setBackground(background(Color.WHITE, 16));
        editor.setEnabled(false);
        editor.setHint("Выберите Java, XML или другой текстовый файл");
        LayoutParams editParams = new LayoutParams(-1, 0, 1);
        editParams.leftMargin = dp(10);
        editParams.rightMargin = dp(10);
        addView(editor, editParams);
        action(toolbar, "✦", "Макет или инструменты кода",v->{
            if(active==null)return;
            File f=active.file;
            if(f.getName().endsWith(".xml"))DragonCanvas.open(activity,editor,root);
            else if(f.getName().endsWith(".java"))new android.app.AlertDialog.Builder(activity)
                .setItems(new String[]{"Дополнить код","Точки наблюдения"},(d,i)->{
                    if(i==0)DragonSuggest.show(editor,false);else DragonWatch.show(activity,editor,f);
                }).show();
            else DragonSuggest.show(editor,true);
        });
        editor.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int c, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (updating || active == null) return;
                boolean wasDirty = active.dirty();
                active.draft = s.toString();
                if (wasDirty != active.dirty()) drawTabs();
                updateStatus();
                scheduleSession();
            }
            @Override public void afterTextChanged(Editable e) { }
        });

        status = label("Готов к работе · текстовые файлы до 1 МБ", 11, 0xFF718099, false);
        status.setPadding(dp(15), dp(9), dp(12), dp(7));
        addView(status, new LayoutParams(-1, dp(34)));

        LinearLayout bottomBar = new LinearLayout(activity);
        bottomBar.setPadding(dp(11), dp(8), dp(11), dp(5));
        bottomBar.setGravity(Gravity.CENTER_VERTICAL);
        bottomBar.setBackground(background(SOFT, 12));
        action(bottomBar, "⚙ Сборка", "Открыть сборку APK/AAB", new OnClickListener() {
            @Override public void onClick(View v) { if (DragonTabletCodeEditor.this.actions != null)
                DragonTabletCodeEditor.this.actions.onOpenBuild(); }
        });
        action(bottomBar, "Журнал", "Информация о проекте", new OnClickListener() {
            @Override public void onClick(View v) {
                bottomText.setText("Проект: " + root.getName()
                        + "\nРедактор: Java/XML/TXT · сохранение в файл проекта"
                        + "\nСборка APK/AAB доступна кнопкой «Сборка»."
                        + "\nРезультаты сборки отображаются в существующем модуле Dragon.");
            }
        });
        action(bottomBar, "Свернуть", "Свернуть информационную панель", new OnClickListener() {
            @Override public void onClick(View v) {
                bottomText.setVisibility(bottomText.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
            }
        });
        addView(bottomBar, new LayoutParams(-1, dp(56)));

        bottomText = label("Выберите файл слева. Здесь появится редактор.\n"
                        + "«Сборка» открывает рабочий модуль APK/AAB.", 12, 0xFF536581, false);
        bottomText.setPadding(dp(17), dp(9), dp(15), dp(12));
        addView(bottomText, new LayoutParams(-1, -2));
        restoreActiveDraft();
        drawTabs();
    }

    public void openFile(File requested) {
        try {
            File file = safeFile(requested);
            if (!isTextFile(file)) {
                new AlertDialog.Builder(activity).setTitle("Файл не является текстовым")
                        .setMessage("Редактор поддерживает текстовые файлы проекта. Для изображений и архивов используйте соответствующий просмотрщик.")
                        .setPositiveButton("OK", null).show();
                return;
            }
            for (Tab tab : tabs) if (tab.file.equals(file)) { activate(tab); return; }
            if (tabs.size() >= MAX_TABS) {
                Toast.makeText(activity, "Можно открыть до 8 вкладок. Закройте одну из них.", Toast.LENGTH_LONG).show();
                return;
            }
            Tab tab = new Tab(file, read(file));
            tabs.add(tab);
            activate(tab);
        } catch (Exception e) { error("Не удалось открыть файл", e); }
    }

    public void focusEditor() { if (active != null) editor.requestFocus(); }
    public boolean hasUnsavedChanges() {
        for (Tab t : tabs) if (t.dirty()) return true;
        return false;
    }

    public void confirmLeave(final Runnable yes) {
        if (!hasUnsavedChanges()) { yes.run(); return; }
        new AlertDialog.Builder(activity).setTitle("Есть несохранённые изменения")
                .setMessage("В открытых вкладках есть изменения. Уйти из проекта, не сохраняя их?")
                .setNegativeButton("Остаться", null)
                .setPositiveButton("Выйти", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        discardSession = true; clearSession(); yes.run();
                    }
                }).show();
    }

    private static String fingerprint(String value) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return java.util.Arrays.toString(bytes);
        } catch (java.security.NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }

    private boolean canSave(final File file) throws IOException {
        String current = read(safeFile(file));
        if (current.equals(active.draft) || fingerprint(current).equals(active.diskVersion)) return true;
        final String draft = active.draft;
        new AlertDialog.Builder(activity).setTitle("Конфликт версий")
            .setMessage("Файл изменился или исходная версия неизвестна. Оригинал сохранён. Можно записать черновик в отдельный TXT рядом с ним.")
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Сохранить копию", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface dialog, int which) {
                    File copy = null;
                    try {
                        copy = File.createTempFile("dragon-draft-", ".txt", safeFile(file).getParentFile());
                        try (FileOutputStream out = new FileOutputStream(copy)) {
                            out.write(draft.getBytes(StandardCharsets.UTF_8));
                            out.getFD().sync();
                        }
                        Toast.makeText(activity, "Копия: " + copy.getName(), Toast.LENGTH_LONG).show();
                    } catch (Exception e) {
                        if (copy != null) copy.delete();
                        error("Не удалось сохранить копию", e);
                    }
                }
            }).show();
        return false;
    }

    public void saveActive() {
        if (active == null) return;
        try {
            File file = safeFile(active.file);
            byte[] bytes = active.draft.getBytes(StandardCharsets.UTF_8);
            if (bytes.length > MAX_BYTES) throw new IOException("Файл превышает ограничение 1 МБ");
            File tmp = File.createTempFile(".dragon-save-", ".tmp", file.getParentFile());
            try {
                try (FileOutputStream out = new FileOutputStream(tmp)) {
                    out.write(bytes); out.flush(); out.getFD().sync();
                }
                if (!canSave(file)) return;
                if(active.dirty())DragonStore.snapshot(root,file);
                try { Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING); }
                catch (java.nio.file.AtomicMoveNotSupportedException e) {
                    Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
            } finally { if (tmp.exists()) tmp.delete(); }
            active.baseline = active.draft;
            active.diskVersion = fingerprint(active.baseline);
            drawTabs();
            updateStatus();
            persistSession();
            Toast.makeText(activity, "Файл сохранён: " + file.getName(), Toast.LENGTH_SHORT).show();
        } catch (Exception e) { error("Не удалось сохранить файл", e); }
    }

    private void activate(Tab tab) {
        discardSession = false;
        if (active != null) active.cursor = Math.max(0, editor.getSelectionStart());
        active = tab;
        updating = true;
        editor.setEnabled(true);
        editor.setText(tab.draft);
        editor.setSelection(Math.min(Math.max(0, tab.cursor), editor.length()));
        updating = false;
        fileTitle.setText(tab.file.getName());
        drawTabs();
        updateStatus();
        scheduleSession();
    }

    private void closeTab(final Tab t) {
        if (t.dirty()) {
            new AlertDialog.Builder(activity).setTitle("Закрыть без сохранения?")
                    .setMessage(t.file.getName() + " содержит несохранённые изменения.")
                    .setNegativeButton("Отмена", null)
                    .setPositiveButton("Закрыть", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface dialog, int which) { removeTab(t); }
                    }).show();
        } else removeTab(t);
    }

    private void removeTab(Tab t) {
        int index = tabs.indexOf(t);
        if (index < 0) return;
        tabs.remove(index);
        if (active == t) {
            active = null;
            if (!tabs.isEmpty()) activate(tabs.get(Math.max(0, Math.min(index, tabs.size() - 1))));
            else {
                updating = true; editor.setText(""); editor.setEnabled(false); updating = false;
                fileTitle.setText("Откройте файл из проводника");
                updateStatus();
            }
        }
        drawTabs();
        persistSession();
    }

    private void drawTabs() {
        tabStrip.removeAllViews();
        if (tabs.isEmpty()) {
            TextView empty = label("Редактор · вкладки появятся при открытии файлов", 12, 0xFF74819A, false);
            empty.setPadding(dp(9), dp(5), dp(5), dp(5));
            tabStrip.addView(empty);
            return;
        }
        for (final Tab tab : tabs) {
            LinearLayout item = new LinearLayout(activity);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setBackground(background(tab == active ? 0xFFE9DDFB : Color.WHITE, 12));
            TextView name = label((tab.dirty() ? "● " : "") + tab.file.getName(), 12,
                    tab == active ? PURPLE : NAVY, tab == active);
            name.setSingleLine(true);
            name.setPadding(dp(11), dp(5), dp(5), dp(5));
            item.addView(name);
            TextView x = label("×", 18, 0xFF8892A4, true);
            x.setGravity(Gravity.CENTER);
            item.addView(x, new LayoutParams(dp(30), dp(32)));
            x.setOnClickListener(new OnClickListener() {
                @Override public void onClick(View v) { closeTab(tab); }
            });
            item.setOnClickListener(new OnClickListener() {
                @Override public void onClick(View v) { activate(tab); }
            });
            LayoutParams lp = new LayoutParams(-2, dp(36)); lp.rightMargin = dp(6);
            tabStrip.addView(item, lp);
        }
    }

    private void updateStatus() {
        if (active == null) { status.setText("Редактор готов · открыть файл слева"); return; }
        String text = active.draft;
        int pos = Math.min(Math.max(editor.getSelectionStart(), 0), text.length());
        int line = 1, col = 1;
        for (int i = 0; i < pos; i++) if (text.charAt(i) == '\n') { line++; col = 1; } else col++;
        status.setText((active.dirty() ? "● Изменён · " : "✓ Сохранён · ")
                + "Строка " + line + ", колонка " + col + " · " + text.length() + " символов");
    }

    private void search() {
        if (active == null) return;
        final EditText find = new EditText(activity);
        find.setSingleLine(true);
        find.setHint("Текст для поиска");
        new AlertDialog.Builder(activity).setTitle("Найти в файле")
                .setView(find).setNegativeButton("Отмена", null)
                .setPositiveButton("Найти", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        String needle = find.getText().toString();
                        if (needle.length() == 0) return;
                        String body = editor.getText().toString();
                        int found = body.indexOf(needle, Math.max(0, editor.getSelectionEnd()));
                        if (found < 0) found = body.indexOf(needle);
                        if (found >= 0) { editor.requestFocus(); editor.setSelection(found, found + needle.length()); }
                        else Toast.makeText(activity, "Совпадений нет", Toast.LENGTH_SHORT).show();
                    }
                }).show();
    }

    private File safeFile(File candidate) throws IOException {
        File f = candidate.getCanonicalFile();
        String prefix = root.getCanonicalPath() + File.separator;
        if (!f.getPath().startsWith(prefix) || !f.isFile()) throw new IOException("Файл вне проекта или отсутствует");
        File walk = candidate.getAbsoluteFile();
        while (walk != null && !walk.equals(root)) {
            if (Files.isSymbolicLink(walk.toPath())) throw new IOException("Символическая ссылка запрещена");
            walk = walk.getParentFile();
        }
        return f;
    }

    private boolean isTextFile(File f) {
        String name = f.getName().toLowerCase(java.util.Locale.ROOT);
        return name.endsWith(".gd") || name.endsWith(".tscn") || name.endsWith(".java") || name.endsWith(".xml") || name.endsWith(".txt")
                || name.endsWith(".gradle") || name.endsWith(".json") || name.endsWith(".md")
                || name.endsWith(".properties") || name.endsWith(".kt") || name.endsWith(".kts") || name.endsWith(".yml")
                || name.endsWith(".yaml") || name.endsWith(".gitignore") || name.equals("gradlew")
                || name.equals("proguard-rules.pro");
    }

    private String read(File file) throws IOException {
        if (file.length() > MAX_BYTES) throw new IOException("Файл больше 1 МБ");
        try (FileInputStream in = new FileInputStream(file);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] bytes = new byte[8192]; int n;
            while ((n = in.read(bytes)) != -1) {
                if (out.size() + n > MAX_BYTES) throw new IOException("Файл больше 1 МБ");
                for (int i = 0; i < n; i++) if (bytes[i] == 0) throw new IOException("Бинарный файл");
                out.write(bytes, 0, n);
            }
            return StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(out.toByteArray())).toString();
        }
    }

    private void scheduleSession() {
        if (pendingSession != null) removeCallbacks(pendingSession);
        pendingSession = new Runnable() { @Override public void run() { persistSession(); } };
        postDelayed(pendingSession, 1200);
    }

    private void persistSession() {
        if (discardSession) return;
        if (active != null) active.cursor = Math.max(0, editor.getSelectionStart());
        if (tabs.isEmpty()) { clearSession(); return; }
        File tmp = new File(sessionFile.getParentFile(), sessionFile.getName() + ".tmp");
        try (DataOutputStream out = new DataOutputStream(new FileOutputStream(tmp))) {
            out.writeInt(3);  // Session format; project files are never written here.
            out.writeInt(tabs.size());
            out.writeInt(tabs.indexOf(active));
            int total = 0;
            for (Tab t : tabs) {
                out.writeUTF(t.file.getCanonicalPath());
                out.writeInt(t.cursor);
                out.writeBoolean(t.dirty());
                if (t.dirty()) {
                    byte[] data = t.draft.getBytes(StandardCharsets.UTF_8);
                    total += data.length;
                    if (data.length > MAX_BYTES || total > 4 * MAX_BYTES)
                        throw new IOException("Слишком большой набор черновиков");
                    out.writeUTF(t.diskVersion);
                    out.writeInt(data.length);
                    out.write(data);
                }
            }
            out.flush();
        } catch (Exception ignored) { if (tmp.exists()) tmp.delete(); return; }
        try {
            Files.move(tmp.toPath(), sessionFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception ignored) { /* cache is best effort */ }
        finally { if (tmp.exists()) tmp.delete(); }
    }

    private void restoreActiveDraft() {
        if (!sessionFile.isFile()) return;
        try (DataInputStream in = new DataInputStream(new FileInputStream(sessionFile))) {
            int version = in.readInt();
            if (version != 2 && version != 3) throw new IOException("Неверная версия сеанса");
            int count = in.readInt();
            int selected = in.readInt();
            if (count < 1 || count > MAX_TABS || selected < 0 || selected >= count)
                throw new IOException("Некорректное количество вкладок");
            for (int i = 0; i < count; i++) {
                File file = safeFile(new File(in.readUTF()));
                if (!isTextFile(file)) throw new IOException("Недопустимый тип файла");
                int cursor = in.readInt();
                boolean dirty = in.readBoolean();
                Tab tab = new Tab(file, read(file));
                tab.cursor = Math.max(0, cursor);
                if (dirty) {
                    tab.diskVersion = version == 3 ? in.readUTF() : "";
                    int n = in.readInt();
                    if (n < 0 || n > MAX_BYTES) throw new IOException("Неверный размер черновика");
                    byte[] bytes = new byte[n];
                    in.readFully(bytes);
                    tab.draft = new String(bytes, StandardCharsets.UTF_8);
                }
                tabs.add(tab);
            }
            activate(tabs.get(selected));
            bottomText.setText("Восстановлены открытые вкладки предыдущего сеанса.\n"
                    + "Черновики не записаны в файлы проекта, пока вы не нажмёте «Сохранить».");
        } catch (Exception e) { tabs.clear(); clearSession(); }
    }

    private void clearSession() { if (sessionFile.exists()) sessionFile.delete(); }
    @Override protected void onDetachedFromWindow() { persistSession(); super.onDetachedFromWindow(); }

    private String id(File file) {
        try {
            byte[] sha = MessageDigest.getInstance("SHA-256").digest(
                    file.getCanonicalPath().getBytes(StandardCharsets.UTF_8));
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < 8; i++) s.append(String.format("%02x", sha[i] & 255));
            return s.toString();
        } catch (Exception e) { return Integer.toHexString(file.getAbsolutePath().hashCode()); }
    }

    private TextView label(String s, int size, int color, boolean bold) {
        TextView t = new TextView(activity); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD); return t;
    }
    private int dp(float value) { return Math.round(activity.getResources().getDisplayMetrics().density * value); }
    private GradientDrawable background(int fill, float radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(fill); d.setCornerRadius(dp(radius)); return d;
    }
    private void action(LinearLayout row, String title, String description, OnClickListener listener) {
        TextView item = label(title, 12, PURPLE, true);
        item.setGravity(Gravity.CENTER); item.setContentDescription(description);
        item.setPadding(dp(9), dp(3), dp(9), dp(3));
        item.setBackground(background(SOFT, 11));
        LayoutParams p = new LayoutParams(-2, dp(38)); p.rightMargin = dp(6);
        row.addView(item, p); item.setOnClickListener(listener);
    }
    private void error(String title, Exception e) {
        new AlertDialog.Builder(activity).setTitle(title)
                .setMessage(e.getMessage() == null ? e.toString() : e.getMessage())
                .setPositiveButton("OK", null).show();
    }
}
