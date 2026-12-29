package com.example.codeboxtest;
import java.io.*;
import java.nio.file.*;
import java.util.*;
public class SelectionTest {
    public static void main(String[] args)throws Exception {
        Path dir=Files.createTempDirectory("selection");
        int cases=0;
        for(boolean bundle:new boolean[]{false,true}){
            DragonResume q=new DragonResume(dir.toFile());
            List<String> all=Arrays.asList("One","Two","Three","Four","Five");
            for(int mask=1;mask<32;mask++){
                List<String> run=new ArrayList<>(), deferred=new ArrayList<>();
                for(int i=0;i<5;i++) ((mask&(1<<i))!=0?run:deferred).add(all.get(i));
                for(int errors=0;errors<(1<<run.size());errors++){
                    q.save(all,bundle);
                    q.begin(run,bundle,all);
                    List<String> left=new ArrayList<>(deferred);
                    for(int i=0;i<run.size();i++){
                        boolean success=(errors&(1<<i))==0;
                        q.advance(run,i,bundle,success,false);
                        if(!success)left.add(run.get(i));
                        List<String> expected=new ArrayList<>(run.subList(i+1,run.size()));
                        expected.addAll(left);
                        assert new DragonResume(dir.toFile()).pending(bundle).equals(expected);
                    }
                    cases++;
                }
            }
            List<String> one=Collections.singletonList("Two");
            q.save(one,bundle);
            try{q.begin(all,bundle,all);throw new AssertionError();}catch(IOException expected){}
            assert q.pending(bundle).equals(one);
            q.begin(one,bundle,one);
            q.advance(one,0,bundle,false,false);
            assert q.pending(bundle).equals(one);
            q.advance(one,0,bundle,true,false);
            assert q.pending(bundle).isEmpty();
            q.begin(one,bundle,Collections.emptyList());
            q.advance(one,0,bundle,false,false);
            assert q.pending(bundle).isEmpty();
        }
        Files.delete(dir);
        System.out.println("PASS "+cases+" selection and retry scenarios plus stale and single jobs");
    }
}
