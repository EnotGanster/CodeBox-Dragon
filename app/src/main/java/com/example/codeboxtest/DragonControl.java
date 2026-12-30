package com.example.codeboxtest;
import android.app.*;
import android.os.*;
import android.content.*;
import java.io.*;
import java.util.*;

final class DragonControl {
    static final String PREF="dragon-engine-29";
    static int cap(Context c,int workers){
        int value=c.getSharedPreferences(PREF,0).getInt("limit",4);
        return Math.max(1,Math.min(workers,value));
    }
    static String status(Context a){
        ActivityManager.MemoryInfo info=new ActivityManager.MemoryInfo();
        ((ActivityManager)a.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(info);
        PowerManager pm=(PowerManager)a.getSystemService(Context.POWER_SERVICE);
        int heat=-1;
        if(Build.VERSION.SDK_INT>=29&&pm!=null)try{heat=pm.getCurrentThermalStatus();}catch(RuntimeException ignored){}
        Runtime vm=Runtime.getRuntime();
        int workers=cap(a,DragonWorkPolicy.workers(vm.availableProcessors(),vm.maxMemory()>>20,info.availMem>>20,info.lowMemory,heat,false));
        return "Android "+Build.VERSION.RELEASE+" · API "+Build.VERSION.SDK_INT+
            "\nARM64 · "+(Arrays.asList(Build.SUPPORTED_ABIS).contains("arm64-v8a")?"доступен":"не обнаружен")+
            "\nДоступно ОЗУ "+(info.availMem>>20)+" МиБ · лимит Java "+(vm.maxMemory()>>20)+" МиБ"+
            "\nСвободно на диске "+(a.getFilesDir().getUsableSpace()>>20)+" МиБ"+
            "\nНагрев · "+(heat<0?"нет данных":heat>=3?"высокий":heat>0?"повышен":"норма")+
            "\nDEX · "+(DragonWorkPolicy.pause(info.availMem>>20,info.lowMemory,heat)?"ожидание охлаждения или памяти":"до "+workers+" потоков");
    }
    static void open(MainActivity a){
        new AlertDialog.Builder(a).setTitle("Обслуживание · 3.0.9").setMessage(status(a))
            .setNegativeButton("Закрыть",null).setPositiveButton("Параметры",(d,i)->menu(a)).show();
    }
    static void menu(MainActivity a){
        new AlertDialog.Builder(a).setTitle("Обслуживание").setItems(new String[]{"Резервные копии и расписание",
            "Переносимые ключи подписи","Лимит потоков DEX","Анализ кэша сборки","Обновить показатели"},(d,i)->{
            if(i==0)DragonBackupJob.settings(a);
            if(i==1)DragonSigning.choose(a);
            if(i==2)new AlertDialog.Builder(a).setTitle("Верхний предел DEX").setItems(
                new String[]{"Экономный · 1","Сбалансированный · до 2","Автоматически · до 4"},(x,n)->{
                    a.getSharedPreferences(PREF,0).edit().putInt("limit",1<<n).apply();open(a);
                }).show();
            if(i==3)cache(a);
            if(i==4)open(a);
        }).setNegativeButton("Закрыть",null).show();
    }
    static void cache(MainActivity a){
        if(!DragonStudio.running.compareAndSet(false,true)){DragonCenter.busy(a);return;}
        long cutoff=System.currentTimeMillis()-7*DragonMaintenance.DAY;
        new Thread(()->{
            try{
                long all=DragonMaintenance.cache(a.getCacheDir(),"",Long.MAX_VALUE,false);
                long stale=DragonMaintenance.cache(a.getCacheDir(),"",cutoff,false);
                a.runOnUiThread(()->{
                    if(a.isDestroyed()||a.isFinishing())return;
                    AlertDialog.Builder b=new AlertDialog.Builder(a).setTitle("Кэш компиляции")
                        .setMessage("Всего "+(all/1024)+" КиБ\nНе использовалось 7 дней · "+(stale/1024)+" КиБ\nПри следующей сборке данные будут созданы заново.")
                        .setNegativeButton("Закрыть",null);
                    if(stale>0)b.setPositiveButton("Очистить старое",(d,i)->DragonCenter.work(a,"Очистка",()->
                        "Освобождено "+(DragonMaintenance.cache(a.getCacheDir(),"",cutoff,true)/1024)+" КиБ"));
                    b.show();
                });
            }catch(Exception ex){a.runOnUiThread(()->{if(!a.isDestroyed())a.studio.error(ex);});}
            finally{DragonStudio.running.set(false);}
        },"DragonCache").start();
    }
    static void audit(MainActivity a,File p){
        DragonCenter.work(a,"Целостность · "+p.getName(),()->{
            DragonMaintenance.Index index=new DragonMaintenance.Index(p);
            File backups=new File(a.getFilesDir(),"dragon-recovery/backups");
            File[] list=backups.listFiles(f->f.isFile()&&f.getName().matches("scheduled-"+p.getName()+"-[0-9]{13}-[a-f0-9]{64}[.]zip")&&!java.nio.file.Files.isSymbolicLink(f.toPath()));
            String digest=index.id(),state="Для сравнения создайте копию в разделе расписания.";
            if(list!=null&&list.length>0){
                Arrays.sort(list,(x,y)->y.getName().compareTo(x.getName()));
                if(list[0].getName().endsWith("-"+digest+".zip")){
                    DragonMaintenance.verify(list[0],index);state="Файлы совпадают с последней копией. ZIP прочитан и проверен.";
                }else state="Состав или содержимое изменились после последней копии.";
            }
            return "Файлов "+index.files.size()+" · "+index.bytes+" Б\nSHA-256 списка файлов\n"+digest+"\n\n"+state+
                "\nМанифест · "+(index.files.containsKey("app/src/main/AndroidManifest.xml")?"есть":"не найден в app/src/main");
        });
    }
}
