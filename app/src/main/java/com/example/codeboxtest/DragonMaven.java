package com.example.codeboxtest;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.regex.*;
import org.w3c.dom.*;

/** Resolve exact release coordinates only. Do not execute project scripts or follow POM repositories. */
final class DragonMaven {
    static final String CONFIG="dragon-maven.txt";
    private static final String GOOGLE="https://dl.google.com/dl/android/maven2/";
    private static final String CENTRAL="https://repo.maven.apache.org/maven2/";
    private static final Pattern DIRECT=Pattern.compile("(?m)^\\s*(?:implementation|api|runtimeOnly)\\s*\\(?\\s*[\"']([^\"']+)[\"']\\s*\\)?\\s*;?\\s*(?://.*)?$");
    private static final long LIMIT=250L*1024*1024;
    final List<String> roots=new ArrayList<>();
    final File lock;
    private final File cache;
    private final Map<String,String> versions=new LinkedHashMap<>();
    private long bytes;
    private final List<String> lines=new ArrayList<>();

    DragonMaven(File project,File files) throws Exception {
        cache=new File(files,"dragon-dependencies");
        File manual=new File(project,DragonDependencies.LOCK);
        if(manual.exists()) {lock=manual;return;}
        File coords=new File(project,CONFIG);
        if(coords.exists()) {
            for(String s:read(coords).split("\\r?\\n")) {
                s=s.trim();
                if(!s.isEmpty() && !s.startsWith("#")) add(s);
            }
        } else {
            for(String name:new String[]{"app/build.gradle","app/build.gradle.kts"}) {
                File gradle=new File(project,name);
                if(!gradle.exists()) continue;
                if(Files.isSymbolicLink(gradle.getParentFile().toPath())) throw new IOException("Ссылка app");
                String script=read(gradle).replaceAll("(?s)/\\*.*?\\*/","");
                for(String coord:DragonCatalog.aliases(project,script))add(coord);
                Matcher m=DIRECT.matcher(script);
                while(m.find()) add(m.group(1));
                break;
            }
        }
        byte[] key=MessageDigest.getInstance("SHA-256").digest(String.join("\n",roots).getBytes(StandardCharsets.UTF_8));
        StringBuilder id=new StringBuilder("v1-");
        for(byte b:key) id.append(Integer.toHexString((b&255)+256).substring(1));
        lock=new File(cache,id+".lock");
    }

    private static String read(File f) throws IOException {
        if(!f.isFile() || Files.isSymbolicLink(f.toPath()) || f.length()>1048576) throw new IOException(f.getName());
        return new String(Files.readAllBytes(f.toPath()),StandardCharsets.UTF_8);
    }

    private static void validate(String coord) throws IOException {
        if(coord.length()>200 || !coord.matches("[A-Za-z0-9_]+(?:[.][A-Za-z0-9_]+)*:[A-Za-z0-9_][A-Za-z0-9_.-]*:[0-9][A-Za-z0-9_.-]*")
            || coord.endsWith("-SNAPSHOT")) throw new IOException("Нужна точная версия Maven: "+coord);
    }

    private void add(String coord) throws IOException {
        validate(coord);
        if(!roots.contains(coord)) roots.add(coord);
        if(roots.size()>64) throw new IOException("Слишком много зависимостей");
    }

    boolean pending() {return !roots.isEmpty() && !lock.isFile();}

    private static List<Element> children(Element parent,String name) {
        List<Element> result=new ArrayList<>();
        if(parent!=null) for(Node n=parent.getFirstChild();n!=null;n=n.getNextSibling())
            if(n instanceof Element && (name==null || name.equals(n.getNodeName()))) result.add((Element)n);
        return result;
    }

    private static Element one(Element e,String name) {
        List<Element> found=children(e,name);
        return found.isEmpty()?null:found.get(0);
    }

    private static String value(Element e,String name) {
        Element child=one(e,name);
        return child==null?"":child.getTextContent().trim();
    }

    private File fetch(DragonDependencies.Source source,String url,long max) throws IOException {
        File tmp=File.createTempFile("maven-",".part",cache);
        long size=0;
        try(InputStream in=source.open(new URL(url));OutputStream out=new FileOutputStream(tmp)) {
            byte[] buf=new byte[65536];
            int n;
            while((n=in.read(buf))!=-1) {
                if((size+=n)>max || (bytes+=n)>LIMIT) throw new IOException("Лимит загрузки Maven");
                out.write(buf,0,n);
            }
            if(size==0) throw new IOException("Пустой ответ Maven");
            return tmp;
        } catch(IOException e) {tmp.delete();throw e;}
    }

    private void visit(String coord,DragonDependencies.Source source,int depth) throws Exception {
        validate(coord);
        String[] parts=coord.split(":");
        String module=parts[0]+":"+parts[1];
        String prev=versions.get(module);
        if(prev!=null) {
            if(!prev.equals(parts[2])) throw new IOException("Конфликт версий "+module+": "+prev+" и "+parts[2]);
            return;
        }
        if(depth>16 || versions.size()>=64) throw new IOException("Слишком много зависимостей Maven");
        versions.put(module,parts[2]);
        boolean google=parts[0].startsWith("androidx.") || parts[0].startsWith("com.android.") ||
                parts[0].startsWith("com.google.android.") || parts[0].startsWith("com.google.firebase");
        String base=(google?GOOGLE:CENTRAL)+parts[0].replace('.','/')+"/"+parts[1]+"/"+parts[2]+"/"+parts[1]+"-"+parts[2]+".";
        File pom=fetch(source,base+"pom",1048576);
        Element root;
        try {root=DragonManifest.parse(pom);} finally {pom.delete();}
        if(!root.getTagName().equals("project") || !value(root,"artifactId").equals(parts[1]))
            throw new IOException("Некорректный POM "+coord);
        if(one(root,"parent")!=null || one(root,"profiles")!=null || one(root,"distributionManagement")!=null && one(one(root,"distributionManagement"),"relocation")!=null)
            throw new IOException("Требуется ручной dragon-dependencies.lock для "+coord);
        String type=value(root,"packaging");
        if(type.isEmpty()) type="jar";
        if(!type.matches("jar|aar|pom")) throw new IOException("Формат Maven: "+type);
        Map<String,String> props=new HashMap<>();
        for(Element e:children(one(root,"properties"),null)) props.put(e.getNodeName(),e.getTextContent().trim());
        props.put("project.version",parts[2]);
        Map<String,String> managed=new HashMap<>();
        for(Element dep:children(one(one(root,"dependencyManagement"),"dependencies"),"dependency")) {
            if("import".equals(value(dep,"scope"))) throw new IOException("BOM требует ручной фиксации версий");
            managed.put(value(dep,"groupId")+":"+value(dep,"artifactId"),value(dep,"version"));
        }
        for(Element dep:children(one(root,"dependencies"),"dependency")) {
            String scope=value(dep,"scope");
            if(scope.matches("test|provided") || "true".equals(value(dep,"optional"))) continue;
            if(!scope.matches("|compile|runtime") || one(dep,"exclusions")!=null || one(dep,"classifier")!=null ||
                !value(dep,"type").matches("|jar|aar")) throw new IOException("Неподдерживаемая зависимость "+coord);
            String key=value(dep,"groupId")+":"+value(dep,"artifactId");
            String version=value(dep,"version");
            if(version.isEmpty()) version=managed.getOrDefault(key,"");
            if(version.startsWith("${") && version.endsWith("}")) version=props.getOrDefault(version.substring(2,version.length()-1),"");
            if(version.startsWith("[") && version.endsWith("]") && !version.contains(",")) version=version.substring(1,version.length()-1);
            visit(key+":"+version,source,depth+1);
        }
        if(type.equals("pom")) return;
        File tmp=fetch(source,base+type,LIMIT);
        try {
            String hash=DragonPatch.hash(tmp);
            try(java.util.zip.ZipFile zip=new java.util.zip.ZipFile(tmp)) {
                if(zip.size()==0 || (type.equals("aar") && zip.getEntry("AndroidManifest.xml")==null))
                    throw new IOException("Повреждён артефакт "+coord);
            }
            File dir=new File(cache,hash+"-"+type);
            Files.createDirectories(dir.toPath());
            Files.move(tmp.toPath(),new File(dir,"library."+type).toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            lines.add((google?"google ":"central ")+coord+" "+type+" "+hash);
        } finally {tmp.delete();}
    }

    void resolve(DragonDependencies.Source source) throws Exception {
        if(!pending()) return;
        Files.createDirectories(cache.toPath());
        versions.clear();lines.clear();bytes=0;
        for(String coord:roots) visit(coord,source,0);
        if(lines.isEmpty()) throw new IOException("Maven не нашёл библиотек");
        Path tmp=Files.createTempFile(cache.toPath(),"lock-",".part");
        try {
            Files.write(tmp,lines,StandardCharsets.UTF_8);
            Files.move(tmp,lock.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally {Files.deleteIfExists(tmp);}
    }
}
