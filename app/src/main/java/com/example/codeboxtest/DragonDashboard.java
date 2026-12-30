package com.example.codeboxtest;

import java.io.File;
import java.util.*;
import java.util.function.*;

final class DragonDashboard {
    static int heroHeight(int width){
        return Math.max(136,Math.min(238,width*11/20));
    }
    static int sample(int source,int target){
        int n=1;
        while(source/(n*2)>=Math.max(1,target))n*=2;
        return n;
    }
    static final class Item{
        final File file;
        final long time;
        final String key;
        final boolean kotlin;
        Item(File f,long t,boolean kt){
            file=f;time=t;key=f.getName().toLowerCase(Locale.ROOT);kotlin=kt;
        }
    }
    static List<Item> index(File[] files,ToLongFunction<File> opened){
        List<Item> result=new ArrayList<>();
        for(File f:files)result.add(new Item(f,opened.applyAsLong(f),new File(f,".dragon-kotlin").exists()));
        return result;
    }
    static List<Item> filter(List<Item> index,String search,boolean alpha,boolean flip,Predicate<File> pinned){
        String query=search.trim().toLowerCase(Locale.ROOT);
        List<Item> result=new ArrayList<>();
        for(Item i:index)if(i.key.contains(query))result.add(i);
        result.sort((x,y)->{
            int favorite=Boolean.compare(pinned.test(y.file),pinned.test(x.file));
            if(favorite!=0)return favorite;
            int by=alpha?0:Long.compare(y.time,x.time);
            if(by==0)by=x.key.compareTo(y.key);
            if(by==0)by=x.file.getName().compareTo(y.file.getName());
            return flip?-by:by;
        });
        return result;
    }
}
