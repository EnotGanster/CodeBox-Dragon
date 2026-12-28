package com.example.codeboxtest;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class MavenTest {
    public static void main(String[] args) throws Exception {
        File project=new File(".").getCanonicalFile();
        File files=new File(project,"cache");
        File script=new File(project,"app/build.gradle.kts");
        byte[] old=Files.readAllBytes(script.toPath());
        String coord="androidx.startup:startup-runtime:1.1.1";
        Files.write(script.toPath(),("implementation(\""+coord+"\")\n").getBytes("UTF-8"),StandardOpenOption.APPEND);
        DragonMaven mv=new DragonMaven(project,files);
        assert mv.pending() && mv.roots.equals(Collections.singletonList(coord));
        Set<String> requested=new HashSet<>();
        DragonDependencies.Source source=url->{
            assert url.getHost().equals("dl.google.com");
            String name=new File(url.getPath()).getName();
            requested.add(name);
            return new FileInputStream(name.replace("startup-runtime-1.1.1","startup"));
        };
        mv.resolve(source);
        assert requested.size()==6;
        assert Files.readAllLines(mv.lock.toPath()).size()==3;
        DragonMaven repeat=new DragonMaven(project,files);
        repeat.resolve(url->{throw new AssertionError("offline");});
        DragonDependencies deps=new DragonDependencies(project,files);
        assert deps.missing().isEmpty();
        DragonInputs inputs=new DragonInputs(project,new File(project,"AndroidManifest.xml"),new StringBuilder());
        deps.attach(inputs,new StringBuilder());
        assert inputs.aars.size()==2 && inputs.jars.size()==2;
        Files.write(script.toPath(),"api 'androidx.annotation:annotation:1.0.0'\n".getBytes("UTF-8"),StandardOpenOption.APPEND);
        DragonMaven conflict=new DragonMaven(project,files);
        try {conflict.resolve(source);throw new AssertionError("version conflict");}
        catch(IOException e) {assert e.getMessage().contains("Конфликт версий"):e;}
        assert !conflict.lock.exists();
        Files.write(script.toPath(),old);
        Files.copy(new File("app/libs/test.jar").toPath(),new File("app/libs/copy.jar").toPath());
        try {new DragonInputs(project,new File(project,"AndroidManifest.xml"),new StringBuilder());throw new AssertionError("duplicate class");}
        catch(IOException e) {assert e.getMessage().contains("Повтор класса");}
        Files.delete(new File("app/libs/copy.jar").toPath());
        System.out.println("PASS Startup POM -> annotation + tracing, offline replay, conflicts, duplicate class");
    }
}
