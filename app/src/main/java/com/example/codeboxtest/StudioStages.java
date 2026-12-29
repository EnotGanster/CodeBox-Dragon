package com.example.codeboxtest;

// Times reflect the interval between compiler notifications, including IPC.
final class StudioStages {
    static final String[] names={"Ресурсы  ·  AAPT2","Компиляция  ·  ECJ","DEX","Упаковка","Подпись"};
    final long[] times=new long[5];
    long since;
    int active=-1,failed=-1;
    void clear(){java.util.Arrays.fill(times,-1);active=failed=-1;}
    StudioStages(){clear();}
    void event(String msg,long now){
        if(msg.startsWith("Проект ")||msg.startsWith("Повтор с одним")){clear();return;}
        int next=msg.startsWith("Компиляция ресурсов")||msg.startsWith("Связывание ресурсов")?0:
            msg.startsWith("Компиляция Java")?1:msg.startsWith("Создание DEX")?2:
            msg.startsWith("Упаковка")||msg.startsWith("Подготовка модуля")||msg.startsWith("Архив AAB")?3:
            msg.startsWith("Подпись ")?4:-1;
        if(next<0||next==active)return;
        finish(true,now);since=now;active=next;
    }
    void finish(boolean success,long now){
        if(active<0)return;
        times[active]=Math.max(0,now-since);
        if(!success)failed=active;
        active=-1;
    }
}
