package com.example.codeboxtest;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public class RemoteTest {
    interface Check {void run()throws Exception;}
    static void reject(Check fn)throws Exception{
        try{fn.run();throw new AssertionError("Invalid input accepted");}catch(IOException expected){}
    }
    public static void main(String[] args)throws Exception{
        new DragonRemote("user/repo","dev/issue-1","");
        assert DragonRemote.source("app/src/Main.kt").endsWith(".kt");
        assert DragonRemote.module("mobile:app").equals("mobile:app");
        assert DragonRemote.redirect("https://codeload.github.com/u/r/zip/main").getHost().equals("codeload.github.com");
        for(String bad:new String[]{"../key.java","a/.git/config.kt","a/b.p12","a/b.properties","/a.java","a/b.xml?token"} )
            reject(()->DragonRemote.source(bad));
        for(String bad:new String[]{"main?x","../main","a//b","a.lock","x#frag","a/.git"})
            reject(()->DragonRemote.checkBranch(bad));
        for(String bad:new String[]{"http://codeload.github.com/x","https://codeload.github.com@host/x","https://codeload.github.com.example/x"})
            reject(()->DragonRemote.redirect(bad));
        reject(()->DragonRemote.module("app;echo"));
        reject(()->new DragonRemote("x/y?url","main",""));
        reject(()->new DragonRemote("x/y","main","tok\r\nheader"));
        System.out.println("PASS remote path, branch, token, redirect and module checks");
        Path config=Paths.get("dragon.properties");
        StringBuilder log=new StringBuilder();
        try{
            Files.write(config,"mode=r8\nr8Keep=First,-include other".getBytes("UTF-8"));
            reject(()->new DragonInputs(new File("."),new File("AndroidManifest.xml"),log));
            Files.write(config,"mode=r8\nr8Keep=First".getBytes("UTF-8"));
            DragonInputs inputs=new DragonInputs(new File("."),new File("AndroidManifest.xml"),log);
            File dir=new File("shrink").getAbsoluteFile();assert dir.mkdir();
            DragonApkBuilder.runDex(RemoteTest.class.getClassLoader(),Class.forName("com.android.tools.r8.R8"),
                new File(args[0]),dir,Collections.singletonList(new File("First.class").getAbsoluteFile()),inputs,log);
            String dex=new String(Files.readAllBytes(new File(dir,"classes.dex").toPath()),"ISO-8859-1");
            assert dex.contains("LFirst;")&&!dex.contains("LSecond;");
            System.out.println("PASS R8 retains First, removes unused Second and rejects injected rules");
        }finally{Files.deleteIfExists(config);}
    }
}
