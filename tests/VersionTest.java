package com.example.codeboxtest;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public class VersionTest {
    public static void main(String[] args) throws Exception {
        File root=Files.createTempDirectory(new File(".").getCanonicalFile().toPath(),"versions-").toFile();
        File dir=new File(root,"app/src/main");
        assert dir.mkdirs();
        File manifest=new File(dir,"AndroidManifest.xml");
        String xml="<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\" package=\"test.version\" android:versionCode=\"41\"><application/></manifest>";
        Files.write(manifest.toPath(),xml.getBytes("UTF-8"));
        assert DragonVersion.prepare(root,root).code==0;
        Files.write(new File(root,"dragon.properties").toPath(),"autoVersionCode=true".getBytes("UTF-8"));
        assert DragonVersion.prepare(root,root).code==42;
        DragonVersion retry=DragonVersion.prepare(root,root);
        assert retry.code==42;
        List<String> cmd=new ArrayList<>(Arrays.asList(args[1],"link","-I",args[0],"--manifest",manifest.getPath(),"-o","versions.apk"));
        DragonVersion.link(cmd,retry.code);
        assert new ProcessBuilder(cmd).inheritIO().start().waitFor()==0;
        retry.commit();
        assert DragonVersion.prepare(root,root).code==43;
        assert xml.equals(new String(Files.readAllBytes(manifest.toPath()),"UTF-8"));
        Files.write(manifest.toPath(),xml.replace("41","2100000000").getBytes("UTF-8"));
        try {DragonVersion.prepare(root,root);throw new AssertionError();}
        catch(IOException expected) {assert expected.getMessage().contains("versionCode");}
        System.out.println("PASS versionCode opt-in, failed build, commit, original manifest and overflow");
    }
}
