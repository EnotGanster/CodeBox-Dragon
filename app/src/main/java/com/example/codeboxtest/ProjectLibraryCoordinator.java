package com.example.codeboxtest;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.DialogInterface;
import android.widget.Toast;

import java.io.File;

/** Background actions and confirmation dialogs for the offline project library. */
public final class ProjectLibraryCoordinator {
    public interface Listener {
        void onLibraryActionComplete(File openedProject, boolean refreshLibrary);
    }

    private final Activity activity;
    private final ProjectManager projects;
    private final ProjectLibraryManager library;
    private final Listener listener;
    private boolean busy;

    public ProjectLibraryCoordinator(Activity activity, ProjectManager projects,
                                     ProjectLibraryManager library, Listener listener) {
        this.activity = activity;
        this.projects = projects;
        this.library = library;
        this.listener = listener;
    }

    public void save(final File project) {
        if (project == null) return;
        new AlertDialog.Builder(activity).setTitle("📚 В библиотеку проектов")
                .setMessage("Создать независимую копию проекта «" + project.getName()
                        + "»? Оригинал останется в рабочем пространстве.")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Сохранить копию", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        execute("Сохраняем проект", new Task() {
                            @Override public Result run() throws Exception {
                                library.saveProject(project, projects);
                                return new Result("Проект сохранён в библиотеке", null, false);
                            }
                        });
                    }
                }).show();
    }

    public void restore(final String id) {
        new AlertDialog.Builder(activity).setTitle("Восстановить проект?")
                .setMessage("В рабочем пространстве появится новая копия. "
                        + "Существующие проекты не будут перезаписаны.")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Восстановить", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        execute("Восстанавливаем проект", new Task() {
                            @Override public Result run() throws Exception {
                                File restored = library.restoreProject(id, projects);
                                return new Result("Восстановлено: " + restored.getName(), restored, false);
                            }
                        });
                    }
                }).show();
    }

    public void delete(final String id) {
        new AlertDialog.Builder(activity).setTitle("Удалить копию из библиотеки?")
                .setMessage("Удалится только сохранённая копия. "
                        + "Рабочие проекты останутся на месте.")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Удалить", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        execute("Удаляем копию", new Task() {
                            @Override public Result run() throws Exception {
                                library.deleteEntry(id);
                                return new Result("Копия удалена из библиотеки", null, true);
                            }
                        });
                    }
                }).show();
    }

    public void createTemplate(final String id) {
        execute("Создаём проект из шаблона", new Task() {
            @Override public Result run() throws Exception {
                File created = library.createTemplate(id, projects);
                return new Result("Создан проект: " + created.getName(), created, false);
            }
        });
    }

    private interface Task { Result run() throws Exception; }
    private static final class Result {
        final String message;
        final File open;
        final boolean refreshLibrary;
        Result(String message, File open, boolean refreshLibrary) {
            this.message = message;
            this.open = open;
            this.refreshLibrary = refreshLibrary;
        }
    }

    private synchronized void execute(String title, final Task task) {
        if (busy) {
            Toast.makeText(activity, "Сначала завершите текущую операцию", Toast.LENGTH_SHORT).show();
            return;
        }
        busy = true;
        final ProgressDialog progress = new ProgressDialog(activity);
        progress.setTitle(title);
        progress.setMessage("Копирование и проверка файлов…");
        progress.setIndeterminate(true);
        progress.setCancelable(false);
        progress.show();
        new Thread(new Runnable() {
            @Override public void run() {
                Result result = null;
                Exception failure = null;
                try { result = task.run(); }
                catch (Exception e) { failure = e; }
                final Result ready = result;
                final Exception error = failure;
                activity.runOnUiThread(new Runnable() {
                    @Override public void run() {
                        synchronized (ProjectLibraryCoordinator.this) { busy = false; }
                        progress.dismiss();
                        if (activity.isFinishing() || activity.isDestroyed()) return;
                        if (error != null) {
                            new AlertDialog.Builder(activity).setTitle("Ошибка библиотеки проектов")
                                    .setMessage(error.getMessage() == null ? error.toString() : error.getMessage())
                                    .setPositiveButton("OK", null).show();
                            return;
                        }
                        if (ready != null) {
                            listener.onLibraryActionComplete(ready.open, ready.refreshLibrary);
                            Toast.makeText(activity, ready.message, Toast.LENGTH_LONG).show();
                        }
                    }
                });
            }
        }, "dragon-project-library").start();
    }
}
