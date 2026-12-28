package com.example.codeboxtest;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.nio.charset.StandardCharsets;

final class DragonResume {
    private final File root;
    private File path(boolean bundle){return new File(root,bundle?"dragon-queue-aab.txt":"dragon-queue-apk.txt");}
    DragonResume(File root) {this.root=root;}

    void save(List<String> projects,boolean bundle) throws IOException {
        File file=path(bundle);
        if(projects.isEmpty()) {Files.deleteIfExists(file.toPath());return;}
        List<String> rows=new ArrayList<>(DragonWorkPolicy.plan(projects.get(0),projects));
        rows.add(0,bundle?"AAB":"APK");
        Path tmp=Files.createTempFile(file.getParentFile().toPath(),"queue-",".tmp");
        try {
            Files.write(tmp,rows,StandardCharsets.UTF_8);
            Files.move(tmp,file.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally {Files.deleteIfExists(tmp);}
    }

    List<String> pending(boolean bundle) throws IOException {
        File file=path(bundle);
        if(!file.isFile() || file.length()>4096 || Files.isSymbolicLink(file.toPath())) return Collections.emptyList();
        List<String> rows=Files.readAllLines(file.toPath(),StandardCharsets.UTF_8);
        if(rows.size()<2 || !rows.remove(0).equals(bundle?"AAB":"APK")) return Collections.emptyList();
        return DragonWorkPolicy.plan(rows.get(0),rows);
    }
}
