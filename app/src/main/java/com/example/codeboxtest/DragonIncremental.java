package com.example.codeboxtest;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;

/** Reuse bytecode only if the set and binary declarations of changed classes stay identical. */
final class DragonIncremental {
    interface Compiler { void run(List<File> sources,File out,StringBuilder log) throws Exception; }
    private final DragonStage cache;
    private final File archive,slot,classes;
    private final String key;
    private final List<File> sources;
    private final Map<String,File> units=new TreeMap<>();
    private final Map<String,String> hashes=new TreeMap<>();
    private final StringBuilder log;
    private final Compiler compiler;

    DragonIncremental(DragonStage cache,String key,File src,List<File> sources,
                      File classes,StringBuilder log,Compiler compiler) throws IOException {
        this.cache=cache;
        this.key=key;
        this.classes=classes;
        this.sources=sources;
        this.log=log;
        this.compiler=compiler;
        slot=new File(classes.getParentFile(),"java-cache");
        archive=new File(slot,"classes.jar");
        for(File f:sources) if(f.toPath().startsWith(src.toPath())) {
            String name=src.toPath().relativize(f.toPath()).toString();
            units.put(name,f);
            hashes.put(name,DragonPatch.hash(f));
        }
    }

    private static String owner(byte[] code) {
        final String[] name={null};
        ClassReader reader=new ClassReader(code);
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override public void visitSource(String file,String debug) {name[0]=file;}
        },ClassReader.SKIP_CODE|ClassReader.SKIP_FRAMES);
        return name[0];
    }

    private static byte[] api(byte[] code) throws java.security.NoSuchAlgorithmException {
        ClassWriter writer=new ClassWriter(0);
        new ClassReader(code).accept(writer,ClassReader.SKIP_CODE|ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);
        return java.security.MessageDigest.getInstance("SHA-256").digest(writer.toByteArray());
    }

    private static List<File> files(File dir) throws IOException {
        List<File> entries=new ArrayList<>();
        try(java.util.stream.Stream<Path> paths=Files.walk(dir.toPath())) {
            paths.filter(p->p.toString().endsWith(".class")).forEach(p->entries.add(p.toFile()));
        }
        return entries;
    }

    private boolean attempt() throws Exception {
        if(units.size()<2 || !slot.mkdirs() || !cache.restore(".jar",key,slot)) return false;
        List<File> changed=new ArrayList<>();
        Set<String> names=new HashSet<>();
        Map<String,byte[]> previous=new TreeMap<>();
        long size=0;
        try(ZipFile zip=new ZipFile(archive)) {
            ZipEntry index=zip.getEntry("index");
            if(index==null || index.getSize()>8388608) return false;
            try(DataInputStream data=new DataInputStream(zip.getInputStream(index))) {
                if(data.readInt()!=units.size()) return false;
                for(String path:units.keySet()) {
                    if(!path.equals(data.readUTF())) return false;
                    if(!hashes.get(path).equals(data.readUTF())) {
                        File f=units.get(path);
                        changed.add(f);
                        names.add(f.getName());
                    }
                }
            }
            if(changed.isEmpty() || changed.size()==units.size()) return false;
            for(File f:sources) if(names.contains(f.getName()) && !changed.contains(f)) return false;
            Set<String> represented=new HashSet<>();
            Enumeration<? extends ZipEntry> it=zip.entries();
            while(it.hasMoreElements()) {
                ZipEntry e=it.nextElement();
                String path=e.getName();
                if(path.equals("index")) continue;
                if(!path.endsWith(".class") || path.startsWith("/") || path.contains("..") || path.contains("\\")
                    || e.getSize()<0 || e.getSize()>8388608 || (size+=e.getSize())>67108864) return false;
                byte[] code=new byte[(int)e.getSize()];
                try(DataInputStream in=new DataInputStream(zip.getInputStream(e))) {in.readFully(code);}
                String source=owner(code);
                if(source==null) return false;
                if(names.contains(source)) {
                    represented.add(source);
                    previous.put(path,api(code));
                } else {
                    Path dest=classes.toPath().resolve(path);
                    Files.createDirectories(dest.getParent());
                    Files.write(dest,code,StandardOpenOption.CREATE_NEW);
                }
            }
            if(!represented.equals(names)) return false;
        }
        StringBuilder partial=new StringBuilder();
        compiler.run(changed,classes,partial);
        for(File file:files(classes)) {
            String path=classes.toPath().relativize(file.toPath()).toString();
            byte[] code=Files.readAllBytes(file.toPath());
            if(!names.contains(owner(code))) continue;
            if(!Arrays.equals(previous.remove(path),api(code))) return false;
        }
        if(!previous.isEmpty()) return false;
        log.append("ECJ: повторно скомпилировано ").append(changed.size()).append(" из ")
           .append(sources.size()).append(" файлов\n").append(partial);
        return true;
    }

    private void save() throws IOException {
        Files.createDirectories(slot.toPath());
        long size=0;
        try(ZipOutputStream zip=new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(archive)))) {
            zip.setLevel(1);
            zip.putNextEntry(new ZipEntry("index"));
            DataOutputStream data=new DataOutputStream(zip);
            data.writeInt(units.size());
            for(String path:units.keySet()) {data.writeUTF(path);data.writeUTF(hashes.get(path));}
            zip.closeEntry();
            for(File file:files(classes)) {
                if((size+=file.length())>67108864) throw new IOException("Лимит кэша CLASS");
                zip.putNextEntry(new ZipEntry(classes.toPath().relativize(file.toPath()).toString()));
                Files.copy(file.toPath(),zip);
                zip.closeEntry();
            }
        }
        cache.save(".jar",key,slot);
    }

    void compile() throws Exception {
        boolean reused=false;
        try {reused=attempt();}
        catch(Exception | LinkageError e) {log.append("Переход к полной сборке: ").append(e).append('\n');}
        if(!reused) {
            try(java.util.stream.Stream<Path> paths=Files.walk(classes.toPath())) {
                Iterator<Path> all=paths.sorted(Comparator.reverseOrder()).iterator();
                while(all.hasNext()) {
                    Path p=all.next();
                    if(!p.equals(classes.toPath())) Files.delete(p);
                }
            }
            log.append("ECJ: полная компиляция\n");
            compiler.run(sources,classes,log);
        }
        if(units.size()>=2) try {save();}
        catch(IOException e) {log.append("Пропуск кэша CLASS: ").append(e).append('\n');}
    }
}
