package com.example.codeboxtest;

import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;

/**
 * Moves whole Android projects between the working folder and the library shelf.
 *
 * This is intentionally separate from ProjectLibraryManager: its existing
 * snapshots/templates remain untouched. A moved project has exactly one active
 * location; no copy is created and no existing destination is overwritten.
 *
 * Storage: <application files>/project-library-shelf/<project name>/
 * Works on Android API 26+.
 */
public final class ProjectLibraryMoveManager {

    private static final String SHELF_NAME = "project-library-shelf";

    private final ProjectManager projects;
    private final File appFilesRoot;

    public ProjectLibraryMoveManager(Context context, ProjectManager projects) {
        if (context == null || projects == null) {
            throw new IllegalArgumentException("Context и ProjectManager обязательны");
        }
        this.projects = projects;
        this.appFilesRoot = context.getApplicationContext().getFilesDir();
    }

    /** Move an existing working project into the shelf without duplicating it. */
    public synchronized File moveToLibrary(File project) throws IOException {
        if (project == null) throw new IOException("Не выбран проект");
        String name = project.getName();
        validateName(name);

        // ProjectManager checks membership in the working folder.
        File source = projects.findProject(name);
        if (!source.getCanonicalFile().equals(project.getCanonicalFile())) {
            throw new IOException("Проект находится вне рабочей папки");
        }
        File shelf = ensureShelfRoot();
        File destination = new File(shelf, name);
        moveDirectory(source, destination);
        return destination;
    }

    /** Return a stored project to the working folder using its original name. */
    public synchronized File moveToProjects(String storedName) throws IOException {
        return moveToProjectsAs(storedName, storedName);
    }

    /**
     * Return a stored project under a different name when the original name
     * is already occupied. The content itself is never rewritten.
     */
    public synchronized File moveToProjectsAs(String storedName, String targetName)
            throws IOException {
        validateName(storedName);
        validateName(targetName);

        File shelf = ensureShelfRoot();
        File source = ensureDirectChild(shelf, storedName);
        if (!isRegularDirectory(source)) {
            throw new IOException("Проект не найден в библиотеке: " + storedName);
        }

        File working = ensureProjectsRoot();
        File destination = ensureDirectChild(working, targetName);
        moveDirectory(source, destination);
        return destination;
    }

    /** List projects physically stored on the shelf, not snapshot templates. */
    public synchronized File[] listStoredProjects() throws IOException {
        File shelf = ensureShelfRoot();
        File[] items = shelf.listFiles();
        if (items == null) throw new IOException("Не удалось прочитать библиотеку проектов");
        ArrayList<File> result = new ArrayList<File>();
        for (File item : items) {
            if (isValidName(item.getName()) && isRegularDirectory(item)) {
                result.add(item);
            }
        }
        File[] sorted = result.toArray(new File[result.size()]);
        Arrays.sort(sorted, new Comparator<File>() {
            @Override public int compare(File a, File b) {
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
        return sorted;
    }

    public synchronized int countStoredProjects() throws IOException {
        return listStoredProjects().length;
    }

    private File ensureProjectsRoot() throws IOException {
        File root = projects.getProjectsRoot();
        if (!root.exists() && !root.mkdirs()) {
            throw new IOException("Не удалось создать рабочую папку проектов");
        }
        if (!isRegularDirectory(root)) {
            throw new IOException("Рабочая папка проектов недоступна или небезопасна");
        }
        File canonical = root.getCanonicalFile();
        File app = ensureAppFilesRoot();
        if (!app.equals(canonical.getParentFile())) {
            throw new IOException("Рабочая папка находится вне каталога приложения");
        }
        return canonical;
    }

    private File ensureShelfRoot() throws IOException {
        File app = ensureAppFilesRoot();
        File shelf = new File(app, SHELF_NAME);
        if (!shelf.exists() && !shelf.mkdirs()) {
            throw new IOException("Не удалось создать папку библиотеки проектов");
        }
        if (!isRegularDirectory(shelf)) {
            throw new IOException("Папка библиотеки недоступна или небезопасна");
        }
        File canonical = shelf.getCanonicalFile();
        if (!app.equals(canonical.getParentFile())) {
            throw new IOException("Папка библиотеки находится вне каталога приложения");
        }
        if (canonical.equals(ensureProjectsRoot())) {
            throw new IOException("Рабочая папка и библиотека должны быть разными");
        }
        return canonical;
    }

    private File ensureAppFilesRoot() throws IOException {
        if (!isRegularDirectory(appFilesRoot)) {
            throw new IOException("Каталог приложения недоступен или небезопасен");
        }
        return appFilesRoot.getCanonicalFile();
    }

    private File ensureDirectChild(File root, String name) throws IOException {
        validateName(name);
        File child = new File(root, name);
        if (!root.equals(child.getCanonicalFile().getParentFile())) {
            throw new IOException("Небезопасный путь проекта");
        }
        return child;
    }

    private void moveDirectory(File source, File destination) throws IOException {
        if (!isRegularDirectory(source)) {
            throw new IOException("Исходная папка проекта недоступна или небезопасна");
        }
        Path from = source.toPath();
        Path to = destination.toPath();
        // The user must decide how to resolve name collisions: never merge or replace.
        if (Files.exists(to, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Проект «" + destination.getName()
                    + "» уже существует в целевой папке. Замена запрещена.");
        }
        // Both roots are in the app's files directory on the same filesystem.
        // Files.move moves the directory entry: no zip and no destructive copy.
        Files.move(from, to);
        if (!isRegularDirectory(destination)) {
            throw new IOException("Папка перемещена, но результат требует проверки: "
                    + destination.getAbsolutePath());
        }
    }

    private static boolean isRegularDirectory(File file) {
        return file != null
                && Files.isDirectory(file.toPath(), LinkOption.NOFOLLOW_LINKS)
                && !Files.isSymbolicLink(file.toPath());
    }

    private static boolean isValidName(String name) {
        return name != null && name.matches("[A-Za-z][A-Za-z0-9_]{0,49}");
    }

    private static void validateName(String name) throws IOException {
        if (!isValidName(name)) {
            throw new IOException("Недопустимое имя проекта");
        }
    }
}
