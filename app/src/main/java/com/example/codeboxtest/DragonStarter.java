package com.example.codeboxtest;

import android.app.AlertDialog;
import android.widget.*;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

final class DragonStarter {
    static void choose(MainActivity a,ProjectManager manager){
        new AlertDialog.Builder(a).setTitle("Новый проект с XML")
            .setItems(new String[]{"Java · автономный APK","Kotlin + Java · Gradle / GitHub Actions","Kotlin + AndroidX + C++ · Gradle"},(d,i)->{
                EditText name=new EditText(a);name.setHint("MyApp");name.setSingleLine();
                AlertDialog dialog=new AlertDialog.Builder(a).setTitle(i>0?"Kotlin":"Java")
                    .setMessage("Откройте app/src/main/res/layout/activity_main.xml и выберите «Макет» в меню ⋮."+
                    (i>0?" Для Kotlin экспортируйте проект в Android Studio или загрузите в GitHub и запустите dragon-build.yml.":""))
                    .setView(name).setNegativeButton("Отмена",null).setPositiveButton("Создать",null).show();
                dialog.getButton(-1).setOnClickListener(v->{
                    try{
                        File root=manager.createEmpty(name.getText().toString().trim());
                        try(InputStream in=a.getAssets().open("dragon-build.yml")){
                            write(root,i>0,in);if(i==2)NativeStarter.add(root);
                        } catch(IOException e){manager.deleteProject(root);throw e;}
                        dialog.dismiss();a.onOpenProject(root);
                    }catch(Exception e){name.setError(e.getMessage());}
                });
            }).show();
    }
    private static void put(File dir,String name,String text)throws IOException{
        Path file=new File(dir,name).toPath();
        Files.createDirectories(file.getParent());
        Files.write(file,text.getBytes(StandardCharsets.UTF_8),StandardOpenOption.CREATE_NEW);
    }
    static void write(File root,boolean kotlin,InputStream workflow)throws IOException{
        String pkg="dev.dragon.app"+root.getName().toLowerCase(Locale.ROOT);
        String src="app/src/main/java/"+pkg.replace('.','/')+"/MainActivity.";
        put(root,"app/src/main/res/layout/activity_main.xml",DragonLayout.starter().xml());
        put(root,"app/src/main/AndroidManifest.xml","<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\""+
            (kotlin?"":" package=\""+pkg+"\" android:versionCode=\"1\" android:versionName=\"1.0\"")+
            ">\n  <application android:label=\""+root.getName()+"\" android:theme=\"@android:style/Theme.Material.Light.NoActionBar\">\n"+
            "    <activity android:name=\""+pkg+".MainActivity\" android:exported=\"true\">\n"+
            "      <intent-filter><action android:name=\"android.intent.action.MAIN\"/><category android:name=\"android.intent.category.LAUNCHER\"/></intent-filter>\n"+
            "    </activity>\n  </application>\n</manifest>\n");
        if(!kotlin){
            put(root,src+"java","package "+pkg+";\nimport android.app.Activity;\nimport android.os.Bundle;\n\npublic class MainActivity extends Activity {\n    @Override public void onCreate(Bundle state) {\n        super.onCreate(state);\n        setContentView(R.layout.activity_main);\n    }\n}\n");
            put(root,"app/build.gradle","plugins { id 'com.android.application' }\nandroid {\n    namespace '"+pkg+"'\n    compileSdk 35\n    defaultConfig {\n        minSdk 26\n        targetSdk 35\n    }\n}\n");
            return;
        }
        put(root,".dragon-kotlin","gradle\n");
        put(root,src.replace("MainActivity.","Greeting.java"),"package "+pkg+";\npublic final class Greeting { public static String title() { return \"Dragon\"; } }\n");
        put(root,"offline.sh","#!/bin/sh\nset -eu\ncd \"$(dirname \"$0\")\"\nexec gradle --offline :app:assembleDebug :app:bundleDebug\n");
        put(root,"offline.bat","@echo off\r\ncd /d \"%~dp0\"\r\ncall gradle --offline :app:assembleDebug :app:bundleDebug\r\n");
        put(root,src+"kt","package "+pkg+"\n\nimport android.app.Activity\nimport android.os.Bundle\n\nclass MainActivity : Activity() {\n    override fun onCreate(state: Bundle?) {\n        super.onCreate(state)\n        title = Greeting.title()\n        setContentView(R.layout.activity_main)\n    }\n}\n");
        put(root,"settings.gradle.kts","pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }\ndependencyResolutionManagement { repositories { google(); mavenCentral() } }\nrootProject.name = \""+root.getName()+"\"\ninclude(\":app\")\n");
        put(root,"build.gradle.kts","plugins {\n    id(\"com.android.application\") version \"8.7.3\" apply false\n    id(\"org.jetbrains.kotlin.android\") version \"2.1.20\" apply false\n}\n");
        put(root,"app/build.gradle.kts","plugins {\n    id(\"com.android.application\")\n    id(\"org.jetbrains.kotlin.android\")\n}\nandroid {\n    namespace = \""+pkg+"\"\n    compileSdk = 35\n    defaultConfig {\n        applicationId = \""+pkg+"\"\n        minSdk = 26\n        targetSdk = 35\n        versionCode = 1\n        versionName = \"1.0\"\n    }\n    compileOptions {\n        sourceCompatibility = JavaVersion.VERSION_17\n        targetCompatibility = JavaVersion.VERSION_17\n    }\n    kotlinOptions { jvmTarget = \"17\" }\n}\n");
        Path yml=root.toPath().resolve(".github/workflows/dragon-build.yml");
        Files.createDirectories(yml.getParent());Files.copy(workflow,yml);
    }
}
