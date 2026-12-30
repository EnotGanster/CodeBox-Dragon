package com.example.codeboxtest;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public class BridgeTest {
    interface Op{void run()throws Exception;}
    static void reject(Op op)throws Exception{
        try{op.run();throw new AssertionError("unsafe operation accepted");}catch(IOException expected){}
    }
    public static void main(String[] args)throws Exception{
        Path files=Files.createTempDirectory("dragon305");
        File root=files.resolve("projects/Example").toFile();
        File src=new File(root,"app/src/main");
        assert src.mkdirs();
        File a=new File(src,"Main.java"),b=new File(src,"view.xml");
        Files.writeString(a.toPath(),"class Main { int n=1; }");
        Files.writeString(b.toPath(),"<View />");
        Files.writeString(new File(root,"password.xml").toPath(),"forbidden");
        Files.writeString(new File(root,"key.jks").toPath(),"forbidden");
        Files.createSymbolicLink(new File(src,"Alias.java").toPath(),a.toPath());
        List<String> list=DragonChanges.files(root);
        assert list.equals(Arrays.asList("app/src/main/Main.java","app/src/main/view.xml")):list;
        reject(()->new DragonChanges(root,Arrays.asList("../outside.java")));
        reject(()->new DragonChanges(root,Arrays.asList("app/src/main/Alias.java")));
        Files.delete(new File(src,"Alias.java").toPath());
        DragonChanges plan=new DragonChanges(root,list);
        String java=list.get(0);
        reject(()->plan.replace("other.kt","n","x"));
        reject(()->plan.replace(java," ","x"));
        reject(()->plan.replace(java,"missing","x"));
        reject(()->plan.set(java,""));
        reject(()->plan.set(java,"x".repeat(131073)));
        plan.replace(java,"n=1","n=2");
        plan.replace(list.get(1),"View","Button");
        Files.writeString(b.toPath(),"external");
        reject(()->plan.apply(files.toFile()));
        assert Files.readString(a.toPath()).contains("n=1");
        Files.writeString(b.toPath(),"<View />");
        File backup=plan.apply(files.toFile());
        assert Files.readString(a.toPath()).contains("n=2")&&Files.readString(b.toPath()).contains("Button");
        File restored=DragonProjectRecovery.restore(backup,root.getParentFile(),"Previous").project;
        assert Files.readString(new File(restored,java).toPath()).contains("n=1");
        reject(()->plan.apply(files.toFile()));
        Files.writeString(files.resolve("last-build-Example.txt"),"ERROR\napi_key = hiddenvalue\nAuthorization: Bearer someSecret\nhttps://example.com/foo\nFAILED");
        String report=DragonChanges.report(files.toFile(),root);
        assert !report.contains("hidden")&&!report.contains("Secret")&&!report.contains("example.com")&&report.contains("ERROR");
        assert DragonAI.url("https://example.com").getPath().equals("/dragon/chat");
        reject(()->DragonAI.url("http://example.com"));
        reject(()->DragonAI.url("https://name@example.com/"));
        reject(()->DragonAI.url("https://example.com/token"));
        System.out.println("PASS source selection, multi-file updates, conflicts, restore, redaction, HTTPS");
    }
}
