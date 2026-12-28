package com.example.codeboxtest;

import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.w3c.dom.Element;

/** One monotonically increasing counter for APK and AAB with the same package name. */
final class DragonVersion {
    static final int MAX=2100000000;
    private static final String NS="http://schemas.android.com/apk/res/android";
    private final File state;
    final int code;
    private DragonVersion(File file,int version){state=file;code=version;}

    static DragonVersion prepare(File project,File files) throws Exception {
        File settings=new File(project,"dragon.properties");
        if(!settings.exists()) return new DragonVersion(null,0);
        if(!settings.isFile() || Files.isSymbolicLink(settings.toPath()) || settings.length()>65536)
            throw new IOException("Недопустимый dragon.properties");
        Properties props=new Properties();
        try(InputStream in=new FileInputStream(settings)){props.load(in);}
        String option=props.getProperty("autoVersionCode","false").trim();
        if(option.equals("false")) return new DragonVersion(null,0);
        if(!option.equals("true")) throw new IOException("autoVersionCode=true или false");
        File manifest=new File(project,"app/src/main/AndroidManifest.xml");
        if(!manifest.getCanonicalFile().equals(manifest.getAbsoluteFile())) throw new IOException("Ссылка на манифест");
        Element root=DragonManifest.parse(manifest);
        String pkg=root.getAttribute("package");
        if(!pkg.matches("[A-Za-z][A-Za-z0-9_]*(?:[.][A-Za-z][A-Za-z0-9_]*)+") || pkg.length()>220)
            throw new IOException("Некорректное имя пакета");
        if(root.hasAttributeNS(NS,"versionCodeMajor")) throw new IOException("Для versionCodeMajor отключите autoVersionCode");
        String raw=root.getAttributeNS(NS,"versionCode");
        if(raw.isEmpty())raw="0";
        if(!raw.matches("[0-9]{1,10}")) throw new IOException("Укажите числовой versionCode");
        File state=new File(new File(files,"dragon-versions"),pkg+".txt");
        long last=Long.parseLong(raw);
        if(state.exists()) {
            if(!state.isFile() || Files.isSymbolicLink(state.toPath()) || state.length()>12) throw new IOException("Повреждён счётчик версий");
            String stored=new String(Files.readAllBytes(state.toPath()),StandardCharsets.US_ASCII);
            if(!stored.matches("[0-9]{1,10}")) throw new IOException("Повреждён счётчик версий");
            last=Math.max(last,Long.parseLong(stored));
        }
        if(last>=MAX) throw new IOException("Исчерпан диапазон versionCode");
        return new DragonVersion(state,(int)last+1);
    }

    static void link(List<String> args,int code) {
        if(code>0) Collections.addAll(args,"--version-code",Integer.toString(code),"--replace-version");
    }

    void commit() throws IOException {
        if(state==null)return;
        Files.createDirectories(state.getParentFile().toPath());
        Path temp=Files.createTempFile(state.getParentFile().toPath(),"code-",".tmp");
        try {
            Files.write(temp,Integer.toString(code).getBytes(StandardCharsets.US_ASCII));
            Files.move(temp,state.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally {Files.deleteIfExists(temp);}
    }
}
