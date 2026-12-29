package com.example.codeboxtest;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;

final class DragonPackages {
    static File folder(File root,String project)throws IOException{
        if(!project.matches("[a-zA-Z][a-zA-Z0-9_]{0,49}"))throw new IOException("Имя проекта");
        return DragonStore.dir(DragonStore.dir(root,"dragon-packages"),project);
    }
    static File[] versions(File root,String name)throws IOException{
        File[] files=folder(root,name).listFiles(f->f.getName().matches("[0-9]{13}-[a-f0-9-]{36}[.]apk")&&Files.isRegularFile(f.toPath(),LinkOption.NOFOLLOW_LINKS));
        if(files==null)throw new IOException("Архив недоступен");
        Arrays.sort(files,(a,b)->b.getName().compareTo(a.getName()));
        return files;
    }
    static synchronized void remember(File root,String project,File apk)throws IOException{
        if(!apk.isFile()||!project.matches("[a-zA-Z][a-zA-Z0-9_]{0,49}"))return;
        if(!apk.getCanonicalFile().equals(new File(root,"build-output/"+project+"/"+project+"-signed.apk")))throw new IOException("Путь APK");
        File dir=folder(root,project);
        Path target=dir.toPath().resolve(System.currentTimeMillis()+"-"+UUID.randomUUID()+".apk");
        try{Files.createLink(target,apk.toPath());}
        catch(IOException|UnsupportedOperationException e){
            if(dir.getUsableSpace()<apk.length()+268435456L)throw new IOException("Мало места для архива");
            Path tmp=Files.createTempFile(dir.toPath(),"archive",".part");
            try{
                Files.copy(apk.toPath(),tmp,StandardCopyOption.REPLACE_EXISTING);
                Files.move(tmp,target,StandardCopyOption.ATOMIC_MOVE);
            }finally{Files.deleteIfExists(tmp);}
        }
        File[] files=versions(root,project);
        for(int i=3;i<files.length;i++)if(!files[i].toPath().equals(target))Files.deleteIfExists(files[i].toPath());
    }
    static void history(MainActivity a,File project,File newest){
        try{
            File[] old=versions(a.getFilesDir(),project.getName());
            String[] labels=new String[old.length];
            for(int i=0;i<old.length;i++)labels[i]=DragonCenter.date(old[i].getName())+String.format(Locale.getDefault()," · %.2f МиБ · %+.2f МиБ",old[i].length()/1048576d,(old[i].length()-newest.length())/1048576d);
            new AlertDialog.Builder(a).setTitle(old.length==0?"Старых APK пока нет":"Размер и разница с текущим APK")
                .setItems(labels,(d,i)->open(a,project,old[i],true)).setNegativeButton("Закрыть",null).show();
        }catch(Exception e){a.studio.error(e);}
    }
    static void open(MainActivity a,File project,File apk,boolean old){
        if(!DragonStudio.running.compareAndSet(false,true)){DragonCenter.busy(a);return;}
        DragonProgress progress=DragonProgress.open(a,"Проверяем подпись APK");
        new Thread(()->{
            try{
                DragonApkV2Signer.verifySigned(apk);
                PackageManager pm=a.getPackageManager();
                PackageInfo info=pm.getPackageArchiveInfo(apk.getAbsolutePath(),PackageManager.GET_SIGNATURES);
                if(info==null||info.applicationInfo==null||info.signatures==null||info.signatures.length==0)throw new IOException("Не читаются сведения о пакете");
                ApplicationInfo app=info.applicationInfo;
                app.sourceDir=app.publicSourceDir=apk.getAbsolutePath();
                Drawable icon=app.loadIcon(pm);
                String label=app.loadLabel(pm).toString();
                StringBuilder digest=new StringBuilder();
                for(byte b:MessageDigest.getInstance("SHA-256").digest(info.signatures[0].toByteArray()))digest.append(String.format(Locale.ROOT,"%02X",b&255));
                String pkg=info.packageName;
                PackageInfo current=null;
                try{current=pm.getPackageInfo(pkg,PackageManager.GET_SIGNATURES);}catch(PackageManager.NameNotFoundException ignored){}
                boolean removable=current!=null&&!pkg.equals(a.getPackageName())&&Arrays.equals(current.signatures,info.signatures);
                String metadata=pkg+"\nВерсия "+info.versionName+" ("+info.versionCode+")\n"+
                    android.text.format.DateFormat.format("dd.MM.yyyy HH:mm",apk.lastModified())+
                    String.format(Locale.getDefault()," · %.2f МиБ",apk.length()/1048576d)+"\nAndroid API "+app.minSdkVersion+"+\n"+
                    (current==null?"Установка не обнаружена":"На устройстве "+current.versionName)+
                    "\nПодпись проверена · SHA-256\n"+digest+(old?"\nAndroid может отклонить более старую версию. Не удаляйте текущую без копии данных.":"");
                a.runOnUiThread(()->{
                    if(a.isDestroyed()||a.isFinishing())return;
                    ArrayList<String> actions=new ArrayList<>(Arrays.asList("Установить APK","Сохранить APK",old?"Журнал сборок":"Предыдущие APK"));
                    if(!old)actions.add("Журнал сборок");
                    if(removable)actions.add("Удаление через Android");
                    new AlertDialog.Builder(a).setTitle(label).setIcon(icon).setMessage(metadata).setNegativeButton("Закрыть",null)
                        .setPositiveButton("Действия",(b,k)->new AlertDialog.Builder(a).setTitle(label).setItems(actions.toArray(new String[0]),(dlg,i)->{
                            try{
                                if(i==0)DragonTabletApkInstaller.specific(a,project,apk,old);
                                else if(i==1)a.studio.save(apk);
                                else if(i==2&&!old)history(a,project,apk);
                                else if(i==actions.size()-1&&removable)a.startActivity(new Intent(Intent.ACTION_DELETE,Uri.parse("package:"+pkg)));
                                else DragonCenter.history(a,project);
                            }catch(Exception e){a.studio.error(e);}
                        }).show()).show();
                });
            }catch(Exception e){a.runOnUiThread(()->{if(!a.isDestroyed())a.studio.error(e);});}
            finally{DragonStudio.running.set(false);a.runOnUiThread(()->{if(!a.isDestroyed())progress.dismiss();});}
        },"DragonPackages").start();
    }
}
