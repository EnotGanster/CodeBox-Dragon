package com.example.codeboxtest;
import android.app.job.*;
import android.app.*;
import android.content.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class DragonBackupJob extends JobService {
    static final int JOB=29001;
    static final String PREF="dragon-backup-29";
    private volatile Thread task;
    static String run(Context app)throws IOException{
        int created=0,unchanged=0,failed=0;
        StringBuilder errors=new StringBuilder();
        for(File p:new ProjectManager(app).listProjects()){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            try{
                if(DragonMaintenance.backup(app.getFilesDir(),p)==null)unchanged++;else created++;
            }catch(IOException e){failed++;if(errors.length()<1200)errors.append("\n").append(p.getName()).append(" · ").append(e.getMessage());}
        }
        String message=android.text.format.DateFormat.format("dd.MM.yyyy HH:mm",System.currentTimeMillis())+
            "\nНовых копий "+created+" · Без изменений "+unchanged+" · Ошибок "+failed+errors;
        app.getSharedPreferences(PREF,0).edit().putString("last",message).apply();
        return message;
    }
    @Override public boolean onStartJob(JobParameters params){
        if(task!=null||!DragonStudio.running.compareAndSet(false,true)){new android.os.Handler(getMainLooper()).post(()->jobFinished(params,true));return true;}
        task=new Thread(()->{
            boolean retry=false;
            try{run(this);}catch(Exception e){retry=true;}
            finally{
                DragonStudio.running.set(false);
                Thread done=Thread.currentThread();boolean again=retry;
                new android.os.Handler(getMainLooper()).post(()->{
                    if(task==done){task=null;if(!done.isInterrupted())jobFinished(params,again);}
                });
            }
        },"DragonScheduledBackup");
        task.start();return true;
    }
    @Override public boolean onStopJob(JobParameters params){
        Thread t=task;if(t!=null)t.interrupt();task=null;return true;
    }
    static void settings(MainActivity a){
        JobScheduler scheduler=(JobScheduler)a.getSystemService(JOB_SCHEDULER_SERVICE);
        JobInfo job=scheduler.getPendingJob(JOB);
        String last=a.getSharedPreferences(PREF,0).getString("last","Копий по расписанию ещё нет");
        new AlertDialog.Builder(a).setTitle("Резервные копии всех проектов")
            .setMessage((job==null?"Расписание отключено":"Интервал около "+job.getIntervalMillis()/3600000L+" ч")+
            "\nЛокально, по три версии на проект. Android выбирает время при зарядке. Только сохранённые файлы. Копии доступны через «Восстановление».\n\n"+last)
            .setNegativeButton("Закрыть",null)
            .setNeutralButton("Сейчас",(d,i)->DragonCenter.work(a,"Резервные копии",()->run(a)))
            .setPositiveButton("Расписание",(d,i)->new AlertDialog.Builder(a).setTitle("Копировать при зарядке")
                .setItems(new String[]{"Выключить","Каждые 6 часов","Раз в сутки","Раз в неделю"},(x,n)->{
                    try{
                        if(n==0)scheduler.cancel(JOB);
                        else if(scheduler.schedule(new JobInfo.Builder(JOB,new ComponentName(a,DragonBackupJob.class))
                            .setPersisted(true).setRequiresCharging(true).setRequiresStorageNotLow(true)
                            .setPeriodic(new long[]{0,6,24,168}[n]*3600000L).build())!=JobScheduler.RESULT_SUCCESS)
                            throw new IOException("Android отклонил расписание");
                        settings(a);
                    }catch(Exception e){a.studio.error(e);}
                }).show()).show();
    }
}
