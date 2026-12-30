package com.example.codeboxtest;

import java.io.IOException;
import java.util.*;

final class DragonCycle {
    static final int LIMIT=2;
    private final Set<String> errors=new HashSet<>();
    int attempts;
    boolean stopped;

    String finish(boolean ok,boolean interrupted,String log){
        if(stopped||interrupted)return stop("Цикл остановлен");
        if(ok)return stop("APK собран");
        if(attempts>=LIMIT)return stop("Достигнут предел исправлений");
        StringBuilder diagnostic=new StringBuilder();
        for(String line:log.split("\n")){
            String text=line.trim().toLowerCase(Locale.ROOT);
            if(text.contains("error")||text.contains("ошиб")||text.contains("exception")||text.contains("cannot "))
                diagnostic.append(text.replaceAll("\\d+","#")).append('\n');
        }
        if(diagnostic.length()==0)return stop("Нет явной ошибки для анализа");
        if(!errors.add(diagnostic.toString()))return stop("Ошибка повторилась");
        attempts++;
        return null;
    }
    String stop(String reason){stopped=true;return reason;}

    void verify(DragonChanges approved,DragonChanges current)throws IOException{
        if(!approved.sources.keySet().equals(current.sources.keySet()))throw new IOException(stop("Изменился набор файлов"));
        for(String path:approved.sources.keySet()){
            if(!approved.get(path).after.equals(current.get(path).before))
                throw new IOException(stop("Файл изменился вне цикла. Проверьте его заново · "+path));
        }
    }

    static void checkAuto(String path,String before,String after)throws IOException{
        if(!path.endsWith(".java")||before.isEmpty()||after.isEmpty()||
           before.length()>2048||after.length()>2048||DragonChanges.SECRET.matcher(after).find())
            throw new IOException("Автопилот допускает только небольшие замены Java. Перейдите к ручной проверке.");
    }

    static String append(String journal,String event){
        String[] rows=journal.isEmpty()?new String[0]:journal.split("\n");
        StringBuilder result=new StringBuilder();
        for(int i=Math.max(0,rows.length-39);i<rows.length;i++)result.append(rows[i]).append('\n');
        return result.append(event.replace('\n',' ')).toString();
    }
}
