package com.example.codeboxtest;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

public class StudioTest {
    static int checks;
    static void check(boolean value){
        if(!value)throw new AssertionError("Failed check "+(checks+1));
        checks++;
    }
    static String read(Path p)throws Exception{return new String(Files.readAllBytes(p),"UTF-8");}
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("studio-test");
        System.out.println(dir);
        DragonLayout l=DragonLayout.starter();
        for(int k=0;k<5;k++){
            DragonLayout.Item item=new DragonLayout.Item(k,"field_"+k,"Проверка < & > \" ' \\ @ ? 🙂",18);
            l.check(item,null);l.rows.add(item);
        }
        check(l.xml().equals(DragonLayout.read(l.xml()).xml()));
        check(DragonLayout.read(l.xml()).rows.get(2).text.equals(l.rows.get(2).text));
        try{DragonLayout.read("<RelativeLayout/>");throw new AssertionError();}catch(IOException e){checks++;}
        try{l.check(new DragonLayout.Item(0,"headline","",20),null);throw new AssertionError();}catch(IOException e){checks++;}
        check(DragonHints.matches("System.out.pr",13,false,false).get(0).equals("println"));
        check(DragonHints.matches("int count; cou",14,false,false).contains("count"));
        check(DragonHints.matches("ov",2,true,false).contains("override"));
        check(DragonHints.matches("x",1,false,false).isEmpty());
        String tpl=read(Paths.get("app/src/main/assets/dragon-watch.txt"));
        String source="package demo;\npublic class MainActivity extends android.app.Activity {\n    void render(){\n        int count=3;\n        count++;\n    }\n}\n";
        String debug=DragonWatch.change(source,"MainActivity.java",source.indexOf("count++"),"count",tpl,false);
        debug=DragonWatch.change(debug,"MainActivity.java",debug.indexOf("count++"),"count",tpl,false);
        check(DragonWatch.change(debug,"MainActivity.java",0,"",tpl,true).equals(source));
        try{DragonWatch.point("MainActivity.java","a();");throw new AssertionError();}catch(IOException e){checks++;}
        Files.write(dir.resolve("MainActivity.java"),debug.getBytes("UTF-8"));
        for(boolean kt:new boolean[]{false,true}){
            Path root=dir.resolve(kt?"KotlinSample":"JavaSample");
            try(InputStream in=Files.newInputStream(Paths.get("app/src/main/assets/dragon-build.yml"))){DragonStarter.write(root.toFile(),kt,in);}
            Path main=root.resolve("app/src/main");
            check(DragonLayout.read(read(main.resolve("res/layout/activity_main.xml"))).rows.size()==2);
            check(Files.exists(main.resolve(kt?"java/dev/dragon/appkotlinsample/MainActivity.kt":"java/dev/dragon/appjavasample/MainActivity.java")));
            File out=dir.resolve(root.getFileName()+".zip").toFile();
            DragonProjectZipExporter.export(root.toFile(),out);
            try(ZipFile zip=new ZipFile(out)){
                check(zip.getEntry("app/src/main/AndroidManifest.xml")!=null);
                if(kt)check(zip.getEntry(".github/workflows/dragon-build.yml")!=null);
            }
            if(!kt){
                DragonInputs inputs=new DragonInputs(root.toFile(),main.resolve("AndroidManifest.xml").toFile(),new StringBuilder());
                check(inputs.min==26&&inputs.compile==35&&inputs.target==35);
            }
        }
        Files.write(dir.resolve("gradle.properties"),"platform=35\nmin=26".getBytes("UTF-8"));
        String result=DragonInputs.sdkProperties(dir.toFile(),dir.resolve("app").toFile(),"compileSdk = project.property(\"platform\").toString().toInt()\nminSdkVersion findProperty('min').toInteger()");
        check(result.equals("compileSdk = 35\nminSdkVersion = 26"));
        try{DragonInputs.sdkProperties(dir.toFile(),dir.toFile(),"targetSdk = property(\"missing\")");throw new AssertionError();}catch(IOException e){checks++;}
        System.out.println("PASS "+checks);
    }
}
