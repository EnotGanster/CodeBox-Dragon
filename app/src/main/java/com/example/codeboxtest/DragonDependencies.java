package com.example.codeboxtest;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;

/** Explicit coordinates only. Nothing from a project is executed or uploaded. */
final class DragonDependencies {
    interface Source { InputStream open(URL url) throws IOException; }
    static final String LOCK="dragon-dependencies.lock";
    private static final long LIMIT=250L*1024*1024;
    private static final class Item {
        final URL url;
        final File file;
        final String hash;
        Item(URL url,File file,String hash) {this.url=url;this.file=file;this.hash=hash;}
        boolean valid() throws IOException {
            return file.isFile() && file.length()<=LIMIT && hash.equals(DragonPatch.hash(file));
        }
    }
    private final List<Item> items=new ArrayList<>();

    DragonDependencies(File project,File files) throws IOException {
        File lock;
        try {
            DragonMaven maven=new DragonMaven(project,files);
            if(maven.pending()) throw new IOException("Загрузите зависимости через панель сборки");
            lock=maven.lock;
        } catch(IOException e) {throw e;} catch(Exception e) {throw new IOException(e);}
        if(!lock.exists()) return;
        if(!lock.isFile() || Files.isSymbolicLink(lock.toPath()) || lock.length()>65536)
            throw new IOException("Недопустимый "+LOCK);
        Set<String> modules=new HashSet<>(), hashes=new HashSet<>();
        File cache=new File(files,"dragon-dependencies");
        int line=0;
        for(String row:Files.readAllLines(lock.toPath(),java.nio.charset.StandardCharsets.UTF_8)) {
            line++;
            row=row.trim();
            if(row.isEmpty() || row.startsWith("#")) continue;
            String[] fields=row.split("\\s+");
            if(fields.length!=4 || !fields[0].matches("google|central") ||
                    !fields[1].matches("[A-Za-z0-9_]+(?:[.][A-Za-z0-9_]+)*:[A-Za-z0-9_][A-Za-z0-9_.-]*:[0-9][A-Za-z0-9_.-]*") ||
                    fields[1].length()>200 || !fields[2].matches("aar|jar") ||
                    !fields[3].matches("[0-9a-f]{64}") || items.size()>=64)
                throw new IOException(LOCK+" строка "+line);
            String[] c=fields[1].split(":");
            if(!modules.add(c[0]+":"+c[1]) || !hashes.add(fields[3]))
                throw new IOException("Повтор зависимости "+fields[1]);
            String base=fields[0].equals("google")?"https://dl.google.com/dl/android/maven2/":
                    "https://repo.maven.apache.org/maven2/";
            String path=c[0].replace('.','/')+"/"+c[1]+"/"+c[2]+"/"+c[1]+"-"+c[2]+"."+fields[2];
            File file=new File(new File(cache,fields[3]+"-"+fields[2]),"library."+fields[2]);
            items.add(new Item(new URL(base+path),file,fields[3]));
        }
    }

    List<String> missing() throws IOException {
        List<String> requests=new ArrayList<>();
        for(Item item:items) if(!item.valid()) requests.add(item.url.toString());
        return requests;
    }

    static InputStream connect(URL url) throws IOException {
        HttpsURLConnection conn=(HttpsURLConnection)url.openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(30000);
        conn.setUseCaches(false);
        try {
            int code=conn.getResponseCode();
            if(code!=200 || conn.getContentLengthLong()>LIMIT)
                throw new IOException("Репозиторий "+url.getHost()+", HTTP "+code+", проверьте размер и версию");
            return new FilterInputStream(conn.getInputStream()) {
                @Override public void close() throws IOException {
                    try {super.close();} finally {conn.disconnect();}
                }
            };
        } catch(IOException e) {conn.disconnect();throw e;}
    }

    void download(Source source,List<String> allowed) throws IOException {
        long total=0;
        byte[] buffer=new byte[65536];
        for(Item item:items) {
            if(item.valid()) {
                total+=item.file.length();
                if(total>LIMIT) throw new IOException("Лимит зависимостей 250 МиБ");
                continue;
            }
            if(!allowed.contains(item.url.toString())) throw new IOException("Запрос не подтверждён");
            Path dir=item.file.getParentFile().toPath();
            Files.createDirectories(dir);
            Path tmp=Files.createTempFile(dir,"download-",".part");
            try {
                try(InputStream in=source.open(item.url);OutputStream out=Files.newOutputStream(tmp)) {
                    int n;
                    while((n=in.read(buffer))!=-1) {
                        if((total+=n)>LIMIT) throw new IOException("Лимит зависимостей 250 МиБ");
                        out.write(buffer,0,n);
                    }
                }
                if(!item.hash.equals(DragonPatch.hash(tmp.toFile())))
                    throw new IOException("SHA-256 не совпадает: "+item.url);
                Files.move(tmp,item.file.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            } finally {Files.deleteIfExists(tmp);}
        }
    }

    void attach(DragonInputs inputs,StringBuilder log) throws IOException {
        long total=0;
        for(Item item:items) {
            if(!item.valid()) throw new IOException("Нет проверенной копии "+item.url);
            if((total+=item.file.length())>LIMIT) throw new IOException("Лимит зависимостей 250 МиБ");
            inputs.inspect(item.file.getParentFile(),false);
        }
        if(!items.isEmpty()) log.append("Проверено зависимостей: ").append(items.size()).append('\n');
    }
}
