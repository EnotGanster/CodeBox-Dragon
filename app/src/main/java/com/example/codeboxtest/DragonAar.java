package com.example.codeboxtest;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import javax.xml.parsers.*;
import org.w3c.dom.*;

/** Local AARs. Never execute Gradle code or add permissions from imported libraries. */
final class DragonAar {
    private static final long LIMIT = 250L*1024*1024;
    private static final String NS = "http://schemas.android.com/apk/res/android";
    private final Set<String> packages = new TreeSet<>();
    private final List<File> resources = new ArrayList<>();
    private final List<File> assets = new ArrayList<>();
    private long bytes;
    private int count;

    DragonAar(DragonInputs inputs, File work, StringBuilder log) throws Exception {
        int i=0;
        for(File archive:inputs.aars) {
            File dir=Files.createDirectory(new File(work,"aar"+(++i)).toPath()).toFile();
            try {
                extract(archive,dir);
                String pkg=manifest(new File(dir,"AndroidManifest.xml"),inputs.min);
                if(!packages.add(pkg)) throw new IOException("Повтор пакета "+pkg);
                inputs.inspect(new File(dir,"libs"),false);
                inputs.inspect(new File(dir,"jni"),true);
                File res=new File(dir,"res");
                if(res.isDirectory()) resources.add(res);
                File data=new File(dir,"assets");
                if(data.isDirectory()) assets.add(data);
                log.append(archive.getName()).append(" → ").append(pkg).append('\n');
            } catch(Exception e) {
                throw new IOException("AAR "+archive.getName()+": "+e.getMessage(),e);
            }
        }
        log.append("AAR: ").append(i).append(", всего JAR: ").append(inputs.jars.size())
           .append(", SO: ").append(inputs.libs.size()).append('\n');
    }

    private void extract(File file,File dir) throws IOException {
        byte[] buffer=new byte[65536];
        try(ZipFile zip=new ZipFile(file)) {
            Enumeration<? extends ZipEntry> it=zip.entries();
            while(it.hasMoreElements()) {
                ZipEntry entry=it.nextElement();
                if(++count>20000) throw new IOException("Слишком много записей AAR");
                if(entry.isDirectory()) continue;
                String name=entry.getName();
                if(name.length()>512 || name.contains("\\") || name.contains(":") || name.startsWith("/"))
                    throw new IOException("Путь AAR");
                String[] parts=name.split("/",-1);
                if(parts.length>32) throw new IOException("Глубина AAR");
                for(String part:parts) if(part.equals(".") || part.equals("..") || part.isEmpty())
                    throw new IOException("Путь AAR");
                if(name.equals("classes.jar")) name="libs/main-classes.jar";
                else if(name.startsWith("libs/") && !name.matches("libs/[^/]+[.]jar"))
                    throw new IOException("Неподдерживаемый JAR "+name);
                else if(!(name.equals("AndroidManifest.xml") || name.startsWith("libs/") ||
                          name.startsWith("res/") || name.startsWith("assets/") || name.startsWith("jni/"))) {
                    if(name.endsWith(".jar") && !name.equals("lint.jar") || name.endsWith(".dex") ||
                       name.startsWith("prefab/")) throw new IOException("Неподдерживаемое содержимое "+name);
                    continue;
                }
                if(entry.getSize()<0 || entry.getSize()>LIMIT-bytes) throw new IOException("Размер AAR");
                File dest=new File(dir,name);
                Files.createDirectories(dest.getParentFile().toPath());
                CRC32 crc=new CRC32();
                long length=0;
                try(InputStream in=zip.getInputStream(entry);
                    OutputStream out=Files.newOutputStream(dest.toPath(),StandardOpenOption.CREATE_NEW)) {
                    int n;
                    while((n=in.read(buffer))!=-1) {
                        if((bytes+=n)>LIMIT || (length+=n)>entry.getSize()) throw new IOException("Размер AAR");
                        out.write(buffer,0,n);
                        crc.update(buffer,0,n);
                    }
                }
                if(entry.getCrc()!=crc.getValue() || length!=entry.getSize()) throw new IOException("CRC "+name);
            }
        }
    }

    private static String manifest(File file,int min) throws Exception {
        if(!file.isFile() || file.length()>2097152) throw new IOException("AndroidManifest.xml");
        byte[] xml=Files.readAllBytes(file.toPath());
        String raw=new String(xml,"UTF-8");
        if(raw.contains("<!DOCTYPE") || raw.indexOf(0)>=0) throw new IOException("Недопустимый XML");
        DocumentBuilderFactory factory=DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        DocumentBuilder parser=factory.newDocumentBuilder();
        parser.setEntityResolver((pub,sys)->{throw new org.xml.sax.SAXException("Внешние ссылки запрещены");});
        Element root=parser.parse(new ByteArrayInputStream(xml)).getDocumentElement();
        String pkg=root.getAttribute("package");
        if(!root.getTagName().equals("manifest") || !pkg.matches("[A-Za-z_][A-Za-z0-9_]*(?:[.][A-Za-z_][A-Za-z0-9_]*)+"))
            throw new IOException("Проверьте package");
        for(Node n=root.getFirstChild();n!=null;n=n.getNextSibling()) {
            if(!(n instanceof Element)) continue;
            Element e=(Element)n;
            if(e.getTagName().equals("uses-sdk")) {
                String sdk=e.getAttributeNS(NS,"minSdkVersion");
                if(!sdk.isEmpty() && (!sdk.matches("[0-9]{1,3}") || Integer.parseInt(sdk)>min))
                    throw new IOException("Библиотека требует minSdk "+sdk+", у проекта "+min);
                if(e.hasAttributeNS(NS,"maxSdkVersion")) throw new IOException("Требуется обработка maxSdk");
            } else if(!e.getTagName().equals("application") || e.hasAttributes() ||
                      e.getElementsByTagName("*").getLength()!=0) {
                throw new IOException("Нужно слияние манифеста для <"+e.getTagName()+">");
            }
        }
        return pkg;
    }

    void link(List<String> args,File aapt,File work,List<File> appFlats,StringBuilder log)
            throws IOException,InterruptedException {
        if(!packages.isEmpty()) Collections.addAll(args,"--extra-packages",String.join(":",packages));
        for(File data:assets) Collections.addAll(args,"-A",data.getAbsolutePath());
        if(!resources.isEmpty()) {
            args.add("--auto-add-overlay");
            int i=0;
            for(File res:resources) {
                File archive=new File(work,"resources-"+(++i)+".zip");
                DragonApkBuilder.execAapt(Arrays.asList(aapt.getAbsolutePath(),"compile","--dir",
                        res.getAbsolutePath(),"-o",archive.getAbsolutePath()),work,new File(work,"aar-"+i+".log"),log);
                Collections.addAll(args,"-R",archive.getAbsolutePath());
            }
        }
        for(File flat:appFlats) {
            if(!resources.isEmpty()) args.add("-R");
            args.add(flat.getAbsolutePath());
        }
    }
}
