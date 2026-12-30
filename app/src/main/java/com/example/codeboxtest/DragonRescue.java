package com.example.codeboxtest;
import java.io.*;
import java.nio.file.*;
import java.util.concurrent.*;
import static com.example.codeboxtest.DragonMobileCodeEditor.*;

final class DragonRescue {
    private static final ThreadPoolExecutor writer=new ThreadPoolExecutor(1,1,15,TimeUnit.SECONDS,
            new ArrayBlockingQueue<Runnable>(8),new ThreadPoolExecutor.DiscardOldestPolicy());
    static File target(File files,File project,File file)throws IOException{
        if(!project.getName().matches(DragonMaintenance.NAME))throw new IOException("Имя проекта");
        String name=hash(project.toPath().relativize(file.toPath()).toString().getBytes("UTF-8"));
        return new File(DragonStore.dir(DragonStore.dir(files,"dragon-rescue"),project.getName()),name+".draft");
    }
    static void update(File files,File project,File file,String value){
        writer.execute(()->{
            try{
                File dest=target(files,project,file);
                if(value==null){Files.deleteIfExists(dest.toPath());return;}
                byte[] data=value.getBytes("UTF-8");
                if(data.length>1048576)return;
                Path tmp=Files.createTempFile(dest.getParentFile().toPath(),"rescue",".part");
                try{
                    Files.write(tmp,data);
                    Files.move(tmp,dest.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
                }finally{Files.deleteIfExists(tmp);}
            }catch(IOException ignored){}
        });
    }
    static String read(File files,File project,File file)throws IOException{
        File dest=target(files,project,file);
        if(!Files.isRegularFile(dest.toPath(),LinkOption.NOFOLLOW_LINKS))throw new IOException("Нет аварийной копии этого файла");
        return decodeUtf8(readSafe(dest),false);
    }
}
