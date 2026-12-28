package com.example.codeboxtest;

import android.app.*;
import android.content.*;
import android.os.*;
import java.util.concurrent.atomic.AtomicReference;

/** Foreground lifetime for one user-started batch. No unattended restarts. */
public final class DragonQueueService extends Service {
    private static final String CHANNEL="dragon.builds";
    private static final int ID=401;
    private static final AtomicReference<Runnable> pending=new AtomicReference<>();
    private static volatile DragonQueueService active;

    static void submit(Activity host,Runnable task) {
        if(!pending.compareAndSet(null,task)) throw new IllegalStateException("Запуск уже запрошен");
        try {
            host.startForegroundService(new Intent(host,DragonQueueService.class));
        } catch(RuntimeException e) {
            pending.compareAndSet(task,null);
            throw e;
        }
    }
    static void update(String text) {
        DragonQueueService current=active;
        if(current!=null) try {
            current.getSystemService(NotificationManager.class).notify(ID,current.notification(text));
        } catch(RuntimeException ignored) {}
    }
    private Notification notification(String text) {
        Intent show=new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent open=PendingIntent.getActivity(this,0,show,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.stat_sys_download)
          .setContentTitle("CodeBox Dragon").setContentText(text).setOngoing(true)
          .setVisibility(Notification.VISIBILITY_SECRET).setOnlyAlertOnce(true).setContentIntent(open).build();
    }
    @Override public int onStartCommand(Intent intent,int flags,int id) {
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Сборка проектов",NotificationManager.IMPORTANCE_LOW));
        startForeground(ID,notification("Подготовка сборки"));
        Runnable task=pending.getAndSet(null);
        if(task==null) { stopSelf(id);return START_NOT_STICKY; }
        active=this;
        new Thread(()->{
            try { task.run(); }
            finally {
                new Handler(Looper.getMainLooper()).post(()->{
                    if(stopSelfResult(id)) {
                        active=null;
                        stopForeground(STOP_FOREGROUND_REMOVE);
                    }
                });
            }
        },"DragonQueue").start();
        return START_NOT_STICKY;
    }
    @Override public IBinder onBind(Intent intent) {return null;}
}
