package com.example.codeboxtest;

import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.regex.Pattern;
import static com.example.codeboxtest.DragonMobileCodeEditor.*;

final class DragonChanges {
    static final Pattern SECRET=Pattern.compile("(?i)(?:gh[pousr]_[a-z0-9_]{10,}|github_pat_[a-z0-9_]+|sk-[a-z0-9_-]{12,}|-----BEGIN [A-Z ]*PRIVATE KEY-----|\\bBearer\\s+\\S{6,}|(?:password|api[_-]?key|token|secret|authorization)[\"']?\\s*[:=]\\s*[\"']?[^\\s,;]{4,})");
    static boolean allowed(String path){
        return path.length()<=320&&path.matches("(?:[\\p{L}0-9_-]+/)*[\\p{L}0-9_-][\\p{L}0-9_.-]*\\.(java|kt|xml|gradle|kts|md|toml)")&&!path.contains("..")&&
            !path.toLowerCase(Locale.ROOT).matches(".*(secret|credential|keystore|google-services|private_key|password).*");
    }
    static ArrayList<String> files(File project)throws IOException{
        ArrayList<String> result=new ArrayList<>();
        if(!project.getCanonicalFile().equals(project.getAbsoluteFile()))throw new IOException("Недопустимый проект");
        Files.walkFileTree(project.toPath(),new SimpleFileVisitor<Path>(){
            public FileVisitResult preVisitDirectory(Path p,BasicFileAttributes a){
                if(!p.equals(project.toPath())&&(p.getFileName().toString().matches("[.].*|build|bin|out|node_modules")||p.getNameCount()-project.toPath().getNameCount()>32))
                    return FileVisitResult.SKIP_SUBTREE;
                return FileVisitResult.CONTINUE;
            }
            public FileVisitResult visitFile(Path p,BasicFileAttributes a)throws IOException{
                String name=project.toPath().relativize(p).toString();
                if(a.isRegularFile()&&a.size()<=131072&&allowed(name))result.add(name);
                if(result.size()>5000)throw new IOException("Более 5000 исходников");
                return FileVisitResult.CONTINUE;
            }
        });
        Collections.sort(result);return result;
    }
    static String report(File files,File project)throws IOException{
        File f=new File(files,"last-build-"+project.getName()+".txt");
        if(!Files.isRegularFile(f.toPath(),LinkOption.NOFOLLOW_LINKS)||f.length()>4194304)throw new IOException("Нет доступного журнала. Сначала выполните сборку.");
        String body=new String(Files.readAllBytes(f.toPath()),"UTF-8");
        return cleanReport(files,body);
    }
    static String cleanReport(File files,String body){
        if(body.length()>12000)body=body.substring(0,3000)+"\n…\n"+body.substring(body.length()-9000);
        StringBuilder clean=new StringBuilder();
        for(String line:body.split("\n")){
            if(SECRET.matcher(line).find()||line.contains("://")||line.contains("-----"))continue;
            clean.append(line.replace(files.getAbsolutePath(),"<Dragon>").replaceAll("/(?:storage|sdcard|data)/\\S+", "<путь>")).append('\n');
        }
        return clean.toString();
    }
    static final class Source {
        final File file;
        final String before,stamp;
        String after;
        Source(File root,String name)throws IOException{
            if(!allowed(name))throw new IOException("Недопустимый путь");
            file=validateFile(root,new File(root,name));
            if(file.length()>131072)throw new IOException("Лимит файла 128 КиБ");
            byte[] bytes=readSafe(file);
            stamp=hash(bytes);before=decodeUtf8(bytes,startsWithBom(bytes));after=before;
            if(before.indexOf(0)>=0)throw new IOException("Нужен текст UTF-8");
        }
    }
    final File root;
    final LinkedHashMap<String,Source> sources=new LinkedHashMap<>();
    DragonChanges(File project,Collection<String> paths)throws IOException{
        root=project;
        if(paths.size()>8)throw new IOException("Выберите до 8 файлов");
        for(String path:paths)sources.put(path,new Source(project,path));
    }
    Source get(String name)throws IOException{
        Source src=sources.get(name);
        if(src==null)throw new IOException("Файл не был выбран");
        return src;
    }
    void replace(String path,String match,String replacement)throws IOException{
        Source s=get(path);
        String old=s.after;
        int at=old.indexOf(match);
        if(match.isEmpty()||at<0||old.indexOf(match,at+1)>=0)throw new IOException("Нужен единственный точный фрагмент в "+path);
        set(path,old.substring(0,at)+replacement+old.substring(at+match.length()));
    }
    void set(String path,String text)throws IOException{
        if(text.trim().isEmpty()||text.indexOf(0)>=0||text.getBytes("UTF-8").length>131072)throw new IOException("Недопустимый результат для "+path);
        get(path).after=text;
    }
    String diff(){
        StringBuilder out=new StringBuilder();
        for(Map.Entry<String,Source> e:sources.entrySet()){
            Source s=e.getValue();
            if(!s.before.equals(s.after))out.append(e.getKey()).append("\n").append(DragonFormat.compare(s.before,s.after)).append("\n");
        }
        return out.toString();
    }
    synchronized File apply(File files)throws IOException{
        if(diff().isEmpty())throw new IOException("Изменений нет");
        for(Source s:sources.values())if(!hash(readSafe(validateFile(root,s.file))).equals(s.stamp))throw new IOException("Файл изменился. Повторите сравнение.");
        File backup=DragonCheckpoint.create(files,root);
        Map<Source,String> written=new LinkedHashMap<>();
        try{
            for(Source s:sources.values())if(!s.before.equals(s.after))
                written.put(s,commitDraft(root,s.file,s.after,s.stamp,false));
        }catch(IOException failure){
            boolean ok=true;
            for(Map.Entry<Source,String> e:written.entrySet()){
                Source s=e.getKey();
                try{commitDraft(root,s.file,s.before,e.getValue(),false);}catch(IOException ex){ok=false;}
            }
            throw new IOException((ok?"Правки отменены. ":"Частичный откат. ")+"Копия "+backup.getName(),failure);
        }
        return backup;
    }
}
