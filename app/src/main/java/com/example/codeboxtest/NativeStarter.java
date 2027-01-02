package com.example.codeboxtest;

import java.io.*;
import java.nio.file.*;
import static java.nio.charset.StandardCharsets.UTF_8;

final class NativeStarter {
    static void add(File root)throws IOException{
        String pkg="dev.dragon.app"+root.getName().toLowerCase(java.util.Locale.ROOT);
        Path base=root.toPath(),src=base.resolve("app/src/main");
        Path gradle=base.resolve("app/build.gradle.kts");
        String script=new String(Files.readAllBytes(gradle),UTF_8)
            .replace("minSdk = 26","minSdk = 26\n        ndk { abiFilters += listOf(\"arm64-v8a\", \"armeabi-v7a\", \"x86_64\") }")
            .replace("compileSdk = 35","compileSdk = 35\n    ndkVersion = \"27.0.12077973\"\n    externalNativeBuild { cmake { path = file(\"src/main/cpp/CMakeLists.txt\"); version = \"3.22.1\" } }");
        Files.write(gradle,(script+"\ndependencies { implementation(\"androidx.activity:activity-ktx:1.9.3\") }\n").getBytes(UTF_8));
        put(base,"gradle.properties","android.useAndroidX=true\n");
        put(src,"cpp/CMakeLists.txt","cmake_minimum_required(VERSION 3.22.1)\nproject(dragon LANGUAGES CXX)\nadd_library(dragon SHARED dragon.cpp)\ntarget_compile_features(dragon PRIVATE cxx_std_17)\n");
        put(src,"cpp/dragon.cpp","#include <jni.h>\nextern \"C\" JNIEXPORT jstring JNICALL Java_dev_dragon_bridge_Native_title(JNIEnv* env, jclass) {\n    return env->NewStringUTF(\"Dragon / Kotlin + C++\");\n}\n");
        put(src,"java/dev/dragon/bridge/Native.java","package dev.dragon.bridge;\npublic final class Native {\n    static { System.loadLibrary(\"dragon\"); }\n    public static native String title();\n}\n");
        Path main=src.resolve("java/"+pkg.replace('.','/')+"/MainActivity.kt");
        Files.write(main,("package "+pkg+"\n\nimport androidx.activity.ComponentActivity\nimport android.os.Bundle\nimport dev.dragon.bridge.Native\n\nclass MainActivity : ComponentActivity() {\n    override fun onCreate(state: Bundle?) {\n        super.onCreate(state)\n        setContentView(R.layout.activity_main)\n        findViewById<android.widget.TextView>(R.id.headline).text = Native.title()\n    }\n}\n").getBytes(UTF_8));
        Path workflow=base.resolve(".github/workflows/dragon-build.yml");
        String yml=new String(Files.readAllBytes(workflow),UTF_8);
        Files.write(workflow,yml.replace("      - name: Build selected Android module","      - name: Install native tools\n        run: sdkmanager 'ndk;27.0.12077973' 'cmake;3.22.1'\n      - name: Build selected Android module").getBytes(UTF_8));
    }
    static void put(Path base,String name,String text)throws IOException{
        Path path=base.resolve(name);Files.createDirectories(path.getParent());
        Files.write(path,text.getBytes(UTF_8),StandardOpenOption.CREATE_NEW);
    }
}
