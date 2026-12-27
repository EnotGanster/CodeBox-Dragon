package com.example.codeboxtest;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;

/** File operations for Codibox Dragon projects. No screen or navigation logic. */
public final class ProjectManager {
    private static final int MAX_DEPTH = 40;
    private final File projectsRoot;

    public ProjectManager(Context context) {
        projectsRoot = new File(context.getApplicationContext().getFilesDir(), "projects");
    }

    public File getProjectsRoot() {
        return projectsRoot;
    }

    public File[] listProjects() throws IOException {
        File root = ensureRoot();
        File[] files = root.listFiles();
        if (files == null) throw new IOException("Не удалось прочитать каталог проектов");
        ArrayList<File> projects = new ArrayList<File>();
        for (File file : files) {
            // Reserved hidden temporary project used by DragonStartupCheck.
            if (file.isDirectory() && !file.getName().startsWith(".dragon-check-")
                    && !Files.isSymbolicLink(file.toPath())) {
                projects.add(file);
            }
        }
        File[] result = projects.toArray(new File[projects.size()]);
        Arrays.sort(result, new Comparator<File>() {
            @Override public int compare(File a, File b) {
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
        return result;
    }

    public int countProjects() throws IOException {
        return listProjects().length;
    }

    public File findProject(String name) throws IOException {
        validateName(name);
        File root = ensureRoot();
        File entry = new File(root, name);
        if (Files.isSymbolicLink(entry.toPath())) throw new IOException("Ссылка вместо проекта");
        File project = entry.getCanonicalFile();
        if (!root.equals(project.getParentFile()) || !project.isDirectory()
                || Files.isSymbolicLink(project.toPath())) {
            throw new IOException("Проект не найден или путь небезопасен");
        }
        return project;
    }

    File createEmpty(String name) throws IOException {
        validateName(name);
        File dir=new File(ensureRoot(),name);
        if(!dir.mkdir())throw new IOException("Проект уже существует или папка недоступна");
        return dir;
    }

    public File createProject(String name) throws IOException {
        validateName(name);
        File root = ensureRoot();
        File project = new File(root, name);
        if (project.exists()) throw new IOException("Проект с таким именем уже существует");
        if (!project.mkdir()) throw new IOException("Не удалось создать папку проекта");

        String pkg = "com.example." + name.toLowerCase(Locale.ROOT);
        File javaDir = new File(project, "app/src/main/java/" + pkg.replace('.', '/'));
        File layoutDir = new File(project, "app/src/main/res/layout");
        try {
            if (!javaDir.mkdirs() || !layoutDir.mkdirs()) {
                throw new IOException("Не удалось создать структуру проекта");
            }
            String manifest = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n"
                    + "<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\" package=\"" + pkg + "\" android:versionCode=\"1\" android:versionName=\"1.0\">\n"
                    + "    <uses-sdk android:minSdkVersion=\"26\" android:targetSdkVersion=\"28\"/>\n"
                    + "    <application android:label=\"" + name + "\" android:theme=\"@android:style/Theme.Material.Light.NoActionBar\">\n"
                    + "        <activity android:name=\".MainActivity\" android:exported=\"true\">\n"
                    + "            <intent-filter><action android:name=\"android.intent.action.MAIN\"/>"
                    + "<category android:name=\"android.intent.category.LAUNCHER\"/></intent-filter>\n"
                    + "        </activity>\n    </application>\n</manifest>\n";
            String java = "package " + pkg + ";\n\nimport android.app.Activity;\n"
                    + "import android.os.Bundle;\nimport android.widget.TextView;\n\n"
                    + "public class MainActivity extends Activity {\n"
                    + "    @Override public void onCreate(Bundle state) {\n"
                    + "        super.onCreate(state);\n"
                    + "        TextView text = new TextView(this);\n"
                    + "        text.setText(\"Hello from " + name + "!\");\n"
                    + "        text.setTextSize(24);\n"
                    + "        setContentView(text);\n    }\n}\n";
            String gradle = "plugins { id 'com.android.application' }\n"
                    + "android {\n    namespace '" + pkg + "'\n    compileSdk 35\n"
                    + "    defaultConfig {\n        applicationId '" + pkg + "'\n"
                    + "        minSdk 26\n        targetSdk 28\n        versionCode 1\n"
                    + "        versionName '1.0'\n    }\n}\n";
            write(new File(project, "app/src/main/AndroidManifest.xml"), manifest);
            write(new File(javaDir, "MainActivity.java"), java);
            write(new File(project, "app/build.gradle"), gradle);
            return project;
        } catch (IOException error) {
            try { deleteTree(project, 0); } catch (IOException ignored) { }
            throw error;
        }
    }

    public void deleteProject(String name) throws IOException {
        File project = findProject(name);
        deleteTree(project, 0);
    }

    public void deleteProject(File project) throws IOException {
        if (project == null) throw new IOException("Проект не указан");
        File safe = findProject(project.getName());
        if (!safe.equals(project.getCanonicalFile())) {
            throw new IOException("Небезопасный путь проекта");
        }
        deleteTree(safe, 0);
    }

    private File ensureRoot() throws IOException {
        if (!projectsRoot.exists() && !projectsRoot.mkdirs()) {
            throw new IOException("Не удалось создать каталог проектов");
        }
        if (Files.isSymbolicLink(projectsRoot.toPath())) {
            throw new IOException("Каталог проектов является символической ссылкой");
        }
        File root = projectsRoot.getCanonicalFile();
        if (!root.isDirectory()) throw new IOException("Каталог проектов недоступен");
        return root;
    }

    private void validateName(String name) throws IOException {
        if (name == null || !name.matches("[A-Za-z][A-Za-z0-9_]{0,49}")) {
            throw new IOException("Название: латинская буква, затем буквы, цифры или _ (до 50 символов)");
        }
    }

    private void write(File file, String value) throws IOException {
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(value.getBytes(StandardCharsets.UTF_8));
        }
    }

    private void deleteTree(File file, int depth) throws IOException {
        if (depth > MAX_DEPTH) throw new IOException("Превышена глубина каталогов");
        if (Files.isSymbolicLink(file.toPath())) throw new IOException("Обнаружена символическая ссылка");
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children == null) throw new IOException("Не удалось прочитать " + file.getName());
            for (File child : children) deleteTree(child, depth + 1);
        }
        if (!file.delete()) throw new IOException("Не удалось удалить " + file.getName());
    }
}
