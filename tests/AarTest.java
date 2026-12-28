package com.example.codeboxtest;
import java.io.*;
import java.util.*;
import java.nio.file.*;
import java.util.zip.*;

public class AarTest {
    static File f(String path) {return new File(path).getAbsoluteFile();}
    static void run(List<String> cmd) throws Exception {
        if(new ProcessBuilder(cmd).inheritIO().start().waitFor()!=0) throw new IOException(cmd.toString());
    }
    static void bad(String path,String content,String expected) throws Exception {
        File zip=f("app/libs/bad.aar");
        try(ZipOutputStream out=new ZipOutputStream(new FileOutputStream(zip))) {
            out.putNextEntry(new ZipEntry(path));
            out.write(content.getBytes("UTF-8"));
            out.closeEntry();
        }
        try {
            StringBuilder log=new StringBuilder();
            DragonInputs inputs=new DragonInputs(f("."),f("AndroidManifest.xml"),log);
            File work=Files.createTempDirectory(f(".").toPath(),"reject").toFile();
            DragonAar aar=new DragonAar(inputs,work,log);
            aar.link(new ArrayList<>(Arrays.asList("--manifest",f("AndroidManifest.xml").getPath())),null,work,Collections.emptyList(),log);
            throw new AssertionError("Invalid AAR accepted");
        } catch(IOException e) {
            if(!e.getMessage().contains(expected)) throw e;
        } finally {Files.delete(zip.toPath());}
    }
    public static void main(String[] args) throws Exception {
        StringBuilder log=new StringBuilder();
        File work=f("work");
        Files.createDirectory(work.toPath());
        File aapt=f(args[1]);
        String manifest="<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\" package=\"example.lib\">";
        bad("../escape","bad","Путь AAR");
        bad("AndroidManifest.xml",manifest+"<uses-sdk android:minSdkVersion=\"35\"/></manifest>","minSdk");
        bad("AndroidManifest.xml",manifest+"<uses-permission android:name=\"android.permission.INTERNET\"/></manifest>","слияние");
        bad("AndroidManifest.xml",manifest+"<application><provider android:name=\".One\" android:authorities=\"same\"/><provider android:name=\".Two\" android:authorities=\"same\"/></application></manifest>","authorities");
        Files.copy(f("startup.aar").toPath(),f("app/libs/startup.aar").toPath());
        Files.copy(f("card.aar").toPath(),f("app/libs/card.aar").toPath());
        DragonInputs inputs=new DragonInputs(f("."),f("AndroidManifest.xml"),log);
        DragonAar aar=new DragonAar(inputs,work,log);
        assert inputs.jars.size()==3;
        for(String format:new String[]{"apk","proto"}) {
            File dest=f("library."+format);
            List<String> link=new ArrayList<>(Arrays.asList(aapt.getPath(),"link","-I",args[0],"--manifest",
                f("AndroidManifest.xml").getPath(),"--java",f("generated").getPath(),"-o",dest.getPath()));
            if(format.equals("proto")) link.add("--proto-format");
            aar.link(link,aapt,work,Collections.emptyList(),log);
            run(link);
            String merged=new String(Files.readAllBytes(new File(work,"AndroidManifest.xml").toPath()),"UTF-8");
            assert merged.contains("test.dragon.androidx-startup") && merged.contains("androidx.startup.InitializationProvider");
            assert !new String(Files.readAllBytes(f("AndroidManifest.xml").toPath()),"UTF-8").contains("provider");
            try(ZipFile zip=new ZipFile(dest)) {
                assert zip.getEntry(format.equals("apk")?"resources.arsc":"resources.pb")!=null;
            }
        }
        File r=f("generated/androidx/cardview/R.java");
        assert r.isFile();
        String source="class Smoke { androidx.cardview.widget.CardView card; int id=androidx.cardview.R.attr.cardViewStyle; }";
        Files.write(f("Smoke.java").toPath(),source.getBytes("UTF-8"));
        File lib=inputs.jars.get(1);
        run(Arrays.asList("javac","--release","8","-cp",args[0]+File.pathSeparator+lib,"-d","compiled","Smoke.java",r.getPath()));
        List<File> classes=new ArrayList<>();
        try(java.util.stream.Stream<Path> stream=Files.walk(f("compiled").toPath())) {
            stream.filter(p->p.toString().endsWith(".class")).forEach(p->classes.add(p.toFile()));
        }
        File output=f("carddex");
        Files.createDirectory(output.toPath());
        DragonApkBuilder.runDex(AarTest.class.getClassLoader(),Class.forName("com.android.tools.r8.D8"),
                f(args[0]),output,classes,inputs,log);
        assert new File(output,"classes.dex").length()>1000;
        Files.delete(f("app/libs/startup.aar").toPath());
        Files.delete(f("app/libs/card.aar").toPath());
        System.out.println("PASS AndroidX CardView AAR + R.java + D8 + APK/proto resources and rejection tests");
    }
}
