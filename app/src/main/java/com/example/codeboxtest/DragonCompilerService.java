package com.example.codeboxtest;

import android.app.Service;
import android.content.*;
import android.os.*;
import java.io.*;
import java.nio.file.Files;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Bound, app-private compiler. No signing keys or full logs are sent through Binder. */
public final class DragonCompilerService extends Service {
    private static final int RUN=1, STEP=2, DONE=3, FAILED=4, STOP=5;
    private final AtomicBoolean busy = new AtomicBoolean();
    private volatile String active;
    private final Messenger endpoint = new Messenger(new Handler(Looper.getMainLooper(), m -> {
        final Bundle request=m.getData();
        final String id=request.getString("id","");
        if(m.what==STOP && id.equals(active)) {
            android.os.Process.killProcess(android.os.Process.myPid());
            return true;
        }
        if(m.what!=RUN || m.replyTo==null || !id.matches("[a-f0-9-]{36}")) return true;
        final Messenger client=m.replyTo;
        if(!busy.compareAndSet(false,true)) {
            send(client,FAILED,"Компилятор занят");
            return true;
        }
        active=id;
        new Thread(()->{
            DragonApkBuilder.observer.set(s->send(client,STEP,s));
            int code=FAILED;
            String value="Ошибка компилятора";
            try {
                File project=new File(getFilesDir(),"projects/"+request.getString("name"));
                DragonMonitor.retry.set(request.getBoolean("retry"));
                DragonApkBuilder.Result r=DragonApkBuilder.compileProject(this,project,request.getBoolean("bundle"),request.getInt("version",0));
                try(Writer writer=Files.newBufferedWriter(logFile(this,id).toPath(),java.nio.charset.StandardCharsets.UTF_8)){
                    writer.write(r.details);
                }
                if(r.success) {
                    value=r.unsignedApk.getAbsolutePath();
                    code=DONE;
                } else value=r.stage;
            } catch(OutOfMemoryError oom) { value="OutOfMemoryError"; }
            catch(Exception | LinkageError e) { value=e.toString(); }
            finally {
                DragonMonitor.retry.remove();
                DragonApkBuilder.observer.remove();
                active=null;
                busy.set(false);
            }
            send(client,code,value);
        },"DragonCompiler").start();
        return true;
    }));

    @Override public IBinder onBind(Intent intent) { return endpoint.getBinder(); }

    private static File logFile(Context c,String id) {
        return new File(c.getCacheDir(),"compile-"+id+".txt");
    }

    private static void send(Messenger to,int code,String value) {
        Message m=Message.obtain(null,code);
        Bundle data=new Bundle();
        data.putString("value",value);
        m.setData(data);
        try { to.send(m); } catch(RemoteException ignored) { }
    }

    static final class Job implements ServiceConnection {
        private final CountDownLatch done=new CountDownLatch(1);
        private final String id=java.util.UUID.randomUUID().toString();
        private final Bundle request=new Bundle();
        private final DragonApkBuilder.Observer progress;
        private volatile Messenger remote;
        private volatile boolean cancelled;
        private String value="Процесс компилятора завершён системой";
        private boolean success;

        Job(DragonApkBuilder.Observer progress) { this.progress=progress; }

        private synchronized void finish(boolean ok,String message) {
            if(done.getCount()==0) return;
            success=ok;
            value=message;
            done.countDown();
        }

        public void onServiceDisconnected(ComponentName name) { finish(false,"Процесс компилятора остановлен"); }
        public void onBindingDied(ComponentName name) { onServiceDisconnected(name); }
        public void onNullBinding(ComponentName name) { onServiceDisconnected(name); }

        public void onServiceConnected(ComponentName name,IBinder binder) {
            if(cancelled || done.getCount()==0) return;
            remote=new Messenger(binder);
            Message m=Message.obtain(null,RUN);
            m.setData(request);
            m.replyTo=new Messenger(new Handler(Looper.getMainLooper(),reply->{
                String text=reply.getData().getString("value","");
                if(reply.what==STEP) {
                    if(done.getCount()!=0) progress.update(text);
                } else finish(reply.what==DONE,text);
                return true;
            }));
            try { remote.send(m); } catch(RemoteException e) { finish(false,e.toString()); }
        }

        void cancel() {
            cancelled=true;
            Messenger service=remote;
            if(service!=null) {
                Message m=Message.obtain(null,STOP);
                m.setData(new Bundle(request));
                try { service.send(m); } catch(RemoteException ignored) { }
            }
            finish(false,"Сборка отменена");
        }

        File compile(Context context,File project,boolean bundle,boolean retry,int version,StringBuilder report) throws Exception {
            Context c=context.getApplicationContext();
            request.putString("id",id);
            request.putString("name",project.getName());
            request.putBoolean("bundle",bundle);
            request.putBoolean("retry",retry);
            request.putInt("version",version);
            if(!c.bindService(new Intent(c,DragonCompilerService.class),this,Context.BIND_AUTO_CREATE))
                throw new IOException("Служба компиляции недоступна");
            File log=logFile(c,id);
            try {
                if(!done.await(15,TimeUnit.MINUTES)) {
                    cancel();
                    throw new IOException("Превышено время сборки (15 мин)");
                }
                if(log.isFile()){
                    try(Reader reader=Files.newBufferedReader(log.toPath(),java.nio.charset.StandardCharsets.UTF_8)){
                        char[] buf=new char[8192];
                        int n;
                        while((n=reader.read(buf))!=-1)report.append(buf,0,n);
                    }
                    report.append('\n');
                }
                if(!success || cancelled) throw new IOException(cancelled?"Сборка отменена":value);
                return new File(value);
            } finally {
                c.unbindService(this);
                log.delete();
            }
        }
    }
}
