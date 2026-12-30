package com.example.codeboxtest;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/** One generation per project and stage. Only flat output directories are cached. */
final class DragonStage {
    private final File root;
    private final MessageDigest md;
    private final byte[] buffer = new byte[65536];
    private final StringBuilder log;
    private long start = System.nanoTime();

    DragonStage(File cache, String project, StringBuilder log) throws IOException {
        this.log = log;
        root = new File(new File(cache, "dragon-stage-v1"), project);
        md = digest();
        Runtime vm = Runtime.getRuntime();
        log.append("Java heap, МиБ (занято / лимит): ")
           .append((vm.totalMemory()-vm.freeMemory()) >> 20).append(" / ")
           .append(vm.maxMemory() >> 20).append('\n');
        if (cache.getUsableSpace() < 16L*1024*1024) throw new IOException("Свободно менее 16 МиБ");
    }

    void mark(String stage) {
        long now = System.nanoTime();
        log.append(stage).append(": ").append((now-start)/1000000).append(" мс\n");
        start = now;
    }

    private static MessageDigest digest() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }

    private static void tag(MessageDigest d, String name) {
        d.update(name.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        d.update((byte)0);
    }

    private void hash(MessageDigest d, File file, String name) throws IOException {
        if (!file.isFile() || Files.isSymbolicLink(file.toPath())) throw new IOException(name);
        tag(d, name);
        MessageDigest part = digest();
        try (InputStream in = new FileInputStream(file)) {
            int n;
            while ((n=in.read(buffer))!=-1) part.update(buffer,0,n);
        }
        d.update(part.digest());
    }

    void inputs(String group, File base, Collection<File> files) throws IOException {
        tag(md, group);
        for (File f : new TreeSet<>(files))
            hash(md, f, base.toPath().relativize(f.toPath()).toString());
    }

    String key(String version, File... tools) throws IOException {
        tag(md,version);
        for (File tool : tools) hash(md,tool,tool.getName());
        return hex(md.digest());
    }

    private static String hex(byte[] data) {
        StringBuilder s=new StringBuilder();
        for(byte b:data) s.append(Integer.toHexString((b&255)+256).substring(1));
        return s.toString();
    }

    private String checksum(File dir, String suffix, File dest) throws IOException {
        File[] list=dir.listFiles();
        if(list==null || list.length==0 || list.length>10000) throw new IOException("Состав кэша");
        Arrays.sort(list);
        MessageDigest d=digest();
        long bytes=0;
        for(File f:list) {
            if(!f.getName().endsWith(suffix) || (bytes+=f.length())>128L*1024*1024)
                throw new IOException("Лимит кэша");
            if(Files.isSymbolicLink(f.toPath()) || !f.isFile()) throw new IOException("Ссылка");
            File copy=new File(dest,f.getName());
            tag(d,copy.getName());
            MessageDigest part=digest();
            long expected=f.length(),written=0;
            try(InputStream in=Files.newInputStream(f.toPath(),LinkOption.NOFOLLOW_LINKS);
                OutputStream out=Files.newOutputStream(copy.toPath(),StandardOpenOption.CREATE_NEW)){
                int n;
                while((n=in.read(buffer))!=-1){
                    if((written+=n)>expected)throw new IOException("Изменился размер файла кэша");
                    out.write(buffer,0,n);
                    part.update(buffer,0,n);
                }
            }
            if(written!=expected)throw new IOException("Неполная копия кэша");
            d.update(part.digest());
        }
        return hex(d.digest());
    }

    private static void clear(File dir) throws IOException {
        File[] list=dir.listFiles();
        if(list!=null) for(File f:list) Files.deleteIfExists(f.toPath());
    }

    boolean restore(String suffix,String key,File dest) throws IOException {
        File stamp=new File(root,suffix+".key");
        if(!stamp.isFile() || stamp.length()!=128) return false;
        try {
            String saved=new String(Files.readAllBytes(stamp.toPath()),"UTF-8");
            if(!saved.startsWith(key)) return false;
            if(saved.equals(key+checksum(new File(root,suffix),suffix,dest))) {
                root.setLastModified(System.currentTimeMillis());
                log.append("Кэш ").append(suffix).append(": HIT\n");
                return true;
            }
        } catch(IOException ignored) { }
        clear(dest);
        log.append("Кэш ").append(suffix).append(": повторная сборка\n");
        return false;
    }

    void save(String suffix,String key,File source) {
        File dir=new File(root,suffix);
        File stamp=new File(root,suffix+".key");
        try {
            Files.createDirectories(dir.toPath());
            Files.deleteIfExists(stamp.toPath());
            clear(dir);
            String value=key+checksum(source,suffix,dir);
            Files.write(stamp.toPath(),value.getBytes("UTF-8"),StandardOpenOption.CREATE_NEW);
        } catch(IOException e) {
            log.append("Пропуск кэширования ").append(suffix).append(": ").append(e).append('\n');
            try { clear(dir); } catch(IOException ignored) { }
        }
    }
}
