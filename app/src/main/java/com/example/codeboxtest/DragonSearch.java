package com.example.codeboxtest;
import android.app.*;
import android.widget.*;
import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import static com.example.codeboxtest.DragonMobileCodeEditor.*;

final class DragonSearch {
    static class Hit {
        File file;
        String title, fingerprint;
        int count;
    }
    static int count(String s,String q){
        if(q.isEmpty())return 0;
        int n=0,p=0;
        while((p=s.indexOf(q,p))>=0){p+=q.length();n++;}
        return n;
    }
    static String changed(String s,String q,String replacement)throws IOException{
        if(q.isEmpty()||s.length()+(long)count(s,q)*(replacement.length()-q.length())>1048576)
            throw new IOException("Пустой запрос или слишком большой результат");
        String result=s.replace(q,replacement);
        if(result.getBytes("UTF-8").length>1048576)throw new IOException("Результат больше 1 МБ");
        return result;
    }
    static List<Hit> scan(File project,String q)throws IOException{
        List<Hit> hits=new ArrayList<>();
        Files.walkFileTree(project.toPath(),new SimpleFileVisitor<Path>(){
            long total;int visited;
            public FileVisitResult preVisitDirectory(Path p,BasicFileAttributes a)throws IOException{
                if(p.getNameCount()-project.toPath().getNameCount()>40)throw new IOException("Слишком глубокий каталог");
                if(!p.equals(project.toPath())&&p.getFileName().toString().matches("[.].*|build|out|bin"))return FileVisitResult.SKIP_SUBTREE;
                return FileVisitResult.CONTINUE;
            }
            public FileVisitResult visitFile(Path p,BasicFileAttributes a)throws IOException{
                if(++visited>20000)throw new IOException("Больше 20 000 файлов");
                if(a.isRegularFile()&&p.getFileName().toString().matches(".+[.](java|kt|xml|kts|gradle|properties)")&&a.size()<=1048576){
                    if((total+=a.size())>33554432)throw new IOException("Исходники больше 32 МБ");
                    byte[] data=Files.readAllBytes(p);
                    String s=decodeUtf8(data,startsWithBom(data));
                    int n=count(s,q);
                    if(n>0){
                        Hit h=new Hit();h.file=p.toFile();h.fingerprint=hash(data);h.count=n;
                        int line=1;
                        for(int i=0,end=s.indexOf(q);i<end;i++)if(s.charAt(i)==10)line++;
                        h.title=project.toPath().relativize(p)+" · стр. "+line+" · ×"+n;
                        hits.add(h);
                    }
                }
                return FileVisitResult.CONTINUE;
            }
        });
        return hits;
    }
    static String prepare(File project,Hit h,String q,String r)throws IOException{
        byte[] data=readSafe(validateFile(project,h.file));
        if(!h.fingerprint.equals(hash(data)))throw new IOException("Файл изменён. Повторите поиск.");
        return changed(decodeUtf8(data,startsWithBom(data)),q,r);
    }
    static void apply(File root,File project,List<Hit> hits,String q,String r)throws IOException{
        for(Hit h:hits)prepare(project,h,q,r);
        DragonCheckpoint.create(root,project);
        int done=0;
        try{
            for(Hit h:hits){
                commitDraft(project,h.file,prepare(project,h,q,r),h.fingerprint,false);
                done++;
            }
        }catch(IOException e){throw new IOException("Изменено файлов "+done+". Копия в разделе восстановления. "+e.getMessage(),e);}
    }
    static void replaceHere(Activity a,EditText editor){form(a,null,editor);}
    static void form(Activity a,File project,EditText editor){
        LinearLayout l=new LinearLayout(a);l.setOrientation(1);
        EditText query=new EditText(a),replacement=new EditText(a);
        query.setHint("Найти с учётом регистра");replacement.setHint("Замена · пусто для удаления");
        l.addView(query);l.addView(replacement);
        new AlertDialog.Builder(a).setTitle(project==null?"Замена в файле":"Поиск в проекте").setView(l)
            .setMessage(project==null?"Точное совпадение текста":"Java, Kotlin, XML, Gradle и properties до 1 МБ каждый")
            .setNegativeButton("Отмена",null).setPositiveButton("Найти",(d,i)->{
                String q=query.getText().toString(),r=replacement.getText().toString();
                if(q.isEmpty())return;
                if(project!=null){run((MainActivity)a,project,q,r,null);return;}
                String s=editor.getText().toString();int n=count(s,q);
                if(n==0){Toast.makeText(a,"Нет совпадений",0).show();return;}
                new AlertDialog.Builder(a).setTitle("Совпадений "+n).setMessage(q+" → "+(r.isEmpty()?"удалить":r))
                    .setNegativeButton("Отмена",null).setPositiveButton("Заменить",(b,j)->{
                        try{if(s.equals(editor.getText().toString()))editor.getText().replace(0,s.length(),changed(s,q,r));}
                        catch(Exception e){Toast.makeText(a,e.getMessage(),1).show();}
                    }).show();
            }).show();
    }
    static void run(MainActivity a,File project,String q,String r,List<Hit> plan){
        if(!DragonStudio.running.compareAndSet(false,true)){DragonCenter.busy(a);return;}
        new Thread(()->{
            try{
                if(plan!=null){
                    apply(a.getFilesDir(),project,plan,q,r);
                    a.runOnUiThread(()->Toast.makeText(a,"Изменено файлов "+plan.size(),1).show());return;
                }
                List<Hit> hits=scan(project,q);
                String[] labels=new String[hits.size()];
                for(int i=0;i<labels.length;i++)labels[i]=hits.get(i).title;
                a.runOnUiThread(()->{
                    if(a.isDestroyed()||a.isFinishing())return;
                    AlertDialog.Builder b=new AlertDialog.Builder(a).setTitle("Найдено файлов "+hits.size())
                        .setItems(labels,(d,i)->a.resumeSource(project,hits.get(i).file)).setNegativeButton("Закрыть",null);
                    if(labels.length>0&&!q.equals(r))b.setPositiveButton("Заменить…",(d,i)->
                        new AlertDialog.Builder(a).setTitle("Изменить все файлы ("+labels.length+")?")
                            .setMessage(q+" → "+(r.isEmpty()?"удалить":r)+"\nСначала будет создана резервная копия.")
                            .setNegativeButton("Отмена",null).setPositiveButton("Заменить",(x,y)->run(a,project,q,r,hits)).show());
                    b.show();
                });
            }catch(Exception e){a.runOnUiThread(()->{if(!a.isDestroyed())a.studio.error(e);});}
            finally{DragonStudio.running.set(false);}
        },"DragonSearch").start();
    }
}
