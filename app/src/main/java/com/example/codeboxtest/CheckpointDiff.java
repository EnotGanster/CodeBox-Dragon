package com.example.codeboxtest;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import android.app.AlertDialog;
final class CheckpointDiff {
    static void open(MainActivity a,File p){
        File dir=new File(a.getFilesDir(),"dragon-recovery/backups");
        File[] files=dir.listFiles(f->f.getName().startsWith("auto-"+p.getName()+"-")&&f.getName().endsWith(".zip"));
        if(files==null)files=new File[0];
        final File[] points=files;
        Arrays.sort(points,(x,y)->Long.compare(y.lastModified(),x.lastModified()));
        String[] titles=new String[points.length+1];titles[0]="＋ Создать контрольную точку";
        for(int i=0;i<points.length;i++)titles[i+1]=new Date(points[i].lastModified()).toString();
        new AlertDialog.Builder(a).setTitle("Сравнить с текущим проектом").setItems(titles,(d,i)->{
            if(!DragonStudio.running.compareAndSet(false,true)){DragonCenter.busy(a);return;}
            DragonProgress wait=DragonProgress.open(a,"Контрольные точки…");
            new Thread(()->{
                String result;
                try{result=i==0?"Создана копия "+DragonCheckpoint.create(a.getFilesDir(),p).getName():diff(p,points[i-1]);}
                catch(Exception e){result=e.toString();}
                finally{DragonStudio.running.set(false);}
                String report=result;
                a.runOnUiThread(()->{wait.dismiss();if(!a.isDestroyed())new AlertDialog.Builder(a).setTitle(p.getName()).setMessage(report)
                    .setPositiveButton("Закрыть",null).setNeutralButton("Восстановление",(x,y)->DragonRecoveryCenter.show(a,p)).show();});
            }).start();
        }).show();
    }
    static String diff(File p,File file)throws IOException{
        StringBuilder out=new StringBuilder();int count=0;
        try(ZipFile zip=new ZipFile(file);java.util.stream.Stream<java.nio.file.Path> paths=java.nio.file.Files.walk(p.toPath())){
            Set<String> names=new TreeSet<>();
            zip.stream().filter(e->!e.isDirectory()).forEach(e->names.add(e.getName()));
            Iterator<java.nio.file.Path> it=paths.iterator();byte[] buffer=new byte[32768];
            while(it.hasNext()){
                File f=it.next().toFile();if(!f.isFile()||!f.getCanonicalFile().equals(f))continue;
                String rel=p.toPath().relativize(f.toPath()).toString();
                boolean existed=names.remove(rel);
                if(existed){
                    CRC32 crc=new CRC32();
                    try(InputStream in=new FileInputStream(f)){int n;while((n=in.read(buffer))!=-1)crc.update(buffer,0,n);}
                    if(zip.getEntry(rel).getCrc()==crc.getValue())continue;
                }
                if(++count<=150)out.append(existed?"~ ":"+ ").append(rel).append('\n');
            }
            for(String n:names)if(++count<=150)out.append("− ").append(n).append('\n');
        }
        return "Изменений: "+count+" (до 150 строк)\n"+out;
    }
}
