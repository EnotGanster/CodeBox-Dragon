package com.example.codeboxtest;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.eclipse.jdt.core.compiler.batch.BatchCompiler;

public final class IncrementalTest {
    static File root,src,one,two,three;
    static List<Integer> runs=new ArrayList<>();
    static String key=String.join("",Collections.nCopies(64,"1"));
    static void write(File file,String body) throws IOException {
        Files.write(file.toPath(),body.getBytes("UTF-8"));
    }
    static void compile(List<File> units,File out,StringBuilder log) throws IOException {
        runs.add(units.size());
        List<String> args=new ArrayList<>(Arrays.asList("-source","8","-target","8","-g:lines,source","-proc:none","-classpath",out.getPath(),"-d",out.getPath()));
        for(File unit:units) args.add(unit.getPath());
        StringWriter errors=new StringWriter();
        PrintWriter writer=new PrintWriter(errors);
        if(!BatchCompiler.compile(args.toArray(new String[0]),writer,writer,null)) throw new IOException(errors.toString());
    }
    static File run(Integer... expected) throws Exception {
        File work=Files.createTempDirectory(root.toPath(),"pass").toFile();
        File out=new File(work,"classes");
        Files.createDirectory(out.toPath());
        StringBuilder log=new StringBuilder();
        runs.clear();
        List<File> files=Arrays.asList(one,two,three);
        new DragonIncremental(new DragonStage(root,"sample",log),key,src,files,out,log,IncrementalTest::compile).compile();
        assert runs.equals(Arrays.asList(expected)):runs+" "+log;
        File compare=new File(work,"clean");
        Files.createDirectory(compare.toPath());
        compile(files,compare,log);
        for(File unit:files) {
            String name=unit.getName().replace(".java",".class");
            assert Arrays.equals(Files.readAllBytes(new File(out,name).toPath()),Files.readAllBytes(new File(compare,name).toPath())):name;
        }
        return out;
    }
    public static void main(String[] args) throws Exception {
        root=Files.createTempDirectory(new File(".").toPath(),"cache-").toFile().getCanonicalFile();
        src=new File(root,"src");
        Files.createDirectory(src.toPath());
        one=new File(src,"One.java");two=new File(src,"Two.java");three=new File(src,"Three.java");
        write(one,"public class One { static final int C=1; int f(){return 1;} }");
        write(two,"class Two { int g(){return One.C+new One().f();} }");
        write(three,"class Three { }");
        run(3);
        write(one,"public class One { static final int C=1; int f(){return 123;} }");
        run(1);
        write(one,"public class One { static final int C=2; int f(){return 123;} }");
        run(1,3);
        write(one,"public class One { static final int C=2; int f(){return 123;} int x; }");
        run(1,3);
        write(one,"public class One { static final int C=2; int f(){return 321;} int x; }");
        write(two,"class Two { int g(){return One.C+new One().f()+2;} }");
        run(2);
        key=String.join("",Collections.nCopies(64,"2"));
        run(3);
        write(three,"class Three { int f(){ return 1; } }");
        write(new File(root,"dragon-stage-v1/sample/.jar/classes.jar"),"bad");
        run(3);
        write(one,"public class One { int f(){return 3;} }");
        try {run(1,3);throw new AssertionError("Lost dependency error");}
        catch(IOException expected) {assert expected.getMessage().contains("C cannot be resolved"):expected;}
        System.out.println("PASS ECJ incremental 1/3 and 2/3, clean equivalence, ABI, constants, corrupt cache, changed toolchain and stale callers");
    }
}
