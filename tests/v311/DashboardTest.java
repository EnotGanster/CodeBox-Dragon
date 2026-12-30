package com.example.codeboxtest;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

public class DashboardTest {
    public static void main(String[] args)throws Exception{
        for(int dp=280;dp<600;dp++){
            int height=DragonDashboard.heroHeight(dp-24);
            assert height>=136&&height<=238;
            assert (dp-24-10)/2>=120;
            assert (dp-32)/3>=80;
        }
        assert DragonDashboard.heroHeight(296)==162;
        assert DragonDashboard.sample(1586,592)==2;
        assert DragonDashboard.sample(1586,1080)==1;
        assert DragonDashboard.sample(2172,1060)==2;
        File a=new File("Alpha"),b=new File("Beta"),c=new File("Карты");
        List<DragonDashboard.Item> index=DragonDashboard.index(new File[]{c,b,a},f->f==c?100:50);
        assert DragonDashboard.filter(index,"",false,false,f->false).get(0).file==c;
        assert DragonDashboard.filter(index,"",false,false,f->false).get(1).file==a;
        assert DragonDashboard.filter(index,"",true,true,f->f==b).get(0).file==b;
        assert DragonDashboard.filter(index," КАР ",true,true,f->false).get(0).file==c;
        assert DragonDashboard.filter(index,"missing",true,true,f->false).isEmpty();
        assert index.get(0).file==c;
        StudioStages stages=new StudioStages();
        stages.event("Компиляция Java",100);stages.event("Создание DEX",154);
        stages.finish(false,208);
        assert stages.failed==2&&stages.times[1]==54&&stages.times[2]==54;
        stages.event("Проект 2/2",250);
        assert stages.failed==-1&&stages.times[1]==-1;
        DragonExchange exchange=new DragonExchange();
        CountDownLatch closed=new CountDownLatch(1);
        HttpURLConnection fake=new HttpURLConnection(new URL("https://example.invalid")){
            public void disconnect(){closed.countDown();}
            public boolean usingProxy(){return false;}
            public void connect(){throw new AssertionError();}
        };
        exchange.bind(fake);
        exchange.cancel();
        assert closed.await(3,TimeUnit.SECONDS);
        try{exchange.check();throw new AssertionError();}catch(InterruptedIOException expected){}
        DragonExchange early=new DragonExchange();
        early.cancel();
        try{early.bind(fake);throw new AssertionError();}catch(InterruptedIOException expected){}
        System.out.println("PASS dashboard sizing, search, favorites, stage timing, transport cancellation");
    }
}
