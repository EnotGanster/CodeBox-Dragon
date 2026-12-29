package com.example.codeboxtest;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;
import javax.xml.parsers.*;
import org.w3c.dom.*;

final class DragonInputs {
    private static final String NS="http://schemas.android.com/apk/res/android";
    int min, target, compile;
    String mode="debug";
    String roots="";
    String rules(){
        StringBuilder keep=new StringBuilder("-dontobfuscate\n-keepattributes *\n");
        if(roots.isEmpty())return keep+"-dontshrink\n-keep,allowoptimization class ** { *; }\n";
        for(String name:roots.split(","))keep.append("-keep,allowoptimization class ").append(name).append(" { *; }\n");
        return keep.toString();
    }
    String compiler() { return mode.equals("r8")?"R8":"D8"; }
    final List<File> aars=new ArrayList<>();
    private long total;
    private final Map<String,File> owners=new HashMap<>();
    final List<File> jars=new ArrayList<>();
    final Map<String,File> libs=new TreeMap<>();

    private static int sdk(String value,int fallback) throws IOException {
        if(value.isEmpty()) return fallback;
        if(!value.matches("[1-9][0-9]{0,2}")) throw new IOException("Требуется числовой SDK: "+value);
        return Integer.parseInt(value);
    }

    private static int literal(String text,String key) throws IOException {
        Matcher m=Pattern.compile("(?m)^\\s*"+key+"(?:Version)?(?:\\s*=\\s*|\\s+|\\s*\\(\\s*)([0-9]+)\\s*\\)?\\s*;?\\s*(?://.*)?$").matcher(text);
        int result=0;
        while(m.find()) {
            int v=sdk(m.group(1),0);
            if(result!=0 && result!=v) throw new IOException("Несколько значений "+key);
            result=v;
        }
        return result;
    }

    // Resolve only direct references to numeric SDK properties, never execute build scripts.
    static String sdkProperties(File project, File module, String script) throws IOException {
        Properties values=new Properties();
        for(File dir:new File[]{project,module}){
            File file=new File(dir,"gradle.properties");
            if(!file.exists())continue;
            if(Files.isSymbolicLink(file.toPath())||!file.isFile()||file.length()>262144)
                throw new IOException("Проверьте gradle.properties");
            try(InputStream in=Files.newInputStream(file.toPath())){values.load(in);}
        }
        Pattern reference=Pattern.compile("(?m)^([ \\t]*(?:min|target|compile)Sdk(?:Version)?)[ \\t]*(?:=[ \\t]*|[ \\t]+)(?:project[.])?(?:findProperty|property)\\([ \\t]*['\"]([A-Za-z0-9_.-]+)['\"][ \\t]*\\)(?:[.]toString\\(\\))?(?:[.]toInt(?:eger)?\\(\\))?[ \\t]*;?[ \\t]*(?://.*)?$");
        Matcher match=reference.matcher(script);
        StringBuffer resolved=new StringBuffer();
        while(match.find()){
            String name=match.group(2);
            String value=values.getProperty(name,"").trim();
            if(!value.matches("[1-9][0-9]{0,2}"))throw new IOException("Укажите числовой "+name+" в gradle.properties");
            match.appendReplacement(resolved,Matcher.quoteReplacement(match.group(1)+" = "+value));
        }
        return match.appendTail(resolved).toString();
    }

    DragonInputs(File project,File manifest,StringBuilder log) throws Exception {
        File app=new File(project,"app");
        File settings=new File(project,"dragon.properties");
        if(settings.exists()) {
            if(!settings.isFile() || Files.isSymbolicLink(settings.toPath()) || settings.length()>65536)
                throw new IOException("Проверьте dragon.properties");
            Properties config=new Properties();
            try(InputStream stream=new FileInputStream(settings)) {config.load(stream);}
            mode=config.getProperty("mode","debug").trim();
            if(mode.equals("r8")){
                roots=config.getProperty("r8Keep","").trim();
                if(roots.length()>8192)throw new IOException("Слишком много правил R8");
                if(!roots.isEmpty())for(String name:roots.split(",",-1))
                    if(!name.matches("[a-zA-Z_$][a-zA-Z0-9_$.]*([.][*][*])?")||name.contains("..")||name.endsWith("."))
                        throw new IOException("r8Keep должен содержать классы или пакеты вида com.example.** через запятую");
            }
            if(!mode.matches("debug|release|r8")) throw new IOException("mode: debug, release или r8");
        }
        log.append("Режим: ").append(mode).append('\n');
        for(String name:new String[]{"build.gradle","build.gradle.kts"}) {
            File f=new File(app,name);
            if(!f.isFile()) continue;
            if(Files.isSymbolicLink(f.toPath()) || f.length()>1048576) throw new IOException(name);
            String text=new String(Files.readAllBytes(f.toPath()),"UTF-8").replaceAll("(?s)/\\*.*?\\*/","");
            text=sdkProperties(project,app,text);
            min=literal(text,"minSdk");
            target=literal(text,"targetSdk");
            compile=literal(text,"compileSdk");
            break;
        }
        if(manifest.length()>2097152) throw new IOException("Слишком большой AndroidManifest.xml");
        byte[] xml=Files.readAllBytes(manifest.toPath());
        String raw=new String(xml,"UTF-8");
        if(raw.contains("<!DOCTYPE") || raw.indexOf(0)>=0) throw new IOException("Требуется UTF-8 XML без DTD");
        DocumentBuilderFactory factory=DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        DocumentBuilder parser=factory.newDocumentBuilder();
        parser.setEntityResolver((pub,sys)->{throw new org.xml.sax.SAXException("Внешние ссылки запрещены");});
        Element root=parser.parse(new ByteArrayInputStream(xml)).getDocumentElement();
        if(!"manifest".equals(root.getTagName()) || root.getElementsByTagName("application").getLength()!=1)
            throw new IOException("Проверьте manifest и application");
        if(root.getAttribute("package").isEmpty()) throw new IOException("Укажите package в AndroidManifest.xml");
        NodeList uses=root.getElementsByTagName("uses-sdk");
        if(uses.getLength()>1) throw new IOException("Повтор uses-sdk");
        if(uses.getLength()==1) {
            Element u=(Element)uses.item(0);
            int m=sdk(u.getAttributeNS(NS,"minSdkVersion"),min);
            int t=sdk(u.getAttributeNS(NS,"targetSdkVersion"),target);
            if((min!=0 && min!=m)||(target!=0 && target!=t))
                throw new IOException("SDK в манифесте и Gradle расходятся");
            min=m;
            target=t;
        }
        if(min==0) min=26;
        if(target!=0 && target<min) throw new IOException("targetSdk ниже minSdk");
        log.append("minSdk=").append(min).append(", targetSdk=").append(target==0?"по умолчанию":target)
           .append(", compileSdk (заявлен)=").append(compile==0?"не указан":compile).append('\n');
        inspect(new File(app,"libs"),false);
        inspect(new File(app,"src/main/jniLibs"),true);
        log.append("JAR: ").append(jars.size()).append(", SO: ").append(libs.size()).append('\n');
    }

    void inspect(File folder,boolean nativeDir) throws IOException {
        if(Files.isSymbolicLink(folder.toPath())) throw new IOException("Ссылка: "+folder);
        if(!folder.exists()) return;
        File[] files=folder.listFiles();
        if(files==null || files.length>256) throw new IOException("Проверьте "+folder);
        Arrays.sort(files);

        for(File f:files) {
            if(Files.isSymbolicLink(f.toPath())) throw new IOException("Ссылка: "+f);
            if(f.getName().startsWith(".")) continue;
            if(nativeDir) {
                String abi=f.getName();
                if(!abi.matches("arm64-v8a|armeabi-v7a|x86|x86_64|riscv64")) throw new IOException("ABI: "+abi);
                File[] children=f.listFiles();
                if(children==null || children.length>512) throw new IOException(abi);
                for(File so:children) {
                    if(!so.isFile() || Files.isSymbolicLink(so.toPath()) || !so.getName().matches("lib[A-Za-z0-9_.+-]+[.]so"))
                        throw new IOException("Проверьте "+so);
                    try(DataInputStream in=new DataInputStream(new FileInputStream(so))) {
                        byte[] header=new byte[20];
                        in.readFully(header);
                        int machine=abi.equals("arm64-v8a")?183:abi.equals("armeabi-v7a")?40:abi.equals("x86")?3:abi.equals("x86_64")?62:243;
                        if(header[0]!=127 || header[1]!=69 || header[2]!=76 || header[3]!=70 ||
                           header[4]!=(abi.contains("64")?2:1) || header[5]!=1 || (header[18]&255)!=machine || header[19]!=0)
                            throw new IOException("ELF не соответствует ABI: "+so);
                    }
                    total+=so.length();
                    if(libs.put("lib/"+abi+"/"+so.getName(),so)!=null) throw new IOException("Повтор SO: "+so.getName());
                }
            } else if(f.getName().endsWith(".jar")) {
                if(!f.isFile() || !f.getName().matches("[A-Za-z0-9_.+ -]+")) throw new IOException("Имя JAR: "+f);
                try(ZipFile jar=new ZipFile(f)) {
                    Enumeration<? extends ZipEntry> it=jar.entries();
                    while(it.hasMoreElements()) {
                        ZipEntry e=it.nextElement();
                        if(e.getSize()<0 || e.getName().endsWith(".dex")) throw new IOException("Нужен JAR с CLASS: "+f);
                        String path=e.getName();
                        if(path.endsWith(".class") && !path.startsWith("META-INF/") && !path.equals("module-info.class")) {
                            if(owners.size()>=100000) throw new IOException("Слишком много классов");
                            File previous=owners.put(path,f);
                            if(previous!=null) throw new IOException("Повтор класса "+path+" в "+previous+" и "+f);
                        }
                        total+=e.getSize();
                        if(total>250L*1024*1024) throw new IOException("Распакованные JAR превышают лимит");
                    }
                }
                jars.add(f);
            } else if(f.getName().endsWith(".aar")) {
                if(!f.isFile() || aars.size()>=64) throw new IOException("Проверьте AAR: "+f);
                aars.add(f);
            }
            if(total>250L*1024*1024) throw new IOException("Превышен лимит библиотек");
        }
    }
}
