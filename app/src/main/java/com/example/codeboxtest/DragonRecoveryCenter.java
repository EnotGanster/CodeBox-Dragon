package com.example.codeboxtest;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.widget.EditText;
import android.widget.Toast;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** Stage 21.6. Caller must stop all project writers and builds first. */
public final class DragonRecoveryCenter {
    private static final AtomicBoolean BUSY = new AtomicBoolean();
    private static final int CRASH=0, BACKUP=1, ARCHIVES=2, RESTORE=3, SNAPSHOT=4,
            VERSIONS=5, PREVIEW=6, FILE_RESTORE=7, SAFE_NEXT=8, NORMAL_NEXT=9;
    private final Activity activity;
    private final File project, projects, backups, history;
    private final DragonSafeMode.Launch launch;

    private DragonRecoveryCenter(Activity a, File p, DragonSafeMode.Launch l) throws IOException {
        activity=a; launch=l;
        if (p==null || Files.isSymbolicLink(p.toPath())) throw new IOException("Недопустимый проект");
        project=p.getCanonicalFile();
        projects=new File(a.getFilesDir(),"projects").getCanonicalFile();
        if (!project.isDirectory() || !projects.equals(project.getParentFile()))
            throw new IOException("Проект должен находиться в каталоге files/projects");
        File base=new File(a.getFilesDir(),"dragon-recovery");
        backups=new File(base,"backups"); history=new File(base,"history");
    }
    public static void show(Activity a, File p) { show(a,p,DragonApplication.launch); }
    /** Use only an existing process session; never call begin() from the UI. */
    public static void show(Activity a, File p, DragonSafeMode.Launch l) {
        if (a==null || a.isFinishing() || a.isDestroyed()) return;
        try { new DragonRecoveryCenter(a,p,l).menu(); }
        catch (Exception e) { new AlertDialog.Builder(a).setTitle("Dragon Recovery")
                .setMessage(message(e)).setPositiveButton("Закрыть",null).show(); }
    }
    private static String message(Exception e) { return e.getMessage()==null?e.getClass().getSimpleName():e.getMessage(); }
    private boolean alive() { return !activity.isFinishing() && !activity.isDestroyed(); }
    private DialogInterface.OnClickListener back() {
        return new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d,int w) { menu(); }
        };
    }
    private void menu() {
        if (!alive()) return;
        if (BUSY.get()) { Toast.makeText(activity,"Операция Recovery ещё выполняется",Toast.LENGTH_SHORT).show(); return; }
        new AlertDialog.Builder(activity).setTitle("Dragon Recovery · "+project.getName())
                .setItems(new String[]{"Журнал последнего сбоя","Создать резервную копию",
                    "Восстановить проект из копии","История исходного файла","Безопасный режим","Копии по расписанию","Перенос проекта · ZIP"},
                    new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d,int i) {
                            switch(i) {
                                case 0: run(CRASH,null,null,null); break;
                                case 1: confirmBackup(); break;
                                case 2: run(ARCHIVES,null,null,null); break;
                                case 3: choosePath(); break;
                                case 4: safe(); break;
                                case 5: if(activity instanceof MainActivity)DragonBackupJob.settings((MainActivity)activity);break;
                                case 6: if(activity instanceof MainActivity)((MainActivity)activity).studio.save(project);break;
                                default: break;
                            }
                        }
                    }).setNegativeButton("Закрыть",null).show();
    }
    private void info(String title,String text) {
        if (!alive()) return;
        new AlertDialog.Builder(activity).setTitle(title).setMessage(text)
                .setPositiveButton("В центр",back()).setNegativeButton("Закрыть",null).show();
    }
    private DialogInterface.OnClickListener action(final int op,final String path,final String id,final File archive) {
        return new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d,int w) { run(op,path,id,archive); }
        };
    }
    private void confirmBackup() {
        new AlertDialog.Builder(activity).setTitle("Резервная копия")
                .setMessage("Сохраните и закройте редакторы, остановите другие операции записи. ZIP останется во внутренней памяти Dragon, не в Загрузках.")
                .setNegativeButton("Назад",back()).setPositiveButton("Создать",action(BACKUP,null,null,null)).show();
    }
    private void restoreName(final File archive) {
        final EditText input=new EditText(activity); input.setSingleLine(true);
        String name=project.getName(); if(name.length()>40) name=name.substring(0,40);
        input.setText(name+"_Restored"); input.setHint("Project_Restored");
        new AlertDialog.Builder(activity).setTitle("Имя нового проекта").setView(input)
                .setMessage("Существующие проекты не перезаписываются. Остановите все операции записи.")
                .setNegativeButton("Назад",back()).setPositiveButton("Восстановить",new DialogInterface.OnClickListener(){
                    @Override public void onClick(DialogInterface d,int w) { run(RESTORE,input.getText().toString().trim(),null,archive); }
                }).show();
    }
    private void choosePath() {
        final EditText input=new EditText(activity); input.setSingleLine(true);
        input.setHint("app/src/main/AndroidManifest.xml");
        new AlertDialog.Builder(activity).setTitle("История файла").setView(input)
                .setMessage("Путь относительно корня текущего проекта. Ручные версии сохраняются здесь. Автоматические доступны в меню редактора.")
                .setNegativeButton("Назад",back()).setPositiveButton("Открыть",new DialogInterface.OnClickListener(){
                    @Override public void onClick(DialogInterface d,int w) {
                        final String path=input.getText().toString().trim();
                        if(path.isEmpty()) { info("История","Путь не указан"); return; }
                        new AlertDialog.Builder(activity).setTitle("История · "+path)
                                .setItems(new String[]{"Сохранить текущую редакцию","Просмотреть версии"},new DialogInterface.OnClickListener(){
                                    @Override public void onClick(DialogInterface d,int i) { run(i==0?SNAPSHOT:VERSIONS,path,null,null); }
                                }).setNegativeButton("Назад",back()).show();
                    }
                }).show();
    }
    private void safe() {
        if(launch==null) { info("Безопасный режим","Модуль 21.4 присутствует, но не подключён к запуску. Нужны актуальные DragonApplication.java и MainActivity.java."); return; }
        new AlertDialog.Builder(activity).setTitle("Безопасный режим")
                .setMessage((launch.isSafeMode()?"Текущий запуск: безопасный":"Текущий запуск: обычный")+"\nНезавершённых запусков: "+launch.getInterruptedStarts())
                .setNegativeButton("Назад",back()).setNeutralButton("Безопасный далее",action(SAFE_NEXT,null,null,null))
                .setPositiveButton("Обычный далее",action(NORMAL_NEXT,null,null,null)).show();
    }
    private static String date(long t) { return DateFormat.getDateTimeInstance().format(new Date(t)); }
    private Object execute(int op,String path,String id,File archive) throws Exception {
        switch(op) {
            case CRASH: return DragonCrashReporter.readLastReport(activity.getApplicationContext());
            case BACKUP: return DragonProjectBackup.create(project,backups);
            case ARCHIVES: {
                List<File> list=new ArrayList<File>();
                if(backups.exists()) {
                    File[] entries=backups.listFiles();
                    if(entries==null) throw new IOException("Каталог копий недоступен");
                    for(File f:entries) if(f.isFile() && !Files.isSymbolicLink(f.toPath()) && f.getName().endsWith(".zip")) list.add(f);
                }
                Collections.sort(list,new Comparator<File>() {
                    @Override public int compare(File a,File b) { return Long.compare(b.lastModified(),a.lastModified()); }
                });
                return list.toArray(new File[list.size()]);
            }
            case RESTORE: return DragonProjectRecovery.restore(archive,projects,path);
            case SNAPSHOT: return new DragonFileHistory(project,history).snapshotBeforeEdit(path);
            case VERSIONS: {
                List<DragonFileHistory.Version> list=new DragonFileHistory(project,history).listVersions(path);
                return list.toArray(new DragonFileHistory.Version[list.size()]);
            }
            case PREVIEW: {
                byte[] data=new DragonFileHistory(project,history).readVersion(path,id);
                int count=Math.min(data.length,16000);
                return (data.length>count?"[Показаны первые 16 000 байт]\n\n":"")+new String(data,0,count,StandardCharsets.UTF_8);
            }
            case FILE_RESTORE: new DragonFileHistory(project,history).restore(path,id); return path;
            case SAFE_NEXT: if(launch==null) throw new IOException("Режим не подключён"); launch.requestSafeOnNextLaunch(); return "Безопасный";
            case NORMAL_NEXT: if(launch==null) throw new IOException("Режим не подключён"); launch.requestNormalOnNextLaunch(); return "Обычный";
            default: throw new IOException("Неизвестная операция");
        }
    }
    private void result(int op,final String path,final String id,Object value) {
        switch(op) {
            case CRASH: {
                final String report=(String)value;
                if(report.isEmpty()) { info("Журнал сбоев","Отчёт отсутствует или недоступен. Перехватчик должен быть подключён при запуске."); return; }
                new AlertDialog.Builder(activity).setTitle("Последний Java-сбой").setMessage(report)
                        .setNegativeButton("Назад",back()).setPositiveButton("Копировать",new DialogInterface.OnClickListener(){
                            @Override public void onClick(DialogInterface d,int w) {
                                try {
                                    ClipboardManager c=(ClipboardManager)activity.getSystemService(Context.CLIPBOARD_SERVICE);
                                    if(c==null) { info("Журнал сбоев","Буфер обмена недоступен"); return; }
                                    c.setPrimaryClip(ClipData.newPlainText("Dragon Recovery",report));
                                    Toast.makeText(activity,"Отчёт скопирован",Toast.LENGTH_SHORT).show(); menu();
                                } catch(RuntimeException e) { info("Ошибка копирования",message(e)); }
                            }
                        }).show(); break;
            }
            case BACKUP: { File f=(File)value; info("Копия создана",f.getName()+"\n"+f.length()+" байт"); break; }
            case ARCHIVES: {
                final File[] files=(File[])value;
                if(files.length==0) { info("Резервные копии","Сначала создайте копию в этом центре."); return; }
                String[] labels=new String[files.length];
                for(int i=0;i<files.length;i++) labels[i]=date(files[i].lastModified())+" · "+files[i].getName();
                new AlertDialog.Builder(activity).setTitle("Выберите копию").setItems(labels,new DialogInterface.OnClickListener(){
                    @Override public void onClick(DialogInterface d,int i) { restoreName(files[i]); }
                }).setNegativeButton("Назад",back()).show(); break;
            }
            case RESTORE: { DragonProjectRecovery.Result r=(DragonProjectRecovery.Result)value;
                info("Проект восстановлен",r.project.getName()+"\nФайлов: "+r.files+"\nБайт: "+r.bytes+"\nВернитесь в список проектов и обновите его."); break; }
            case SNAPSHOT: { DragonFileHistory.Version v=(DragonFileHistory.Version)value;
                info("Версия сохранена",date(v.timeMillis)+"\n"+v.sizeBytes+" байт"); break; }
            case VERSIONS: {
                final DragonFileHistory.Version[] versions=(DragonFileHistory.Version[])value;
                if(versions.length==0) { info("История","Версий пока нет."); return; }
                String[] labels=new String[versions.length];
                for(int i=0;i<versions.length;i++) labels[i]=date(versions[i].timeMillis)+" · "+versions[i].sizeBytes+" байт";
                new AlertDialog.Builder(activity).setTitle("Редакции файла").setItems(labels,new DialogInterface.OnClickListener(){
                    @Override public void onClick(DialogInterface d,int i) { run(PREVIEW,path,versions[i].id,null); }
                }).setNegativeButton("Назад",back()).show(); break;
            }
            case PREVIEW: new AlertDialog.Builder(activity).setTitle("Предпросмотр версии (UTF-8)").setMessage((String)value)
                    .setNegativeButton("Назад",action(VERSIONS,path,null,null)).setPositiveButton("Восстановить",new DialogInterface.OnClickListener(){
                        @Override public void onClick(DialogInterface d,int w) {
                            new AlertDialog.Builder(activity).setTitle("Заменить исходный файл?")
                                    .setMessage("Закройте редакторы и остановите сборку. Текущая редакция, если существует, будет сохранена. Затем откройте файл заново.")
                                    .setNegativeButton("Отмена",back()).setPositiveButton("Восстановить",action(FILE_RESTORE,path,id,null)).show();
                        }
                    }).show(); break;
            case FILE_RESTORE: info("Файл восстановлен",(String)value); break;
            case SAFE_NEXT: case NORMAL_NEXT: info("Режим задан",value+" при следующем запуске процесса."); break;
            default: break;
        }
    }
    private void run(final int op,final String path,final String id,final File archive) {
        if(!alive()) return;
        if(!BUSY.compareAndSet(false,true)) { info("Dragon Recovery","Другая операция ещё выполняется"); return; }
        final DragonProgress progress;
        try { progress=new DragonProgress(activity); progress.setMessage("Dragon Recovery: операция выполняется…"); progress.setCancelable(false); progress.show(); }
        catch(RuntimeException e) { BUSY.set(false); info("Ошибка Recovery",message(e)); return; }
        try {
            new Thread(new Runnable(){ @Override public void run(){
                Object out=null; String error=null;
                try { out=execute(op,path,id,archive); } catch(Exception e) { error=message(e); }
                final Object value=out; final String failure=error;
                activity.runOnUiThread(new Runnable(){ @Override public void run(){
                    BUSY.set(false);
                    if(!alive()) return;
                    progress.dismiss();
                    if(failure!=null) info("Ошибка Recovery",failure); else result(op,path,id,value);
                }});
            }},"dragon-recovery-center").start();
        } catch(RuntimeException e) { BUSY.set(false); progress.dismiss(); info("Ошибка Recovery",message(e)); }
    }
}
