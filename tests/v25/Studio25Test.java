package com.example.codeboxtest;
import java.io.*;
import java.nio.file.*;
import java.util.regex.*;
import java.util.*;

public class Studio25Test {
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("test25");
        File root=dir.toFile(),p=dir.resolve("projects/Demo").toFile();
        File app=new File(p,"app");
        assert app.mkdirs();
        String code="package example;\nclass Test {\nTextView a;\n// }\nString s=\"}\";\n}";
        String formatted=DragonFormat.indent(code);
        assert formatted.contains("    TextView");
        assert formatted.equals(DragonFormat.indent(formatted));
        assert DragonFormat.compare(code,formatted).contains("строки 3");
        try{DragonFormat.indent("class A {\n )");throw new AssertionError();}catch(DragonFormat.Issue e){assert e.line==2;}
        Path file=app.toPath().resolve("Test.java");
        Files.writeString(file,code);
        String report="1. ERROR in "+file+" (at line 3)\nTextView cannot be resolved to a type";
        Matcher m=DragonDoctor.LOCATION.matcher(report);
        assert m.find()&&m.group(2).equals("3");
        assert DragonDoctor.resolve(p,m.group(1)).equals(file.toFile());
        assert DragonDoctor.suggestion(code,report,false).equals("android.widget.TextView");
        assert DragonDoctor.suggestion("import android.widget.*;\n"+code,report,false)==null;
        try{DragonDoctor.resolve(p,"../../out.java");throw new AssertionError();}catch(IOException expected){}
        Matcher xml=DragonDoctor.LOCATION.matcher("res/layout/main.xml:31: error: invalid resource");
        assert xml.find()&&xml.group(2).equals("31");
        Path catalog=p.toPath().resolve("gradle/libs.versions.toml");
        Files.createDirectories(catalog.getParent());
        Files.writeString(catalog,"[versions]\ncore = \"1.3.0\"\n[libraries]\nmy-test = { module = \"com.acme:demo\", version.ref = \"core\" }\nother = {group='com.foo', name='main',version='2.1'}");
        Files.writeString(app.toPath().resolve("build.gradle.kts"),"implementation(libs.my.test)\napi libs.other\nimplementation(\"dev.lib:utils:1.0\")\n");
        assert new DragonMaven(p,root).roots.equals(Arrays.asList("com.acme:demo:1.3.0","com.foo:main:2.1","dev.lib:utils:1.0"));
        DragonLayout l=DragonLayout.starter();
        DragonLayout.Item row=l.rows.get(0);
        row.gravity="center";row.padding=6;row.margin=8;row.opacity=45;row.width=280;
        assert DragonLayout.read(l.xml()).xml().equals(l.xml());
        try{DragonLayout.read(l.xml().replace("6dp\" android:layout_margin","190dp\" android:layout_margin"));throw new AssertionError();}catch(IOException expected){}
        Path output=dir.resolve("build-output/Demo/Demo-signed.apk");
        Files.createDirectories(output.getParent());
        for(int i=0;i<6;i++){
            Files.writeString(output,"version-"+i);
            DragonPackages.remember(root,"Demo",output.toFile());
            Files.delete(output);Thread.sleep(3);
        }
        File[] old=DragonPackages.versions(root,"Demo");
        assert old.length==3&&Files.readString(old[0].toPath()).equals("version-5");
        try{DragonPackages.folder(root,"..");throw new AssertionError();}catch(IOException expected){}
        if(args.length>0){
            File sample=new File(args[0]);
            try(InputStream in=Files.newInputStream(Paths.get("app/src/main/assets/dragon-build.yml"))){DragonStarter.write(sample,true,in);}
            Files.writeString(sample.toPath().resolve("app/src/main/res/layout/activity_main.xml"),l.xml());
        }
        System.out.println("PASS Doctor, formatter, Gradle catalog, XML, APK retention");
    }
}
