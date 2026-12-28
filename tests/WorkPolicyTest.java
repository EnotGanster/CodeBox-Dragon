package com.example.codeboxtest;
import java.util.*;

public class WorkPolicyTest {
    public static void main(String[] args) {
        assert DragonWorkPolicy.plan("Kart",Arrays.asList("Beta","Kart","App","Beta")).equals(Arrays.asList("Kart","Beta","App"));
        try {DragonWorkPolicy.plan("Kart",Collections.singletonList("../bad"));throw new AssertionError();}
        catch(IllegalArgumentException expected) {}
        assert DragonWorkPolicy.pause(2048,false,3);
        assert DragonWorkPolicy.pause(120,false,-1);
        assert DragonWorkPolicy.pause(2048,true,0);
        assert !DragonWorkPolicy.pause(1024,false,-1);
        assert DragonWorkPolicy.workers(8,1024,2048,false,0,false)==4;
        assert DragonWorkPolicy.workers(8,1024,2048,false,2,false)==1;
        assert DragonWorkPolicy.workers(8,1024,2048,false,0,true)==1;
        assert DragonWorkPolicy.workers(8,1024,500,false,0,false)==2;
        System.out.println("PASS queue order, duplicates, memory, thermal and retry policies");
    }
}
