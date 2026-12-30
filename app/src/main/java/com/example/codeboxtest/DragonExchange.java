package com.example.codeboxtest;

import java.io.*;
import java.net.HttpURLConnection;

// One exchange per request. A late response must never trigger a write.
final class DragonExchange {
    private HttpURLConnection current;
    private volatile boolean cancelled;

    synchronized void bind(HttpURLConnection connection)throws IOException{
        check();
        current=connection;
    }
    void check()throws IOException{
        if(cancelled)throw new InterruptedIOException("Запрос остановлен");
    }
    synchronized void release(){current=null;}
    synchronized void cancel(){
        cancelled=true;
        HttpURLConnection transport=current;
        current=null;
        if(transport!=null)new Thread(transport::disconnect,"DragonDisconnect").start();
    }
}
