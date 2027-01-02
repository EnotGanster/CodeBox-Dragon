package com.example.codeboxtest;
import android.app.AlertDialog;
import android.content.Intent;
import android.widget.EditText;
import java.io.*;
import java.util.*;
import java.util.regex.*;

final class FixReport {
    static String report(File files,File project,String log)throws IOException{
        StringBuilder body=new StringBuilder("CodeBox Dragon 4.3 · локальная сборка. Найди причину ошибки. Предложи минимальные правки. Если данных мало, запроси нужные файлы. Верни JSON без Markdown {\"answer\":\"описание\",\"edits\":[{\"path\":\"путь\",\"before\":\"точный уникальный фрагмент без номеров строк\",\"after\":\"замена\"}]}. Для объяснения без правок верни пустой массив edits.\n");
        body.append(DragonChanges.cleanReport(files,log));
        Matcher m=DragonDoctor.LOCATION.matcher(log);
        Set<String> attached=new HashSet<>();
        while(m.find()&&attached.size()<4){
            try{
                File f=DragonDoctor.resolve(project,m.group(1));
                String path=project.toPath().relativize(f.toPath()).toString();
                if(!DragonChanges.allowed(path)||f.length()>131072||!attached.add(path))continue;
                String[] lines=new DragonChanges.Source(project,path).before.split("\n");
                int at=Integer.parseInt(m.group(2))-1;
                if(at<0||at>=lines.length)continue;
                body.append("\n").append(path).append(" · строка ").append(at+1).append("\n");
                for(int j=Math.max(0,at-3);j<=Math.min(at+3,lines.length-1);j++){
                    String line=lines[j];
                    body.append(line.length()>360||line.contains("://")||DragonChanges.SECRET.matcher(line).find()?"[скрыто]":line).append('\n');
                }
            }catch(Exception ignored){}
        }
        return body.toString();
    }
    static void share(MainActivity a,File p,String log){
        EditText text=new EditText(a);text.setMaxLines(11);text.setSaveEnabled(false);
        try{text.setText(report(a.getFilesDir(),p,log));}catch(Exception e){a.studio.error(e);return;}
        new AlertDialog.Builder(a).setTitle("Проверьте журнал и фрагменты кода. Уберите личные данные.").setView(text)
            .setNegativeButton("Отмена",null).setPositiveButton("Поделиться",(d,i)->{
                Intent msg=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,text.getText().toString());
                try{a.startActivity(Intent.createChooser(msg,"Выберите ChatGPT"));}catch(Exception e){a.studio.error(e);}
            }).show();
    }
    static void imports(MainActivity a,File p,String log,Runnable close){
        try{
            Map<String,Set<String>> fixes=new LinkedHashMap<>();
            Matcher m=DragonDoctor.LOCATION.matcher(log);
            while(m.find()&&fixes.size()<8){
                try{
                    File f=DragonDoctor.resolve(p,m.group(1));
                    String path=p.toPath().relativize(f.toPath()).toString();
                    if(!path.endsWith(".java")||!DragonChanges.allowed(path))continue;
                    int end=log.indexOf("\n---",m.end());
                    String block=log.substring(m.start(),Math.min(end<0?log.length():end,m.start()+1100));
                    String imp=DragonDoctor.suggestion(new DragonChanges.Source(p,path).before,block,false);
                    if(imp!=null)fixes.computeIfAbsent(path,k->new TreeSet<>()).add(imp);
                }catch(Exception ignored){}
            }
            if(fixes.isEmpty())throw new IOException("Не найдены пропущенные импорты из справочника Java и Android.");
            DragonChanges batch=new DragonChanges(p,fixes.keySet());
            for(String path:fixes.keySet()){
                String code=batch.get(path).before,nl=code.contains("\r\n")?"\r\n":"\n";
                int at=DragonOutline.insertion(code);
                StringBuilder add=new StringBuilder(at>0?nl:"");
                for(String imp:fixes.get(path))add.append("import ").append(imp).append(";").append(nl);
                batch.set(path,code.substring(0,at)+add+code.substring(at));
            }
            DragonAI.review(a,batch,close);
        }catch(Exception e){a.studio.error(e);}
    }
}
