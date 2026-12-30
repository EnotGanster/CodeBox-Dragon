package com.example.codeboxtest;
import java.io.*;
import java.nio.file.*;
import java.util.*;
public final class Unified29Test {
    interface Check{void run()throws Exception;}
    static void reject(Check op)throws Exception{
        try{op.run();throw new AssertionError("accepted");}catch(IOException expected){}
    }
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("dragon29");
        File files=root.toFile();
        File p=root.resolve("projects/Demo").toFile();
        Path src=p.toPath().resolve("app/src/Main.java");
        Files.createDirectories(src.getParent());
        Files.writeString(src,"class Main{}");
        DragonMaintenance.Index before=new DragonMaintenance.Index(p);
        File archive=DragonMaintenance.backup(files,p);
        assert archive!=null;
        assert DragonMaintenance.backup(files,p)==null;
        DragonMaintenance.verify(archive,before);
        File copy=DragonProjectRecovery.restore(archive,p.getParentFile(),"Copy").project;
        assert before.id().equals(new DragonMaintenance.Index(copy).id());
        reject(()->DragonProjectRecovery.restore(archive,p.getParentFile(),"Copy"));
        Files.write(archive.toPath(),new byte[]{1,2,3});
        reject(()->DragonMaintenance.verify(archive,before));
        assert DragonMaintenance.backup(files,p)!=null;
        for(int i=0;i<6;i++){
            Files.writeString(src,"class Main"+i+"{}");
            File next=DragonMaintenance.backup(files,p);
            assert next!=null;DragonMaintenance.verify(next,new DragonMaintenance.Index(p));
        }
        assert root.resolve("dragon-recovery/backups").toFile().listFiles(f->f.getName().endsWith(".zip")).length==3;
        assert !before.id().equals(new DragonMaintenance.Index(p).id());
        Files.createSymbolicLink(p.toPath().resolve("symlink"),src);
        reject(()->DragonMaintenance.backup(files,p));
        File cache=root.resolve("cache").toFile();
        Path parent=cache.toPath().resolve("dragon-stage-v1");
        for(String name:new String[]{"Demo","Other","Link"}){
            Path child=parent.resolve(name).resolve(".dex/classes.dex");
            Files.createDirectories(child.getParent());Files.write(child,new byte[2048]);
        }
        Files.createSymbolicLink(parent.resolve("Link/secret"),src);
        assert DragonMaintenance.cache(cache,"Demo",0,true)==0;
        assert DragonMaintenance.cache(cache,"Demo",Long.MAX_VALUE,false)==2048;
        assert DragonMaintenance.cache(cache,"Demo",Long.MAX_VALUE,true)==2048;
        assert !Files.exists(parent.resolve("Other"))&&Files.exists(src)&&Files.exists(parent.resolve("Demo/.dex/classes.dex"));
        assert DragonRescue.target(files,p,src.toFile()).getParentFile().getName().equals("Demo");
        DragonRemote.Batch batch=new DragonRemote.Batch(p,"base","app/src/Main.java");
        batch.verify();
        reject(()->new DragonRemote.Batch(p,"base","app/src/Main.java\napp/src/Main.java"));
        Files.writeString(src,"new content");reject(batch::verify);
        DragonRemote.tag("v2.9.0-rc1");
        reject(()->DragonRemote.tag("bad tag"));
        reject(()->DragonRemote.checkBranch("../bad"));
        reject(()->DragonRemote.artifactUrl("http://a.blob.core.windows.net/x"));
        reject(()->DragonRemote.artifactUrl("https://a.blob.core.windows.net.other.example/x"));
        reject(()->DragonRemote.artifactUrl("https://fake@a.blob.core.windows.net/x"));
        assert DragonRemote.artifactUrl("https://a.blob.core.windows.net/x").getHost().startsWith("a.");
        assert DragonRemote.source("app/src/Main.java").length()>0;
        reject(()->DragonRemote.source("key.jks"));
        for(int cpu=1;cpu<=24;cpu++)for(int heat=-1;heat<7;heat++)for(int ram=32;ram<=2048;ram+=32){
            int n=DragonWorkPolicy.workers(cpu,1024,ram,false,heat,false);
            assert n>=1&&n<=Math.min(4,cpu);
            if(heat>=2||ram<384)assert n==1;
        }
        System.out.println("PASS 2.9 backups, ZIP restore, cache protection, paths, GitHub validation and 12288 resource configurations");
    }
}
