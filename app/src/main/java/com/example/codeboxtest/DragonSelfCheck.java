package com.example.codeboxtest;
import android.content.Context;
import android.os.*;
import android.view.View;
import java.util.*;
import static com.example.codeboxtest.DragonStatus.*;

final class DragonSelfCheck {
    static volatile DragonStatus result=DragonStatus.waiting();
    private static final Handler main=new Handler(Looper.getMainLooper());
    private static final Set<Runnable> listeners=new HashSet<>();
    private static int generation;
    private static final java.util.concurrent.ExecutorService worker=java.util.concurrent.Executors.newSingleThreadExecutor();
    static void bind(View view,Runnable refresh){
        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
            public void onViewAttachedToWindow(View v){listeners.add(refresh);refresh.run();}
            public void onViewDetachedFromWindow(View v){listeners.remove(refresh);}
        });
        if(view.isAttachedToWindow()){listeners.add(refresh);refresh.run();}
    }
    private static void publish(int id,DragonStatus status){
        main.post(()->{
            if(id!=generation)return;
            result=status;
            for(Runnable r:new ArrayList<>(listeners))r.run();
        });
    }
    static void run(Context context){
        final Context app=context.getApplicationContext();
        if(Looper.myLooper()!=Looper.getMainLooper()){main.post(()->run(app));return;}
        final int id=++generation;
        publish(id,DragonStatus.waiting());
        worker.execute(()->{
            List<Check> checks=new ArrayList<>();
            try{
                long deadline=SystemClock.elapsedRealtime()+120000;
                while(DragonApplication.STATUS_RUNNING.equals(DragonApplication.getToolchainStatus(app))){
                    if(SystemClock.elapsedRealtime()>deadline)throw new java.io.IOException("Подготовка длится более двух минут. Повторите проверку.");
                    Thread.sleep(150);
                }
                if(DragonApplication.STATUS_ERROR.equals(DragonApplication.getToolchainStatus(app)))
                    checks.add(new Check("Подготовка инструментов",ERROR,DragonApplication.getToolchainReport(app)));
                ToolchainInspector.Report report=ToolchainInspector.inspect(app);
                String repair=" Откройте Настройки → Обновить инструменты из APK.";
                checks.add(tool("Android SDK",report.androidJarPresent,true,"В android.jar не найден класс Activity."+repair));
                checks.add(tool("Компилятор Java · ECJ",report.ecjPresent,true,"Отсутствует DEX или ресурс компилятора."+repair));
                checks.add(tool("Компилятор D8",report.d8Present,true,"Не найден рабочий DEX в d8.jar."+repair));
                DragonNativeAapt2Probe.Result probe=DragonNativeAapt2Probe.inspect(app);
                checks.add(new Check("Ресурсы · AAPT2",probe.selected==null?ERROR:probe.nativeRuns?OK:WARN,
                    probe.selected==null?"Запуск невозможен. Проверьте совместимость устройства.\n"+probe.details:
                    probe.nativeRuns?"Запуск подтверждён":"Работает резервная копия. Основная не запустилась."));
                checks.add(tool("Bundletool · AAB",report.bundletoolPresent,false,"Отсутствует или повреждён Bundletool. Проверка AAB недоступна."+repair));
                StringBuilder keyErrors=new StringBuilder();
                for(String alias:new String[]{DragonKeys.APK,DragonKeys.AAB}){
                    boolean apk=DragonKeys.APK.equals(alias);
                    String title=apk?"Подпись APK":"Подпись AAB";
                    try{
                        DragonKeys.verify(DragonKeys.ensure(alias),alias);
                        checks.add(new Check(title,OK,"Пробная подпись проверена"));
                    }catch(Exception e){
                        keyErrors.append(title).append(" ").append(e).append((char)10);
                        checks.add(new Check(title,apk?ERROR:WARN,"Ключ AndroidKeyStore недоступен. Проверьте раздел «Подпись и безопасность».\n"+e));
                    }
                }
                DragonKeys.lastFailure=keyErrors.toString();
                try{ZipProbe.verify(app.getCacheDir());checks.add(new Check("ZIP · импорт",OK,"Запись и распаковка 32 КиБ, проверка содержимого и кириллицы"));}
                catch(Exception ex){checks.add(new Check("ZIP · импорт",ERROR,ex.getMessage()+" · проверьте место в кэше"));}
                checks.add(storage(app.getCacheDir().getUsableSpace()));
            }catch(Exception|LinkageError e){
                checks.add(new Check("Проверка не завершена",ERROR,e.toString()));
            }
            publish(id,new DragonStatus(checks));
        });
    }
}
