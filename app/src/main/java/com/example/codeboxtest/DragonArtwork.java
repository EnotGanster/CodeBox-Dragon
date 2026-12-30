package com.example.codeboxtest;

import android.graphics.*;
import android.widget.ImageView;
import android.os.*;
import android.content.res.AssetManager;
import java.io.*;
import java.lang.ref.WeakReference;
import java.util.concurrent.*;

final class DragonArtwork {
    private static final ExecutorService worker=Executors.newSingleThreadExecutor();
    private static final Handler main=new Handler(Looper.getMainLooper());
    private static final android.util.LruCache<String,Bitmap> cache=new android.util.LruCache<String,Bitmap>(12288){
        protected int sizeOf(String key,Bitmap b){return Math.max(1,b.getAllocationByteCount()/1024);}
    };
    static void show(ImageView view,boolean tablet,int width){
        String file=tablet?"tablet.png":"home.jpg";
        int sample=DragonDashboard.sample(tablet?2172:1586,width);
        String key=file+sample;
        view.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Bitmap image=cache.get(key);
        if(image!=null){view.setImageBitmap(image);return;}
        WeakReference<ImageView> weak=new WeakReference<>(view);
        AssetManager assets=view.getContext().getApplicationContext().getAssets();
        worker.execute(()->{
            Bitmap b=cache.get(key);
            if(b==null){
                try(InputStream stream=assets.open(file)){
                    BitmapFactory.Options opts=new BitmapFactory.Options();
                    opts.inSampleSize=sample;
                    b=BitmapFactory.decodeStream(stream,null,opts);
                    if(b==null)return;
                    cache.put(key,b);
                }catch(IOException ignored){return;}
            }
            Bitmap ready=b;
            main.post(()->{
                ImageView target=weak.get();
                if(target!=null)target.setImageBitmap(ready);
            });
        });
    }
}
