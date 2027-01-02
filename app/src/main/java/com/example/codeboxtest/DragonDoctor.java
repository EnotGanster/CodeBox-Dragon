package com.example.codeboxtest;
import java.io.*;
import java.util.*;
import java.util.regex.*;
import android.app.AlertDialog;
import static com.example.codeboxtest.DragonMobileCodeEditor.*;

final class DragonDoctor {
    static final Pattern LOCATION=Pattern.compile("(?im)^(?:\\d+\\. ERROR in |(?:.*?\\s)?)([^\\r\\n]+?\\.(?:java|kt|xml))(?:(?: \\(at line |:)(\\d{1,7})(?:\\)|:))");
    static final Pattern UNKNOWN=Pattern.compile("\\b([A-Z][a-zA-Z0-9_]*) cannot be resolved to a type\\b|symbol:\\s+class\\s+([A-Z]\\w*)");
    static String advice(String log){
        String s=log.toLowerCase(Locale.ROOT);
        if(s.contains("cannot be resolved to a type")||s.contains("cannot find symbol"))return "Класс не найден. Проверьте имя, импорт и наличие библиотеки в зависимостях.";
        if(s.contains("duplicate class")||s.contains("повтор класса"))return "Один класс поставляют две библиотеки. Сравните app/libs и зависимости Gradle. Уберите одну из копий после проверки версий.";
        if(s.contains("resource")&&s.contains("not found"))return "Ресурс не найден. Проверьте имя ссылки в XML и соответствующий файл в res.";
        if(s.contains("no space left"))return "Недостаточно места. Экспортируйте старые сборки и освободите память.";
        if(s.contains("uses-sdk")||s.contains("targetsdk ниже"))return "Сверьте minSdk и targetSdk в манифесте и Gradle. Целевая версия не должна быть ниже минимальной.";
        return DragonHealth.hint(log);
    }
    static File resolve(File project,String raw)throws IOException{
        File f=new File(raw.trim());
        if(!f.isAbsolute())f=new File(project,raw.trim());
        return validateFile(project,f);
    }
    static String suggestion(String source,String block,boolean kt){
        Matcher m=UNKNOWN.matcher(block);
        if(!m.find())return null;
        String name=m.group(1)==null?m.group(2):m.group(1);
        for(String path:DragonOutline.candidates(source,kt))if(path.endsWith("."+name))return path;
        return null;
    }
    static void show(MainActivity a,File p,DragonLog log,Runnable close){
        if(DragonStudio.running.get()){DragonCenter.busy(a);return;}
        Matcher m=LOCATION.matcher(log.text);
        List<String> labels=new ArrayList<>(),blocks=new ArrayList<>();
        List<File> files=new ArrayList<>();
        List<Integer> lines=new ArrayList<>();
        while(m.find()&&files.size()<60){
            try{
                File file=resolve(p,m.group(1));
                int end=log.text.indexOf("\n---",m.end());
                String block=log.text.substring(m.start(),Math.min(end<0?log.text.length():end,m.start()+1300));
                int line=Integer.parseInt(m.group(2));
                files.add(file);lines.add(line);blocks.add(block);
                labels.add(file.getName()+" · "+line+"\n"+advice(block));
            }catch(Exception ignored){}
        }
        AlertDialog.Builder b=new AlertDialog.Builder(a).setTitle("Dragon Doctor").setNegativeButton("Закрыть",null);
        if(labels.isEmpty())b.setMessage(log.errors==0?"В текущем журнале ошибок не найдено.":advice(log.text));
        else b.setItems(labels.toArray(new String[0]),(d,i)->detail(a,p,files.get(i),lines.get(i),blocks.get(i),close));
        b.setPositiveButton("Помощь",(d,i)->new AlertDialog.Builder(a).setTitle("Ошибки сборки")
            .setItems(new String[]{"Отправить ошибку в ChatGPT","Исправить импорты Java","Вставить ответ JSON"},(v,k)->{
                if(k==0)FixReport.share(a,p,log.text);
                if(k==1)FixReport.imports(a,p,log.text,close);
                if(k==2)new DragonAI(a,p).importReply();
            }).show());
        b.setNeutralButton("Зависимости",(d,i)->DragonCatalog.inspect(a,p)).show();
    }
    static void detail(MainActivity a,File p,File f,int line,String block,Runnable close){
        try{
            byte[] data=readSafe(validateFile(p,f));
            String source=decodeUtf8(data,startsWithBom(data)),stamp=hash(data);
            boolean kt=f.getName().endsWith(".kt");
            String imp=f.getName().endsWith(".xml")?null:suggestion(source,block,kt);
            String insert=imp==null?"":"import "+imp+(kt?"":";");
            AlertDialog.Builder b=new AlertDialog.Builder(a).setTitle(f.getName()+" · "+line)
                .setMessage(advice(block)+"\n\n"+block+(imp==null?"":"\n\nПосле резервного копирования будет добавлено\n+ "+insert))
                .setNegativeButton("Закрыть",null).setNeutralButton("К строке",(d,i)->{close.run();a.doctorLine(p,f,line);});
            if(imp!=null&&!a.editorVisible())b.setPositiveButton("Исправить",(d,i)->DragonCenter.work(a,"Dragon Doctor",()->{
                int at=DragonOutline.insertion(source);
                String nl=source.contains("\r\n")?"\r\n":"\n";
                String fixed=source.substring(0,at)+(at>0?nl:"")+insert+nl+source.substring(at);
                File copy=DragonCheckpoint.create(a.getFilesDir(),p);
                commitDraft(p,f,fixed,stamp,false);
                return "Импорт добавлен. Повторите сборку.\nКопия "+copy.getName();
            }));
            b.show();
        }catch(Exception ex){a.studio.error(ex);}
    }
}
