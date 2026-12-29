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
            try(FileOutputStream stream=new FileOutputStream(tmp.toFile())) {
                stream.write((String.join("\n",rows)+"\n").getBytes(StandardCharsets.UTF_8));
                stream.getFD().sync();
            }
            Files.move(tmp,file.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally {Files.deleteIfExists(tmp);}
    }


    static final class InvalidQueue extends IOException {
        InvalidQueue(){super("Повреждён список проектов");}
    }
    List<String> pending(boolean bundle) throws IOException {
        Path file=path(bundle).toPath();
        if(Files.notExists(file,LinkOption.NOFOLLOW_LINKS)) return Collections.emptyList();
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS) || Files.size(file)>4096)
            throw new InvalidQueue();
        try {
            List<String> rows=Files.readAllLines(file,StandardCharsets.UTF_8);
            if(rows.size()<2 || rows.size()>33 || !rows.remove(0).equals(bundle?"AAB":"APK"))
                throw new InvalidQueue();
            List<String> result=DragonWorkPolicy.plan(rows.get(0),rows);
            if(!rows.equals(result))throw new InvalidQueue();
            return result;
        } catch(IllegalArgumentException | java.nio.charset.CharacterCodingException ex){
            throw new InvalidQueue();
        }
    }

    private boolean continuing;

    // Called under the process-wide build lock. Never replace a changed queue.
    void begin(List<String> plan,boolean bundle,List<String> expected) throws IOException {
        List<String> current=pending(bundle);
        if(!current.equals(expected))
            throw new IOException("Очередь изменилась. Откройте её заново.");
        continuing=!current.isEmpty();
        if(plan.isEmpty() || new HashSet<>(plan).size()!=plan.size()
                || (continuing && !current.containsAll(plan))) throw new InvalidQueue();
        List<String> journal=new ArrayList<>(plan);
        if(continuing)current.removeAll(plan);
        journal.addAll(current);
        save(journal,bundle);
    }

    // Commit only after a job returns. Interrupted jobs stay first for the next launch.
    void advance(List<String> plan,int index,boolean bundle,boolean built,boolean stopped)
            throws IOException {
        if(stopped && !built)return;
        // The journal contains the untouched suffix followed by failures in attempt order.
        List<String> remaining=new ArrayList<>(pending(bundle));
        if(remaining.isEmpty() || !remaining.get(0).equals(plan.get(index)))
            throw new InvalidQueue();
        String current=remaining.remove(0);
        if(!built && (continuing || plan.size()>1)) remaining.add(current);
        save(remaining,bundle);
    }
}
