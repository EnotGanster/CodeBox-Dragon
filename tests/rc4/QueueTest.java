package com.example.codeboxtest;

import java.nio.file.*;
import java.util.*;
import java.io.*;

public class QueueTest {
    static int count;
    static void check(boolean condition){
        if(!condition)throw new AssertionError("check "+(count+1));
        count++;
    }
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("rc4");
        DragonResume q=new DragonResume(root.toFile());
        List<String> plan=Arrays.asList("One","Two","Three");
        for(boolean b:new boolean[]{false,true}){
            q.save(plan,b);
            q.save(Arrays.asList("Other"),!b);
            q.advance(plan,0,b,true,false);
            DragonResume next=new DragonResume(root.toFile());
            check(next.pending(b).equals(plan.subList(1,3)));
            q.advance(plan,1,b,false,true);
            check(next.pending(b).equals(plan.subList(1,3)));
            q.advance(plan,1,b,true,true);
            check(next.pending(b).equals(Arrays.asList("Three")));
            q.advance(plan,2,b,true,false);
            check(next.pending(b).isEmpty());
            check(next.pending(!b).equals(Arrays.asList("Other")));
            q.save(Collections.emptyList(),!b);
            Path file=root.resolve(b?"dragon-queue-aab.txt":"dragon-queue-apk.txt");
            String type=b?"AAB\n":"APK\n";
            for(byte[] data:new byte[][]{new byte[0],new byte[4097],{(byte)255},
                    ((b?"APK":"AAB")+"\nOne").getBytes(),(type+"../One").getBytes(),
                    (type+"One\nOne").getBytes(),type.getBytes(),
                    (type+String.join("\n",Collections.nCopies(33,"One"))).getBytes()}){
                Files.write(file,data);
                try{q.pending(b);throw new AssertionError();}catch(DragonResume.InvalidQueue expected){}
                check(Arrays.equals(Files.readAllBytes(file),data));
                q.save(Collections.emptyList(),b);
            }
            List<String> many=new ArrayList<>();
            for(int n=0;n<32;n++)many.add("Project"+n);
            q.save(many,b);
            for(int n=0;n<32;n++){
                check(new DragonResume(root.toFile()).pending(b).equals(many.subList(n,32)));
                q.advance(many,n,b,true,false);
            }
            check(q.pending(b).isEmpty());
        }
        Files.delete(root);
        System.out.println("PASS "+count+" queue checks");
    }
}
