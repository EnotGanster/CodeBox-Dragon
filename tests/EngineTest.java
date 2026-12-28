package com.example.codeboxtest;

import java.io.*;
import java.nio.file.*;
import java.util.*;

public class EngineTest {
    static File temp;
    static String key(DragonStage c, File src, File tool) throws Exception {
        c.inputs("src",src,Arrays.asList(src.listFiles()));
        return c.key("java",tool);
    }
    static void run() throws Exception {
        DragonStage c=new DragonStage(temp,"sample",new StringBuilder());
        File src=Files.createDirectory(new File(temp,"src").toPath()).toFile();
        File out=Files.createDirectory(new File(temp,"out").toPath()).toFile();
        File hit=Files.createDirectory(new File(temp,"hit").toPath()).toFile();
        File tool=File.createTempFile("tool","jar",temp);
        File java=new File(src,"X.java");
        Files.write(java.toPath(),new byte[]{1});
        String k=key(c,src,tool);
        assert !c.restore(".dex",k,hit);
        Files.write(new File(out,"classes.dex").toPath(),new byte[]{42});
        c.save(".dex",k,out);
        assert c.restore(".dex",k,hit);
        File restored=new File(hit,"classes.dex");
        assert Files.readAllBytes(restored.toPath())[0]==42;
        Files.delete(restored.toPath());
        Files.write(java.toPath(),new byte[]{2});
        assert !k.equals(key(c,src,tool));
        Files.write(java.toPath(),new byte[]{1});
        assert k.equals(key(c,src,tool));
        Files.write(tool.toPath(),new byte[]{3});
        assert !k.equals(key(c,src,tool));
        Files.write(new File(temp,"dragon-stage-v1/sample/.dex/classes.dex").toPath(),new byte[]{0});
        assert !c.restore(".dex",k,hit);
        assert hit.list().length==0;
        c.save(".dex",k,out);
        assert c.restore(".dex",k,hit);
        Files.delete(restored.toPath());
        for(int i=0;i<1000;i++) {
            byte[] pattern=new byte[]{(byte)i,(byte)(i>>>8)};
            Files.write(java.toPath(),pattern);
            String next=key(c,src,tool);
            assert !c.restore(".dex",next,hit);
            Files.write(new File(out,"classes.dex").toPath(),pattern);
            c.save(".dex",next,out);
            assert c.restore(".dex",next,hit);
            assert Arrays.equals(pattern,Files.readAllBytes(restored.toPath()));
            Files.delete(restored.toPath());
        }
        System.out.println("PASS cache rotation x1000");
        Files.delete(java.toPath());
        assert !k.equals(key(c,src,tool));
    }
    public static void main(String[] args) throws Exception {
        temp=Files.createTempDirectory("dragon-host-").toFile();
        try { run(); System.out.println("PASS EngineTest"); }
        finally { Files.walk(temp.toPath()).sorted(Comparator.reverseOrder()).forEach(p->p.toFile().delete()); }
    }
}
