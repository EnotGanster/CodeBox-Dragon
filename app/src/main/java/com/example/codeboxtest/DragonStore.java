package com.example.codeboxtest;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

final class DragonStore {
    private static final String NAME="[A-Za-z][A-Za-z0-9_]{0,49}";
    private static final String DELETED="[0-9]{13}-[a-f0-9-]{36}-"+NAME;
    private static final String LOG="[0-9]{13}-[a-f0-9-]{36}[.]txt";
    static File dir(File base,String name)throws IOException{
        File d=new File(base,name);
        if(!d.getCanonicalFile().equals(d.getAbsoluteFile())||Files.isSymbolicLink(d.toPath()))
            throw new IOException("Небезопасный каталог");
        if(!d.isDirectory()&&!d.mkdirs()&&!d.isDirectory())throw new IOException("Каталог недоступен");
        return d;
    }
    private static File[] sorted(File directory,String pattern,boolean folders)throws IOException{
        File[] entries=directory.listFiles(f->f.getName().matches(pattern)&&
            (folders?Files.isDirectory(f.toPath(),NOFOLLOW_LINKS):Files.isRegularFile(f.toPath(),NOFOLLOW_LINKS)));
        if(entries==null)throw new IOException("Не удалось получить список");
        Arrays.sort(entries,(a,b)->b.getName().compareTo(a.getName()));
        return entries;
    }
    static File[] trash(File root)throws IOException{return sorted(dir(root,"dragon-trash"),DELETED,true);}
    static synchronized File move(File root,File source,boolean restore)throws IOException{
        File projects=dir(root,"projects"),trash=dir(root,"dragon-trash");
        String s=source.getName();
        if(!s.matches(restore?DELETED:NAME)||!source.getParentFile().equals(restore?trash:projects)
            ||!Files.isDirectory(source.toPath(),NOFOLLOW_LINKS))throw new IOException("Недопустимое имя или путь");
        File dest=new File(restore?projects:trash,restore?s.substring(51):System.currentTimeMillis()+"-"+UUID.randomUUID()+"-"+s);
        if(Files.exists(dest.toPath(),NOFOLLOW_LINKS))throw new IOException("Имя уже занято. Существующий проект сохранён.");
        Files.move(source.toPath(),dest.toPath());
        return dest;
    }
    static File[] history(File root,String name)throws IOException{
        if(!name.matches(NAME))throw new IOException("Проверьте имя проекта");
        return sorted(dir(dir(root,"dragon-runs"),name),LOG,false);
    }
    static synchronized void record(File root,String project,boolean bundle,boolean ok,long duration,long size,String report)throws IOException{
        if(!project.matches(NAME))throw new IOException("Имя проекта");
        File d=dir(dir(root,"dragon-runs"),project);
        String header=(bundle?"AAB":"APK")+" · "+(ok?"Успех":"Ошибка")+" · "+duration+" мс · "+size+" Б";
        Path tmp=Files.createTempFile(d.toPath(),"run-",".tmp");
        try{
            if(report.length()>65536)report=report.substring(0,32768)+"\n… фрагмент пропущен …\n"+report.substring(report.length()-32768);
            Files.write(tmp,(header+"\n"+report).getBytes("UTF-8"));
            Files.move(tmp,d.toPath().resolve(System.currentTimeMillis()+"-"+UUID.randomUUID()+".txt"),StandardCopyOption.ATOMIC_MOVE);
        }finally{Files.deleteIfExists(tmp);}
        File[] all=history(root,project);
        for(int i=20;i<all.length;i++)Files.deleteIfExists(all[i].toPath());
    }
    static void snapshot(File project,File file)throws IOException{
        File projects=project.getParentFile();
        if(projects==null||!"projects".equals(projects.getName())||!project.getName().matches(NAME))return;
        DragonFileHistory store=new DragonFileHistory(project,new File(projects.getParentFile(),"dragon-recovery/automatic"));
        String path=project.toPath().relativize(file.toPath()).toString();
        store.snapshotBeforeEdit(path);
        store.trim(path,20);
    }
}
