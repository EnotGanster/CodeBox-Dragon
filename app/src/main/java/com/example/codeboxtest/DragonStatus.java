package com.example.codeboxtest;
import java.util.*;

final class DragonStatus {
    static final int WAIT=-1, OK=0, WARN=1, ERROR=2;
    static final class Check {
        final String name,detail;
        final int level;
        Check(String name,int level,String detail){this.name=name;this.level=level;this.detail=detail;}
    }
    final List<Check> items;
    final int level;
    final long time;
    final String heading;
    DragonStatus(List<Check> checks){
        ArrayList<Check> sorted=new ArrayList<>(checks);
        Collections.sort(sorted,(a,b)->Integer.compare(b.level,a.level));
        items=Collections.unmodifiableList(sorted);
        level=sorted.isEmpty()?WAIT:sorted.get(0).level;
        heading=level==ERROR?"Ошибка":level==WARN?"Внимание":level==OK?"Всё в порядке":"Проверяем…";
        time=System.currentTimeMillis();
    }
    static DragonStatus waiting(){return new DragonStatus(Collections.emptyList());}
    static Check storage(long bytes){
        long mb=bytes/1048576;
        String free="Свободно "+mb+" МиБ.";
        return new Check("Место для сборки",mb<16?ERROR:mb<256?WARN:OK,free+
            (mb<16?" Сборка требует минимум 16 МиБ. Освободите место.":mb<256?" Для крупных проектов может не хватить места.":""));
    }
    static Check tool(String title,boolean present,boolean required,String issue){
        return new Check(title,present?OK:required?ERROR:WARN,present?"Проверка пройдена":issue);
    }
}
