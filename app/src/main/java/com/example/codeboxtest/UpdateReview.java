package com.example.codeboxtest;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.nio.file.*;
final class UpdateReview {
    private final Map<File,String> before = new LinkedHashMap<>();
    private final Map<File,String> after=new LinkedHashMap<>();
    File backup;
    boolean changed(File old, File incoming) throws IOException {
        String original = DragonPatch.hash(old);
        before.put(old,original);
        String next=DragonPatch.hash(incoming);
        if(original.equals(next))return false;
        after.put(old,next);return true;
    }
    void verify() throws IOException {
        for(Map.Entry<File,String> item : before.entrySet()){
            File file=item.getKey();
            if(!file.getCanonicalFile().equals(file.getAbsoluteFile()) ||
               !item.getValue().equals(DragonPatch.hash(file)))
                throw new IOException("Проект изменился после сравнения. Повторите проверку ZIP. Файл "+file.getName());
        }
    }
    private void guard(File root, File f)throws IOException{
        if(!f.toPath().startsWith(root.toPath())||!f.getCanonicalFile().equals(f)||
           !after.get(f).equals(DragonPatch.hash(f)))
            throw new IOException("Файл изменился, откат остановлен: "+f.getName());
    }
    String undo(File root)throws IOException{
        if(backup==null||!backup.isFile())throw new IOException("Нет контрольной точки");
        Map<File,Path> staged=new LinkedHashMap<>();
        Map<File,Path> displaced=new LinkedHashMap<>();
        try(ZipFile z=new ZipFile(backup)){
            for(File f:after.keySet()){
                guard(root,f);
                if(before.get(f).equals("-"))continue;
                ZipEntry e=z.getEntry(root.toPath().relativize(f.toPath()).toString());
                if(e==null)throw new IOException("Нет исходного файла в копии");
                Path tmp=Files.createTempFile(f.getParentFile().toPath(),".restore-", ".tmp");
                staged.put(f,tmp);
                try(InputStream in=z.getInputStream(e)){Files.copy(in,tmp,StandardCopyOption.REPLACE_EXISTING);}
                if(!before.get(f).equals(DragonPatch.hash(tmp.toFile())))throw new IOException("Копия не совпадает с исходником");
            }
            try{
                for(File f:after.keySet()){
                    guard(root,f);
                    Path tmp=f.toPath().resolveSibling(".undo-"+UUID.randomUUID());
                    Files.move(f.toPath(),tmp,StandardCopyOption.ATOMIC_MOVE);
                    displaced.put(f,tmp);
                    if(staged.containsKey(f))Files.move(staged.get(f),f.toPath(),StandardCopyOption.ATOMIC_MOVE);
                }
            }catch(IOException failure){
                for(Map.Entry<File,Path> row:displaced.entrySet())
                    try{Files.move(row.getValue(),row.getKey().toPath(),StandardCopyOption.REPLACE_EXISTING);}
                    catch(IOException err){failure.addSuppressed(err);}
                throw new IOException("Откат не завершён. Проверьте копию "+backup.getName(),failure);
            }
            for(Path tmp:displaced.values())Files.deleteIfExists(tmp);
            return "Отменены изменения файлов: "+after.size()+". Копия "+backup.getName();
        }finally{for(Path tmp:staged.values())Files.deleteIfExists(tmp);}
    }
}
