package com.example.codeboxtest;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public class CycleTest {
    static void reject(String path,String replacement)throws Exception{
        try{DragonCycle.checkAuto(path,"old",replacement);throw new AssertionError();}
        catch(IOException expected){}
    }
    public static void main(String[] args)throws Exception{
        DragonCycle cycle=new DragonCycle();
        assert cycle.finish(true,false,"")!=null&&cycle.attempts==0;
        assert new DragonCycle().finish(false,true,"error")!=null;
        assert new DragonCycle().finish(false,false,"FAILED")!=null;
        cycle=new DragonCycle();
        assert cycle.finish(false,false,"error in Main.java:12\nTime 324")==null;
        assert cycle.finish(false,false,"error in Main.java:55\nTime 321")!=null;
        assert cycle.stopped&&cycle.attempts==1;
        assert cycle.finish(false,false,"error different")!=null;
        reject("settings.gradle","ok");
        reject("Main.java","token = hiddenkey");
        reject("Main.java","a".repeat(2049));
        reject("Main.java","");
        String rows="";
        for(int i=0;i<50;i++)rows=DragonCycle.append(rows,i+"\nX");
        assert rows.split("\n").length==40&&rows.startsWith("10 X");
        Path files=Files.createTempDirectory("cycle");
        Path project=Files.createDirectories(files.resolve("projects/Demo"));
        Path java=project.resolve("Main.java");
        Files.writeString(java,"class Main { int n=0; }");
        cycle=new DragonCycle();
        for(int i=0;i<2;i++){
            assert cycle.finish(false,false,"Ошибка "+(i==0?"A":"B"))==null;
            DragonChanges batch=new DragonChanges(project.toFile(),Arrays.asList("Main.java"));
            String old="n="+i,next="n="+(i+1);
            DragonCycle.checkAuto("Main.java",old,next);
            batch.replace("Main.java",old,next);
            assert batch.apply(files.toFile()).isFile();
            assert Files.readString(java).contains(next);
        }
        DragonChanges snapshot=new DragonChanges(project.toFile(),Arrays.asList("Main.java"));
        cycle.verify(snapshot,new DragonChanges(project.toFile(),Arrays.asList("Main.java")));
        Files.writeString(java,"changed outside");
        DragonCycle external=new DragonCycle();
        try{external.verify(snapshot,new DragonChanges(project.toFile(),Arrays.asList("Main.java")));throw new AssertionError();}
        catch(IOException expected){assert external.stopped;}
        assert cycle.finish(false,false,"Ошибка C")!=null&&cycle.attempts==2;
        assert !DragonChanges.cleanReport(files.toFile(),"Error\ntoken = abcdefg").contains("abcdefg");
        System.out.println("PASS cycle limit, cancel, repeated error, journal, auto edit bounds, two backups and changes");
    }
}
