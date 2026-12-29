package com.example.codeboxtest;
import java.io.*;
import java.nio.file.*;
import java.util.*;
public class UnifiedTest {
    interface Action {void execute() throws Exception;}
    static void rejected(Action a)throws Exception{
        try{a.execute();throw new AssertionError("expected rejection");}catch(IOException expected){}
    }
    public static void main(String[] args)throws Exception{
        String code="package example;\npublic class Example {\n public void render(){\n TextView label;\n }\n}";
        assert DragonOutline.lines(code).size()==2;
        assert DragonOutline.candidates(code,false).equals(Collections.singletonList("android.widget.TextView"));
        assert DragonOutline.insertion(code)==16;
        assert DragonOutline.candidates("import android.widget.*;\n"+code,false).isEmpty();
        File root=Files.createTempDirectory("dragon").toFile();
        File project=new File(root,"projects/Demo");
        assert project.mkdirs();
        Path f=project.toPath().resolve("Demo.java");
        Files.write(f,"one two one".getBytes("UTF-8"));
        Path other=project.toPath().resolve("Other.kt");
        Files.write(other,"one".getBytes("UTF-8"));
        Files.createSymbolicLink(project.toPath().resolve("bad.java"),f);
        List<DragonSearch.Hit> hits=DragonSearch.scan(project,"one");
        assert hits.size()==2;
        Files.delete(project.toPath().resolve("bad.java"));
        Files.write(other,"external".getBytes("UTF-8"));
        rejected(()->DragonSearch.apply(root,project,hits,"one","new"));
        assert Files.readString(f).equals("one two one");
        DragonSearch.apply(root,project,DragonSearch.scan(project,"one"),"one","new");
        assert Files.readString(f).equals("new two new");
        DragonFileHistory history=new DragonFileHistory(project,new File(root,"dragon-recovery/automatic"));
        assert new String(history.readVersion("Demo.java",history.listVersions("Demo.java").get(0).id),"UTF-8").equals("one two one");
        File moved=DragonStore.move(root,project,false);
        assert DragonStore.trash(root).length==1;
        assert project.mkdir();
        rejected(()->DragonStore.move(root,moved,true));
        assert project.delete();
        assert DragonStore.move(root,moved,true).equals(project)&&Files.exists(f);
        for(int i=0;i<25;i++)DragonStore.record(root,"Demo",i%2==0,true,i,0,"log");
        assert DragonStore.history(root,"Demo").length==20;
        rejected(()->DragonStore.history(root,"../"));
        DragonLayout layout=DragonLayout.starter();
        DragonLayout.Item item=layout.rows.get(1);
        item.width=200;item.height=40;item.ink="#FFffff";item.fill="#000000";
        assert DragonLayout.read(layout.xml()).xml().equals(layout.xml());
        item.height=5000;
        rejected(()->DragonLayout.read(layout.xml()));
        assert DragonSearch.count("aaaa","aa")==2;
        rejected(()->DragonSearch.changed("aaaa","a","X".repeat(300000)));
        System.out.println("PASS unified recovery, search, layout and logs");
    }
}
