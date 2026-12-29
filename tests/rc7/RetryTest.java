package com.example.codeboxtest;
import java.nio.file.*;
import java.util.*;
public class RetryTest {
    public static void main(String[] args)throws Exception {
        Path dir=Files.createTempDirectory("retry");
        for(boolean bundle:new boolean[]{false,true}){
            DragonResume q=new DragonResume(dir.toFile());
            List<String> p=Arrays.asList("A","B","C","D");
            q.save(p,bundle);
            q.advance(p,0,bundle,false,false);
            q.advance(p,1,bundle,true,false);
            q.advance(p,2,bundle,false,true);
            q=new DragonResume(dir.toFile());
            assert q.pending(bundle).equals(Arrays.asList("C","D","A"));
            assert q.pending(!bundle).isEmpty();
            p=q.pending(bundle);
            q.advance(p,0,bundle,false,false);
            q.advance(p,1,bundle,true,false);
            q.advance(p,2,bundle,false,false);
            p=q.pending(bundle);
            assert p.equals(Arrays.asList("C","A"));
            q.advance(p,0,bundle,true,false);
            q.advance(p,1,bundle,true,false);
            assert q.pending(bundle).isEmpty();
        }
        Files.delete(dir);
        System.out.println("Retry APK/AAB PASS");
    }
}
