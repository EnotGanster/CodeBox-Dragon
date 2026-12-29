package com.example.codeboxtest;

import android.app.*;
import android.widget.*;
import android.content.*;
import java.io.*;
import java.util.*;
import java.nio.file.*;

final class DragonCenter {
    static void trash(MainActivity a){
        try{
            File[] entries=DragonStore.trash(a.getFilesDir());
            if(entries.length==0){Toast.makeText(a,"Корзина пуста",Toast.LENGTH_SHORT).show();return;}
            String[] labels=new String[entries.length];
            for(int i=0;i<entries.length;i++){
                String name=entries[i].getName();
                labels[i]=name.substring(51)+" · "+date(name);
            }
            new AlertDialog.Builder(a).setTitle("Корзина · восстановить").setItems(labels,(v,i)->{
                if(!DragonStudio.running.compareAndSet(false,true)){busy(a);return;}
                try{DragonStore.move(a.getFilesDir(),entries[i],true);a.homePage(1);}
                catch(Exception e){a.studio.error(e);}
                finally{DragonStudio.running.set(false);}
            }).setNegativeButton("Закрыть",null).show();
        }catch(Exception e){a.studio.error(e);}
    }
    static String date(String name){
        return android.text.format.DateFormat.format("dd.MM.yy HH:mm:ss",Long.parseLong(name.substring(0,13))).toString();
    }
    static void history(MainActivity a,File project){
        try{
            File[] logs=DragonStore.history(a.getFilesDir(),project.getName());
            String[] labels=new String[logs.length+1];
            labels[0]="Последний журнал полностью";
            for(int i=0;i<logs.length;i++){
                try(BufferedReader in=Files.newBufferedReader(logs[i].toPath())){
                    labels[i+1]=date(logs[i].getName())+"\n"+in.readLine();
                }
            }
            new AlertDialog.Builder(a).setTitle("Сборки · "+project.getName()).setItems(labels,(v,i)->{
                if(i==0){DragonBuildWindow w=new DragonBuildWindow(a,project,true);w.show(null);w.openLog();return;}
                File f=logs[i-1];
                try{
                    if(f.length()>300000||Files.isSymbolicLink(f.toPath()))throw new IOException("Журнал недоступен");
                    String text=new String(Files.readAllBytes(f.toPath()),"UTF-8");
                    new AlertDialog.Builder(a).setTitle(labels[i]).setMessage(text).setPositiveButton("Закрыть",null)
                        .setNeutralButton("Сохранить",(d,n)->a.studio.save(f)).show();
                }catch(Exception e){a.studio.error(e);}
            }).setNegativeButton("Закрыть",null).show();
        }catch(Exception e){a.studio.error(e);}
    }
    static void output(MainActivity a,File project,File f){
        boolean apk=f.getName().endsWith(".apk");
        if(apk){DragonPackages.open(a,project,f,false);return;}
        String[] actions={"Сохранить","История сборок",apk?"Установить APK":"Проверить Bundletool"};
        new AlertDialog.Builder(a).setTitle(f.getName()).setItems(actions,(v,i)->{
            if(i==0)a.studio.save(f);
            if(i==1)history(a,project);
            if(i==2&&apk)DragonTabletApkInstaller.install(a,project,null);
            if(i==2&&!apk)work(a,"Проверяем AAB",()->DragonBundletoolValidator.validate(a,project).details);
        }).show();
    }
    static void busy(Activity a){Toast.makeText(a,"Дождитесь окончания текущей операции",Toast.LENGTH_SHORT).show();}
    interface Job{String run()throws Exception;}
    static void work(MainActivity a,String title,Job job){
        if(!DragonStudio.running.compareAndSet(false,true)){busy(a);return;}
        DragonProgress progress=DragonProgress.open(a,title);
        new Thread(()->{
            String message;
            try{message=job.run();}catch(Exception|LinkageError ex){message=ex.toString();}
            finally{DragonStudio.running.set(false);}
            String result=message;
            a.runOnUiThread(()->{
                if(a.isDestroyed()||a.isFinishing())return;
                progress.dismiss();
                new AlertDialog.Builder(a).setTitle(title).setMessage(result).setPositiveButton("Закрыть",null).show();
            });
        },"DragonCenter").start();
    }
    static void repair(MainActivity a){
        new AlertDialog.Builder(a).setTitle("Исправить автоматически?")
            .setMessage("Проверить встроенные архивы, восстановить отсутствующие и повреждённые инструменты из APK, затем повторить диагностику. Проекты и ключи не удаляются.")
            .setPositiveButton("Исправить",(d,n)->work(a,"Восстановление инструментов",()->{
                try{
                    DragonToolchainInitializer.Result r=DragonToolchainInitializer.install(a,false);
                    DragonApplication.repaired(a,r);
                    return "Установлено файлов: "+r.installedCount+"\n"+r.details;
                }finally{DragonSelfCheck.run(a);}
            })).setNegativeButton("Отмена",null).show();
    }
    static void safe(MainActivity a,DragonSafeMode.Launch launch){
        LinearLayout content=new LinearLayout(a);content.setOrientation(1);content.setPadding(36,60,36,40);
        TextView title=new TextView(a);title.setTextSize(20);
        title.setText("Dragon · Безопасный режим\n\nНезавершённых запусков: "+launch.getInterruptedStarts()+"\nЗагрузка инструментов и открытие вкладок приостановлены.\n");
        content.addView(title);
        Button retry=new Button(a);retry.setText("Попробовать обычный запуск");
        retry.setOnClickListener(v->{
            try{
                launch.requestNormalOnNextLaunch();
                DragonApplication app=(DragonApplication)a.getApplication();
                app.retry();
                a.recreate();
            }catch(Exception e){a.studio.error(e);}
        });
        content.addView(retry);
        Button fix=new Button(a);fix.setText("Проверить инструменты");fix.setOnClickListener(v->repair(a));content.addView(fix);
        try{
            for(File p:new ProjectManager(a).listProjects()){
                Button item=new Button(a);item.setAllCaps(false);item.setText("Восстановление · "+p.getName());
                item.setOnClickListener(v->DragonRecoveryCenter.show(a,p,launch));content.addView(item);
            }
        }catch(Exception e){a.studio.error(e);}
        ScrollView sc=new ScrollView(a);sc.addView(content);a.setContentView(sc);
    }
}
