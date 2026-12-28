package com.example.codeboxtest;

import java.io.*;
import java.nio.file.*;
import java.util.*;

final class DragonCheckpoint {
    static synchronized File create(File files,File project) throws IOException {
        File dir=new File(files,"dragon-recovery/backups");
        if(!project.getName().matches("[A-Za-z][A-Za-z0-9_]{0,49}")) throw new IOException("Имя проекта");
        String prefix="auto-"+project.getName()+"-";
        File backup=DragonProjectBackup.create(project,dir);
        File named=new File(dir,prefix+UUID.randomUUID()+".zip");
        Files.move(backup.toPath(),named.toPath(),StandardCopyOption.ATOMIC_MOVE);
        File[] list=dir.listFiles(f->f.getName().matches(prefix+"[0-9a-f-]{36}[.]zip") && f.isFile() && !Files.isSymbolicLink(f.toPath()));
        if(list!=null) {
            Arrays.sort(list,(x,y)->Long.compare(y.lastModified(),x.lastModified()));
            int keep=9;
            for(File f:list) if(!f.equals(named) && keep--<=0) f.delete();
        }
        return named;
    }
}
