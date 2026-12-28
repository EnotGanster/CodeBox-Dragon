package com.example.codeboxtest;

import java.util.*;

final class DragonWorkPolicy {
    static int workers(int cpu,long heapMiB,long availableMiB,boolean low,int thermal,boolean retry) {
        if(retry || low || thermal>=2 || availableMiB<384 || heapMiB<384) return 1;
        return Math.max(1,Math.min(cpu,(thermal>=1 || heapMiB<768 || availableMiB<1024)?2:4));
    }
    static boolean pause(long availableMiB,boolean low,int thermal) {
        return low || availableMiB<128 || thermal>=3;
    }
    static List<String> plan(String first,Collection<String> additional) {
        LinkedHashSet<String> order=new LinkedHashSet<>();
        order.add(first);
        order.addAll(additional);
        for(String name:order) if(!name.matches("[A-Za-z][A-Za-z0-9_]{0,49}"))
            throw new IllegalArgumentException("Недопустимое имя проекта");
        if(order.size()>32) throw new IllegalArgumentException("В очереди допускается до 32 проектов");
        return new ArrayList<>(order);
    }
}
