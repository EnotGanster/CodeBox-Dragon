package com.example.codeboxtest;
import java.io.*;
import java.nio.file.*;

public final class OnlineMavenTest {
    public static void main(String[] args) throws Exception {
        File root=Files.createTempDirectory("dragon-repository").toFile();
        File lock=new File(root,DragonMaven.CONFIG);
        Files.write(lock.toPath(),"androidx.startup:startup-runtime:1.1.1".getBytes("UTF-8"));
        DragonMaven resolve=new DragonMaven(root,root);
        resolve.resolve(DragonDependencies::connect);
        if(!new DragonDependencies(root,root).missing().isEmpty()) throw new IOException("Missing libraries");
        for(String row:Files.readAllLines(resolve.lock.toPath())) System.out.println(row);
        if(Files.readAllLines(resolve.lock.toPath()).size()!=3) throw new IOException("Graph size");
        new DragonMaven(root,root).resolve(url->{throw new IOException("Network on second run");});
        System.out.println("PASS Google Maven and offline repeat");
    }
}
