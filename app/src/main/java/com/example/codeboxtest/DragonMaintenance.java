package com.example.codeboxtest;

import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.security.*;
import java.util.zip.*;

final class DragonMaintenance {
    static final long DAY=86400000L;
    static final String NAME="[A-Za-z][A-Za-z0-9_]{0,49}";
    static final class Index extends SimpleFileVisitor<Path>{
        final Path root;
        final TreeMap<String,String> files=new TreeMap<>();
        long bytes;
        Index(File project)throws IOException{
            root=project.toPath();
            if(!project.getCanonicalFile().equals(project.getAbsoluteFile())||!project.isDirectory())throw new IOException("Путь проекта");
            Files.walkFileTree(root,this);
        }
        public FileVisitResult preVisitDirectory(Path p,BasicFileAttributes a)throws IOException{
            if(p.getNameCount()-root.getNameCount()>40)throw new IOException("Слишком много уровней");
            return FileVisitResult.CONTINUE;
        }
        public FileVisitResult visitFile(Path p,BasicFileAttributes a)throws IOException{
            if(!a.isRegularFile()||files.size()>=20000||Thread.currentThread().isInterrupted())
                throw new IOException("Проверка прервана или недопустимый файл");
            String name=root.relativize(p).toString();
            files.put(name,DragonPatch.hash(p.toFile()));bytes+=a.size();
            return FileVisitResult.CONTINUE;
        }
        String id()throws IOException{
            try{
                MessageDigest md=MessageDigest.getInstance("SHA-256");
                for(Map.Entry<String,String> e:files.entrySet()){
                    md.update(e.getKey().getBytes("UTF-8"));md.update((byte)0);md.update(e.getValue().getBytes("UTF-8"));
                }
                return hex(md.digest());
            }catch(NoSuchAlgorithmException ex){throw new IOException(ex);}
        }
    }
    static String hex(byte[] bytes){
        StringBuilder s=new StringBuilder();
        for(byte b:bytes)s.append(Integer.toHexString((b&255)+256).substring(1));
        return s.toString();
    }
    static void verify(File zip,Index index)throws IOException{
        int count=0;
        try(ZipFile z=new ZipFile(zip)){
            byte[] buf=new byte[65536];
            Enumeration<? extends ZipEntry> entries=z.entries();
            while(entries.hasMoreElements()){
                ZipEntry e=entries.nextElement();
                if(e.isDirectory())continue;
                MessageDigest digest=MessageDigest.getInstance("SHA-256");
                try(InputStream in=z.getInputStream(e)){
                    int n;while((n=in.read(buf))!=-1)digest.update(buf,0,n);
                }
                if(!hex(digest.digest()).equals(index.files.get(e.getName())))throw new IOException("Изменился файл "+e.getName());
                count++;
            }
        }catch(NoSuchAlgorithmException e){throw new IOException(e);}
        if(count!=index.files.size())throw new IOException("Изменился состав проекта");
    }
    static synchronized File backup(File files,File project)throws IOException{
        String name=project.getName();
        if(!name.matches(NAME)||!new File(files,"projects").equals(project.getParentFile()))throw new IOException("Имя проекта");
        File dir=DragonStore.dir(DragonStore.dir(files,"dragon-recovery"),"backups");
        Index index=new Index(project);
        String key=index.id(),prefix="scheduled-"+name+"-";
        File[] old=dir.listFiles(f->f.getName().matches(prefix+"[0-9]{13}-[a-f0-9]{64}[.]zip")&&Files.isRegularFile(f.toPath(),LinkOption.NOFOLLOW_LINKS));
        if(old==null)throw new IOException("Архивы недоступны");
        Arrays.sort(old,(x,y)->y.getName().compareTo(x.getName()));
        if(old.length>0&&old[0].getName().endsWith("-"+key+".zip")){
            try{verify(old[0],index);return null;}catch(IOException ignored){}
        }
        if(index.bytes+67108864L>dir.getUsableSpace())throw new IOException("Мало места для копии");
        File tmp=DragonProjectBackup.create(project,DragonStore.dir(dir,"pending"));
        File target=new File(dir,prefix+System.currentTimeMillis()+"-"+key+".zip");
        try{
            verify(tmp,index);
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            Files.move(tmp.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE);
        }finally{Files.deleteIfExists(tmp.toPath());}
        for(int i=2;i<old.length;i++)Files.deleteIfExists(old[i].toPath());
        return target;
    }
    static long cache(File cache,String current,long cutoff,boolean remove)throws IOException{
        File root=new File(cache,"dragon-stage-v1");
        if(!root.exists())return 0;
        if(!root.getCanonicalFile().equals(root.getAbsoluteFile()))throw new IOException("Путь кэша");
        File[] dirs=root.listFiles();
        if(dirs==null)throw new IOException("Кэш недоступен");
        long total=0;
        for(File d:dirs){
            if(!d.getName().matches(NAME)||d.getName().equals(current)||!Files.isDirectory(d.toPath(),LinkOption.NOFOLLOW_LINKS))continue;
            File[] files=d.listFiles();
            if(files==null)continue;
            long latest=d.lastModified(),size=0;
            boolean allowed=true;
            for(File f:files){
                if(Files.isSymbolicLink(f.toPath())){allowed=false;break;}
                latest=Math.max(latest,f.lastModified());
                if(f.isFile())size+=f.length();
                else{
                    File[] children=f.listFiles();if(children==null){allowed=false;break;}
                    for(File child:children){
                        if(!Files.isRegularFile(child.toPath(),LinkOption.NOFOLLOW_LINKS)){allowed=false;break;}
                        size+=child.length();latest=Math.max(latest,child.lastModified());
                    }
                }
            }
            if(!allowed||latest>=cutoff)continue;
            if(remove){
                for(File f:files){
                    if(Files.isDirectory(f.toPath(),LinkOption.NOFOLLOW_LINKS)){
                        File[] list=f.listFiles();
                        if(list!=null)for(File child:list)Files.deleteIfExists(child.toPath());
                    }
                    Files.deleteIfExists(f.toPath());
                }
                Files.deleteIfExists(d.toPath());
            }
            total+=size;
        }
        return total;
    }
}
