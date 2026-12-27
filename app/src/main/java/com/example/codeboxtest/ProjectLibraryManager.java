package com.example.codeboxtest;

import android.content.Context;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Local library of real, reusable Android projects. No ZIP archive and no network.
 * The workspace source is NEVER removed when saved to the library.
 */
public final class ProjectLibraryManager {
    private static final int MAX_DEPTH = 40;
    private static final int MAX_ITEMS = 12000;
    private static final long MAX_TOTAL_BYTES = 400L * 1024L * 1024L;
    private static final String PREFIX = "entry_";
    private final File filesDir;
    private final File libraryRoot;

    public static final class Entry {
        public final String id;
        public final String name;
        public final long savedAt;
        Entry(String id, String name, long savedAt) {
            this.id = id;
            this.name = name;
            this.savedAt = savedAt;
        }
    }

    public ProjectLibraryManager(Context context) {
        filesDir = context.getApplicationContext().getFilesDir();
        libraryRoot = new File(filesDir, "project-library");
    }

    /** List saved snapshots, newest first. Never treats temporary copies as entries. */
    public List<Entry> listEntries() throws IOException {
        File root = ensureLibraryRoot();
        File[] children = root.listFiles();
        if (children == null) throw new IOException("Не удалось прочитать библиотеку");
        ArrayList<Entry> result = new ArrayList<Entry>();
        for (File directory : children) {
            if (!directory.getName().startsWith(PREFIX) || !directory.isDirectory()
                    || Files.isSymbolicLink(directory.toPath())) continue;
            try {
                result.add(readEntry(directory.getName()));
            } catch (IOException ignored) {
                // A corrupt or incomplete entry is not offered for restore.
            }
        }
        Collections.sort(result, new Comparator<Entry>() {
            @Override public int compare(Entry a, Entry b) {
                return Long.compare(b.savedAt, a.savedAt);
            }
        });
        return result;
    }

    /** Saves an independent full snapshot; never moves or deletes the workspace project. */
    public Entry saveProject(File project, ProjectManager projectManager) throws IOException {
        if (project == null || projectManager == null) throw new IOException("Не выбран проект");
        File verified = projectManager.findProject(project.getName());
        if (!verified.equals(project.getCanonicalFile())) {
            throw new IOException("Источник проекта не совпадает с рабочим каталогом");
        }
        File library = ensureLibraryRoot();
        String id = PREFIX + System.currentTimeMillis() + "_"
                + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        File temporary = new File(library, ".tmp_" + id);
        File target = new File(library, id);
        if (temporary.exists() || target.exists() || !temporary.mkdir()) {
            throw new IOException("Не удалось создать временную копию проекта");
        }
        boolean success = false;
        try {
            copyTree(verified, new File(temporary, "project"), 0, new Budget());
            writeSmallFile(new File(temporary, "name.txt"), verified.getName());
            moveNewDirectory(temporary, target);
            success = true;
            return readEntry(id);
        } finally {
            if (!success && temporary.exists()) deleteTree(temporary, 0);
        }
    }

    /** Makes a completely separate workspace project from a library entry. */
    public File restoreProject(String entryId, ProjectManager projectManager) throws IOException {
        if (projectManager == null) throw new IOException("Отсутствует менеджер проектов");
        Entry entry = readEntry(entryId);
        File original = new File(new File(ensureLibraryRoot(), entry.id), "project");
        if (!original.isDirectory() || Files.isSymbolicLink(original.toPath())) {
            throw new IOException("Файлы сохранённого проекта отсутствуют");
        }
        File workspace = projectManager.getProjectsRoot().getCanonicalFile();
        if (!workspace.isDirectory() && !workspace.mkdirs()) {
            throw new IOException("Не удалось открыть рабочую папку");
        }
        if (Files.isSymbolicLink(workspace.toPath())) throw new IOException("Небезопасная рабочая папка");
        String name = uniqueProjectName(entry.name, projectManager);
        File destination = new File(workspace, name);
        File temporary = new File(filesDir, ".dragon-restore-" + UUID.randomUUID().toString());
        boolean success = false;
        try {
            copyTree(original, temporary, 0, new Budget());
            if (!new File(temporary, "app/src/main/AndroidManifest.xml").isFile()) {
                throw new IOException("В сохранённой копии отсутствует AndroidManifest.xml");
            }
            moveNewDirectory(temporary, destination);
            success = true;
            return projectManager.findProject(name);
        } finally {
            if (!success && temporary.exists()) deleteTree(temporary, 0);
        }
    }

    /** Deletes ONLY the saved library copy; never the original workspace project. */
    public void deleteEntry(String entryId) throws IOException {
        readEntry(entryId);
        File entry = new File(ensureLibraryRoot(), entryId);
        deleteTree(entry, 0);
    }

    /** Creates one of the built-in, compilable Java Android example projects. */
    public File createTemplate(String templateId, ProjectManager projects) throws IOException {
        if (projects == null) throw new IOException("Менеджер проектов недоступен");
        String name;
        if ("hello".equals(templateId)) name = "HelloAndroid";
        else if ("button".equals(templateId)) name = "ButtonDemo";
        else if ("counter".equals(templateId)) name = "CounterDemo";
        else if ("notes".equals(templateId)) name = "NotesDemo";
        else throw new IOException("Неизвестный шаблон");
        name = uniqueProjectName(name, projects);
        File project = projects.createProject(name);
        if ("hello".equals(templateId)) return project;
        boolean success = false;
        try {
            String pkg = "com.example." + name.toLowerCase(Locale.ROOT);
            File java = new File(project, "app/src/main/java/" + pkg.replace('.', '/')
                    + "/MainActivity.java");
            writeSmallFile(java, buildTemplateJava(pkg, templateId));
            success = true;
            return project;
        } finally {
            if (!success) projects.deleteProject(project);
        }
    }

    private static String buildTemplateJava(String pkg, String id) throws IOException {
        String header = "package " + pkg + ";\n\n"
                + "import android.app.Activity;\nimport android.os.Bundle;\n"
                + "import android.view.View;\nimport android.widget.*;\n\n"
                + "public class MainActivity extends Activity {\n";
        if ("button".equals(id)) return header
                + "  @Override public void onCreate(Bundle state) {\n"
                + "    super.onCreate(state);\n"
                + "    LinearLayout page = new LinearLayout(this);\n"
                + "    page.setOrientation(1); page.setPadding(32, 48, 32, 16);\n"
                + "    final TextView message = new TextView(this);\n"
                + "    message.setText(\"Нажми кнопку\"); message.setTextSize(24);\n"
                + "    page.addView(message);\n"
                + "    Button button = new Button(this); button.setText(\"Привет, Dragon!\");\n"
                + "    page.addView(button);\n"
                + "    button.setOnClickListener(new View.OnClickListener() {\n"
                + "      @Override public void onClick(View v) { message.setText(\"Кнопка работает!\"); }\n"
                + "    });\n    setContentView(page);\n  }\n}\n";
        if ("counter".equals(id)) return header
                + "  private int value = 0;\n"
                + "  @Override public void onCreate(Bundle state) {\n"
                + "    super.onCreate(state);\n"
                + "    LinearLayout page = new LinearLayout(this); page.setOrientation(1);\n"
                + "    page.setPadding(32, 48, 32, 16);\n"
                + "    final TextView number = new TextView(this);\n"
                + "    number.setTextSize(36); number.setText(\"0\"); page.addView(number);\n"
                + "    Button plus = new Button(this); plus.setText(\"Плюс 1\"); page.addView(plus);\n"
                + "    Button minus = new Button(this); minus.setText(\"Минус 1\"); page.addView(minus);\n"
                + "    plus.setOnClickListener(new View.OnClickListener() {\n"
                + "      @Override public void onClick(View v) { number.setText(String.valueOf(++value)); }\n"
                + "    });\n"
                + "    minus.setOnClickListener(new View.OnClickListener() {\n"
                + "      @Override public void onClick(View v) { number.setText(String.valueOf(--value)); }\n"
                + "    });\n    setContentView(page);\n  }\n}\n";
        if ("notes".equals(id)) return "package " + pkg + ";\n\n"
                + "import android.app.Activity;\nimport android.os.Bundle;\n"
                + "import android.view.View;\nimport android.widget.*;\n\n"
                + "public class MainActivity extends Activity {\n"
                + "  @Override public void onCreate(Bundle state) {\n"
                + "    super.onCreate(state);\n"
                + "    LinearLayout page = new LinearLayout(this); page.setOrientation(1);\n"
                + "    page.setPadding(24, 24, 24, 16);\n"
                + "    final EditText note = new EditText(this); note.setHint(\"Моя заметка\");\n"
                + "    note.setMinLines(6);\n"
                + "    note.setText(getPreferences(MODE_PRIVATE).getString(\"note\", \"\"));\n"
                + "    page.addView(note);\n"
                + "    Button save = new Button(this); save.setText(\"Сохранить заметку\");\n"
                + "    page.addView(save);\n"
                + "    save.setOnClickListener(new View.OnClickListener() {\n"
                + "      @Override public void onClick(View v) {\n"
                + "        getPreferences(MODE_PRIVATE).edit().putString(\"note\", note.getText().toString()).apply();\n"
                + "        Toast.makeText(MainActivity.this, \"Сохранено\", Toast.LENGTH_SHORT).show();\n"
                + "      }\n    });\n    setContentView(page);\n  }\n}\n";
        throw new IOException("Шаблон не найден");
    }

    private Entry readEntry(String id) throws IOException {
        if (id == null || !id.matches("entry_[A-Za-z0-9_]{1,75}")) {
            throw new IOException("Недопустимый идентификатор библиотеки");
        }
        File dir = new File(ensureLibraryRoot(), id);
        if (!dir.isDirectory() || Files.isSymbolicLink(dir.toPath())) {
            throw new IOException("Запись библиотеки отсутствует");
        }
        File nameFile = new File(dir, "name.txt");
        if (!nameFile.isFile() || Files.isSymbolicLink(nameFile.toPath())
                || nameFile.length() > 200) throw new IOException("Повреждены данные проекта");
        String name = new String(Files.readAllBytes(nameFile.toPath()), StandardCharsets.UTF_8).trim();
        if (!name.matches("[A-Za-z][A-Za-z0-9_]{0,49}")) {
            throw new IOException("Недопустимое имя проекта в библиотеке");
        }
        File snapshot = new File(dir, "project");
        if (!snapshot.isDirectory() || Files.isSymbolicLink(snapshot.toPath())) {
            throw new IOException("Копия проекта отсутствует");
        }
        return new Entry(id, name, dir.lastModified());
    }

    private File ensureLibraryRoot() throws IOException {
        if (!libraryRoot.isDirectory() && !libraryRoot.mkdirs()) {
            throw new IOException("Не удалось создать библиотеку проектов");
        }
        if (Files.isSymbolicLink(libraryRoot.toPath())) throw new IOException("Недопустимая ссылка библиотеки");
        return libraryRoot.getCanonicalFile();
    }

    private static final class Budget { int items; long bytes; }

    private static void copyTree(File source, File target, int depth, Budget budget) throws IOException {
        if (depth > MAX_DEPTH) throw new IOException("Слишком глубокая структура каталогов");
        if (Files.isSymbolicLink(source.toPath()) || Files.isSymbolicLink(target.toPath())) {
            throw new IOException("Символические ссылки не поддерживаются: " + source.getName());
        }
        if (++budget.items > MAX_ITEMS) throw new IOException("Превышен предел 12000 элементов");
        if (source.isDirectory()) {
            if (!target.mkdir()) throw new IOException("Не удалось создать папку: " + target.getName());
            File[] contents = source.listFiles();
            if (contents == null) throw new IOException("Не удалось прочитать: " + source.getName());
            for (File item : contents) copyTree(item, new File(target, item.getName()), depth + 1, budget);
        } else if (source.isFile()) {
            if (budget.bytes + source.length() > MAX_TOTAL_BYTES) {
                throw new IOException("Размер копии превышает 400 МБ");
            }
            byte[] buffer = new byte[32768];
            try (BufferedInputStream in = new BufferedInputStream(new FileInputStream(source));
                 BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(target))) {
                int n;
                while ((n = in.read(buffer)) != -1) {
                    budget.bytes += n;
                    if (budget.bytes > MAX_TOTAL_BYTES) throw new IOException("Превышен предел размера копии");
                    out.write(buffer, 0, n);
                }
            }
        } else throw new IOException("Неподдерживаемый файл: " + source.getName());
    }

    private static void moveNewDirectory(File source, File target) throws IOException {
        if (target.exists() || Files.isSymbolicLink(target.toPath())) {
            throw new IOException("Такой проект уже существует: " + target.getName());
        }
        try {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE);
        } catch (java.nio.file.AtomicMoveNotSupportedException e) {
            if (!source.renameTo(target)) throw new IOException("Не удалось завершить сохранение копии");
        }
    }

    private static void deleteTree(File dir, int depth) throws IOException {
        if (depth > MAX_DEPTH + 2 || Files.isSymbolicLink(dir.toPath())) {
            throw new IOException("Небезопасная папка при удалении");
        }
        if (dir.isDirectory()) {
            File[] children = dir.listFiles();
            if (children == null) throw new IOException("Каталог недоступен");
            for (File child : children) deleteTree(child, depth + 1);
        }
        if (!dir.delete()) throw new IOException("Не удалось удалить: " + dir.getName());
    }

    private static void writeSmallFile(File file, String content) throws IOException {
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(content.getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        }
    }

    private static String uniqueProjectName(String preferred, ProjectManager manager) throws IOException {
        String base = preferred.length() > 38 ? preferred.substring(0, 38) : preferred;
        for (int index = 0; index < 1000; index++) {
            String candidate = index == 0 ? preferred : base + "_" + index;
            if (!candidate.matches("[A-Za-z][A-Za-z0-9_]{0,49}")) continue;
            try {
                manager.findProject(candidate);
            } catch (IOException ignored) {
                // findProject also rejects missing dirs, and createProject performs final existence check.
                if (!new File(manager.getProjectsRoot(), candidate).exists()) return candidate;
            }
        }
        throw new IOException("Не удалось подобрать свободное имя проекта");
    }
}
