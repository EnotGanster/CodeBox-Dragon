package com.example.codeboxtest;

import java.util.*;

final class DragonWorkPolicy {
    static int limitHeap(int requested,long freeMiB){
        return Math.max(1,Math.min(requested,freeMiB<192?1:freeMiB<384?2:4));
    }
    static String compatibility(int min,int target){
        StringBuilder out=new StringBuilder("\nAPK · minSdk "+min+" · targetSdk "+target+"\nПо уровню API устройства");
        for(int api:new int[]{26,28,29,30,31,33,34,35,36}){
            out.append("\nAndroid ").append(api==26?8:api-19+(api>=32?-1:0)).append(" · ");
            out.append(api<min?"ниже minSdk":api>=35&&target<24||api>=34&&target<23?"слишком низкий targetSdk для обычной установки":"проходит проверку SDK");
        }
        return out.append("\nABI, разрешения и запуск на устройстве проверяются отдельно.\n").toString();
    }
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
