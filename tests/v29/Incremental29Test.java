package com.example.codeboxtest;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.tools.ToolProvider;

public class Incremental29Test {
    public static void main(String[] args)throws Exception{
        File root=Files.createTempDirectory("inc29").toFile();
        File src=new File(root,"src");Files.createDirectory(src.toPath());
        File a=new File(src,"A.java"),b=new File(src,"B.java");
        Files.writeString(b.toPath(),"class B { int get(){return new A().get();} }");
        List<Integer> batches=new ArrayList<>();
        for(int i=0;i<3;i++){
            Files.writeString(a.toPath(),"class A { int get(){return "+i+";} "+(i==2?"int extra;":"")+" }");
            File classes=new File(root,"work"+i+"/classes");
            Files.createDirectories(classes.toPath());
            StringBuilder log=new StringBuilder();
            DragonStage stage=new DragonStage(root,"Sample",log);
            new DragonIncremental(stage,stage.key("stable"),src,Arrays.asList(a,b),classes,log,(sources,out,report)->{
                batches.add(sources.size());
                List<String> opts=new ArrayList<>(Arrays.asList("-g","-source","8","-target","8","-cp",out.toString(),"-d",out.toString()));
                for(File f:sources)opts.add(f.toString());
                if(ToolProvider.getSystemJavaCompiler().run(null,null,null,opts.toArray(new String[0]))!=0)throw new IOException();
            }).compile();
            assert new File(classes,"B.class").isFile();
        }
        assert batches.equals(Arrays.asList(2,1,1,2)):batches;
        System.out.println("PASS full, body-only, changed declarations and fallback "+batches);
    }
}
