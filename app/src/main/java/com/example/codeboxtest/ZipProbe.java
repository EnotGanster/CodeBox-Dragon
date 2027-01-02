package com.example.codeboxtest;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
final class ZipProbe {
    static void verify(File cache)throws IOException{
        File temp=Files.createTempDirectory(cache.toPath(),"zip-doctor-").toFile();
        try{
            byte[] data=new byte[32768];new Random(42).nextBytes(data);
            File archive=new File(temp,"probe.zip");
            try(ZipOutputStream zip=new ZipOutputStream(new FileOutputStream(archive))){
                zip.putNextEntry(new ZipEntry("assets/тест.bin"));zip.write(data);zip.closeEntry();
            }
            File folder=new File(temp,"out");Files.createDirectory(folder.toPath());
            try(InputStream input=new FileInputStream(archive)){
                File dir=ZipImportManager.inspect(input,folder);
                if(!Arrays.equals(data,Files.readAllBytes(new File(dir,"assets/тест.bin").toPath())))
                    throw new IOException("Результат распаковки не совпал с оригиналом");
            }
        }finally{SharedUpdate.clean(temp);}
    }
}
