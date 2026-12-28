package com.example.codeboxtest;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;

final class DragonPatch {
    static final String INDEX="dragon-patch-v1.txt";
    static String hash(File file) throws IOException {
        if(!file.exists()) return "-";
        if(!file.isFile() || Files.isSymbolicLink(file.toPath())) throw new IOException("Недопустимый файл "+file);
        try(InputStream in=new FileInputStream(file)) {
            MessageDigest d=MessageDigest.getInstance("SHA-256");
            byte[] buf=new byte[65536];
            int n;
            while((n=in.read(buf))!=-1) d.update(buf,0,n);
            StringBuilder s=new StringBuilder();
            for(byte b:d.digest()) s.append(Integer.toHexString((b&255)+256).substring(1));
            return s.toString();
        } catch(NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }

    // The importer has already checked relative paths, duplicate names and parent links.
    static void validate(File project,File stage,Set<String> paths) throws IOException {
        File index=new File(stage,INDEX);
        if(index.length()>4194304 || paths.isEmpty()) throw new IOException("Состав обновления");
        List<String> rows=Files.readAllLines(index.toPath(),java.nio.charset.StandardCharsets.UTF_8);
        if(rows.size()!=paths.size()+1 || !rows.get(0).equals(project.getName()))
            throw new IOException("Проект или состав обновления не совпадает");
        Set<String> remaining=new HashSet<>(paths);
        for(int i=1;i<rows.size();i++) {
            String[] parts=rows.get(i).split("\\t",-1);
            if(parts.length!=3 || !remaining.remove(parts[2])) throw new IOException("Строка обновления "+(i+1));
            if(!parts[0].equals(hash(new File(project,parts[2]))) ||
               !parts[1].equals(hash(new File(stage,parts[2]))))
                throw new IOException("Другая версия файла: "+parts[2]);
        }
    }
}
