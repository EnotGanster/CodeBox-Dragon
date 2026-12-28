package com.example.codeboxtest;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public class DependencyTest {
    public static void main(String[] args) throws Exception {
        File project=new File(".").getCanonicalFile();
        File lock=new File(project,DragonDependencies.LOCK);
        File cache=new File(project,"cache");
        File card=new File(project,"card.aar");
        String line="google androidx.cardview:cardview:1.0.0 aar "+DragonPatch.hash(card);
        Files.write(lock.toPath(),line.getBytes("UTF-8"));
        DragonDependencies deps=new DragonDependencies(project,cache);
        List<String> missing=deps.missing();
        assert missing.equals(Collections.singletonList("https://dl.google.com/dl/android/maven2/androidx/cardview/cardview/1.0.0/cardview-1.0.0.aar"));
        try {
            deps.download(url->new ByteArrayInputStream(new byte[50]),missing);
            throw new AssertionError("Wrong hash");
        } catch(IOException e) {assert e.getMessage().contains("SHA-256");}
        assert deps.missing().size()==1;
        deps.download(url->new FileInputStream(card),missing);
        assert deps.missing().isEmpty();
        deps.download(url->{throw new AssertionError("Unexpected second download");},Collections.emptyList());
        DragonInputs inputs=new DragonInputs(project,new File(project,"AndroidManifest.xml"),new StringBuilder());
        deps.attach(inputs,new StringBuilder());
        assert inputs.aars.size()==1;
        Files.write(inputs.aars.get(0).toPath(),new byte[]{42});
        assert deps.missing().size()==1;
        for(String bad:new String[]{line+"\n"+line,line.replace("google","other"),line.replace("1.0.0","../x")}) {
            Files.write(lock.toPath(),bad.getBytes("UTF-8"));
            try {new DragonDependencies(project,cache);throw new AssertionError("Invalid lock");}
            catch(IOException expected) { }
        }
        Files.delete(lock.toPath());
        System.out.println("PASS locked Maven dependencies, hash mismatch, offline reuse, conflicts");
    }
}
