package com.example.codeboxtest;
import android.net.Uri;
import android.app.AlertDialog;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.w3c.dom.Element;

final class SharedUpdate {
    static final String MAN="app/src/main/AndroidManifest.xml";
    static void receive(MainActivity a,Uri uri){
        new AlertDialog.Builder(a).setTitle("ZIP из другого приложения")
            .setMessage("Проверить состав и подобрать проект? До подтверждения файлы проекта не изменятся.")
            .setNegativeButton("Отмена",null).setPositiveButton("Проверить",(d,i)->scan(a,uri)).show();
    }
    static void scan(MainActivity a,Uri uri){
        DragonProgress wait=DragonProgress.open(a,"Проверка ZIP…");
        new Thread(()->{
            File tmp=null;
            try{
                tmp=Files.createTempDirectory(a.getCacheDir().toPath(),"review").toFile();
                File zip=new File(tmp,"input.zip"),stage=new File(tmp,"stage");
                Files.createDirectory(stage.toPath());
                try(InputStream in=a.getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(zip)){
                    byte[] buf=new byte[65536];long size=0;int n;
                    while((n=in.read(buf))!=-1){
                        if((size+=n)>210L*1024*1024)throw new IOException("ZIP больше 210 МиБ");
                        out.write(buf,0,n);
                    }
                }
                File content;
                try(InputStream in=new FileInputStream(zip)){content=ZipImportManager.inspect(in,stage);}
                File manifest=new File(content,MAN),index=new File(content,DragonPatch.INDEX);
                Element root=manifest.exists()?DragonManifest.parse(manifest):null;
                String pkg=root==null?"":root.getAttribute("package");
                String name="";
                if(index.exists())try(BufferedReader r=new BufferedReader(new FileReader(index))){
                    if(index.length()>4194304)throw new IOException("Размер индекса");
                    name=r.readLine();
                }
                List<String> names=new ArrayList<>();
                for(File p:new ProjectManager(a).listProjects()){
                    if(index.exists()&&!p.getName().equals(name))continue;
                    File old=new File(p,MAN);
                    if(!pkg.isEmpty()){
                        if(!old.isFile())continue;
                        try{if(!pkg.equals(DragonManifest.parse(old).getAttribute("package")))continue;}
                        catch(Exception invalid){continue;}
                    }
                    names.add(p.getName());
                }
                if(!index.exists())names.add("＋ Новый проект");
                if(names.isEmpty())throw new IOException("Нет проекта для этого патча");
                String title=root==null?"Выберите проект":pkg+"  "+root.getAttributeNS("http://schemas.android.com/apk/res/android","versionName");
                a.runOnUiThread(()->{
                    wait.dismiss();
                    if(a.isDestroyed()){clean(zip.getParentFile());return;}
                    new AlertDialog.Builder(a).setTitle(title).setItems(names.toArray(new String[0]),(d,i)->{
                        if(names.get(i).startsWith("＋")){clean(content);
                            a.studio.result(DragonStudio.IMPORT,Uri.fromFile(zip));
                        }else review(a,zip,content,names.get(i));
                    }).setOnCancelListener(d->clean(zip.getParentFile())).show();
                });
            }catch(Exception e){clean(tmp);a.runOnUiThread(()->{wait.dismiss();if(!a.isDestroyed())a.studio.error(e);});}
        }).start();
    }
    static void review(MainActivity a,File zip,File content,String name){
        DragonProgress wait=DragonProgress.open(a,"Сравнение файлов…");
        new Thread(()->{
            try{
                File p=new ProjectManager(a).findProject(name);
                StringBuilder report=new StringBuilder();
                UpdateReview snapshot=new UpdateReview();
                int[] counts=new int[2];
                try(java.util.stream.Stream<Path> paths=Files.walk(content.toPath())){
                    Iterator<Path> it=paths.iterator();
                    while(it.hasNext()){
                        File f=it.next().toFile();if(!f.isFile())continue;
                        String rel=content.toPath().relativize(f.toPath()).toString();
                        if(rel.equals(DragonPatch.INDEX))continue;
                        File old=new File(p,rel);
                        if(!old.getCanonicalPath().equals(old.getAbsolutePath()))throw new IOException("Ссылка в проекте");
                        if(!snapshot.changed(old,f))continue;
                        counts[old.exists()?1:0]++;
                        if(report.length()<3500)report.append(old.exists()?"~ ":"+ ").append(rel).append('\n');
                    }
                }
                a.runOnUiThread(()->{
                    wait.dismiss();
                    if(a.isDestroyed()){clean(zip.getParentFile());return;}
                    if(counts[0]+counts[1]==0){
                        clean(zip.getParentFile());
                        new AlertDialog.Builder(a).setTitle(name).setMessage("Все файлы ZIP уже совпадают с проектом.").setPositiveButton("Готово",null).show();
                        return;
                    }
                    android.widget.CheckBox auto=new android.widget.CheckBox(a);
                    auto.setText("При ошибке сборки отменить правки ZIP");
                    boolean patch=new File(content,DragonPatch.INDEX).isFile();
                    new AlertDialog.Builder(a).setView(auto).setTitle(name+" · +"+counts[0]+"   замен "+counts[1])
                    .setMessage("Перед заменой сохранится контрольная точка. Остальные файлы останутся.\n"+report)
                    .setNegativeButton("Отмена",(d,i)->clean(zip.getParentFile()))
                    .setOnCancelListener(d->clean(zip.getParentFile()))
                    .setNeutralButton("Только обновить",(d,i)->apply(a,p,zip,snapshot,patch,false,false))
                    .setPositiveButton("Обновить и собрать",(d,i)->apply(a,p,zip,snapshot,patch,true,auto.isChecked())).show();
                });
            }catch(Exception e){clean(zip.getParentFile());a.runOnUiThread(()->{wait.dismiss();a.studio.error(e);});}
        }).start();
    }
    static void apply(MainActivity a,File p,File zip,UpdateReview snapshot,boolean patch,boolean build,boolean auto){
        if(!DragonStudio.running.compareAndSet(false,true)){clean(zip.getParentFile());DragonCenter.busy(a);return;}
        DragonProgress wait=DragonProgress.open(a,"Копирование и обновление…");
        new Thread(()->{
            Exception failure=null;
            try{
                if(build&&!new DragonResume(a.getFilesDir()).pending(false).isEmpty())throw new IOException("Сначала завершите очередь APK. ZIP не применён.");
                snapshot.verify();
                if(!patch)snapshot.backup=DragonCheckpoint.create(a.getFilesDir(),p);
                ZipImportManager.ImportResult r=new ZipImportManager(a).extractZipDetailed(Uri.fromFile(zip),p,true);
                if(patch)snapshot.backup=r.checkpoint;
            }catch(Exception e){failure=e;}finally{DragonStudio.running.set(false);clean(zip.getParentFile());}
            Exception error=failure;
            a.runOnUiThread(()->{wait.dismiss();if(!a.isDestroyed()){if(error!=null)a.studio.error(error);else if(build)build(a,p,snapshot,auto);else a.onOpenProject(p);}});
        }).start();
    }
    static void build(MainActivity a,File p,UpdateReview snapshot,boolean auto){
        if(DragonBuildWindow.usesKotlin(p)){a.studio.openBuild(p,null,false);return;}
        new DragonBuildWindow(a,p,true).runCycle((ok,interrupted,report)->{
            if(interrupted)return;
            if(ok){
                new AlertDialog.Builder(a).setTitle("APK собран · "+p.getName())
                    .setMessage("Открыть системный установщик?")
                    .setNegativeButton("Позже",null).setPositiveButton("Установить",(d,i)->DragonTabletApkInstaller.install(a,p,null)).show();
                return;
            }
            Runnable undo=()->DragonCenter.work(a,"Откат ZIP",()->snapshot.undo(p));
            if(auto){undo.run();return;}
            new AlertDialog.Builder(a).setTitle("Ошибка сборки · "+p.getName())
                .setMessage(DragonDoctor.advice(report)+"\nОтменить только изменения из ZIP?")
                .setNegativeButton("Оставить",null).setPositiveButton("Откатить",(d,i)->undo.run())
                .setNeutralButton("Диагностика",(d,i)->DragonDoctor.show(a,p,new DragonLog(report,true),()->{})).show();
        });
    }
    static void clean(File file){
        if(file==null)return;
        File[] items=file.listFiles();if(items!=null)for(File f:items)clean(f);
        file.delete();
    }
}
