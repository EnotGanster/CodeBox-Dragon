package com.example.codeboxtest;
import android.app.ActivityManager;
import android.content.Context;
import android.os.*;
import java.io.IOException;

final class DragonMonitor {
    static final ThreadLocal<Integer> limit=new ThreadLocal<>();
    static final ThreadLocal<Boolean> retry=new ThreadLocal<>();

    static void gate(Context app,StringBuilder log) throws IOException,InterruptedException {
        ActivityManager am=(ActivityManager)app.getSystemService(Context.ACTIVITY_SERVICE);
        PowerManager pm=(PowerManager)app.getSystemService(Context.POWER_SERVICE);
        ActivityManager.MemoryInfo info=new ActivityManager.MemoryInfo();
        Runtime vm=Runtime.getRuntime();
        for(int i=0;;i++) {
            am.getMemoryInfo(info);
            int heat=-1;
            if(Build.VERSION.SDK_INT>=29 && pm!=null) {
                try {heat=pm.getCurrentThermalStatus();} catch(RuntimeException ignored) {}
            }
            long free=info.availMem>>20;
            if(!DragonWorkPolicy.pause(free,info.lowMemory,heat)) {
                int workers=DragonWorkPolicy.workers(vm.availableProcessors(),vm.maxMemory()>>20,
                        free,info.lowMemory,heat,Boolean.TRUE.equals(retry.get()));
                long headroom=(vm.maxMemory()-vm.totalMemory()+vm.freeMemory())>>20;
                workers=DragonControl.cap(app,DragonWorkPolicy.limitHeap(workers,headroom));
                log.append("Запас Java heap, МиБ: ").append(headroom).append('\n');
                limit.set(workers);
                log.append("Доступно ОЗУ, МиБ: ").append(free).append(", тепловой статус: ")
                   .append(heat<0?"недоступен":Integer.toString(heat)).append(", лимит потоков: ").append(workers).append('\n');
                return;
            }
            String reason=heat>=3?"перегрев":"нехватка памяти";
            if(i==0) {
                DragonApkBuilder.progress("Пауза: "+reason);
                log.append("Пауза: ").append(reason).append('\n');
            }
            if(i>=30) throw new IOException("Сборка остановлена через 60 с: "+reason);
            Thread.sleep(2000);
        }
    }
}
