package com.example.codeboxtest;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class ScreenKit {
    static final String[] names={"Главное меню","Профиль","Настройки","Аудиоредактор","Игровое меню"};
    static DragonLayout template(int index){
        DragonLayout l=new DragonLayout();
        row(l,0,"screen_title",names[index],26);
        switch(index){
            case 0:row(l,1,"create_project","Новый проект",16);row(l,1,"open_project","Открыть",16);break;
            case 1:row(l,2,"display_name","Имя",16);row(l,2,"contact","Контакт",16);row(l,1,"save_profile","Сохранить",16);break;
            case 2:row(l,4,"sound_enabled","Звук",16);row(l,4,"notifications_enabled","Уведомления",16);row(l,3,"autosave","Автосохранение",16);break;
            case 3:row(l,1,"play_audio","Слушать песню",16);row(l,2,"start_time","Начало, с",16);row(l,2,"end_time","Конец, с",16);row(l,1,"save_audio","Сохранить",16);break;
            case 4:row(l,1,"solo","Одиночная игра",17);row(l,1,"network_game","По сети",17);row(l,1,"options","Параметры",17);break;
            default:throw new IllegalArgumentException();
        }
        return l;
    }
    private static void row(DragonLayout layout,int kind,String id,String text,int size){
        DragonLayout.Item item=new DragonLayout.Item(kind,id,text,size);
        item.padding=12;item.margin=5;
        if(kind==1){item.ink="#FFFFFF";item.fill="#315C91";item.radius=16;}
        layout.rows.add(item);
    }
    static String name(DragonLayout.Item row){
        return "dragon_round_"+row.fill.substring(1).toLowerCase(Locale.ROOT)+"_"+row.radius;
    }
    static String shape(DragonLayout.Item row){
        return "<shape xmlns:android=\"http://schemas.android.com/apk/res/android\" android:shape=\"rectangle\">\n"+
            "    <solid android:color=\""+row.fill.toUpperCase(Locale.ROOT)+"\" />\n"+
            "    <corners android:radius=\""+row.radius+"dp\" />\n</shape>\n";
    }
    static void drawables(File project,DragonLayout layout)throws IOException{
        File dir=new File(project,"app/src/main/res/drawable");
        Map<Path,byte[]> pending=new LinkedHashMap<>();
        for(DragonLayout.Item item:layout.rows)if(item.radius>0){
            File file=new File(dir,name(item)+".xml");
            if(!file.getCanonicalFile().equals(file.getAbsoluteFile())||Files.isSymbolicLink(file.toPath()))throw new IOException("Недопустимый путь фона");
            byte[] xml=shape(item).getBytes(StandardCharsets.UTF_8);
            if(file.exists()){
                if(!file.isFile()||file.length()!=xml.length||!Arrays.equals(Files.readAllBytes(file.toPath()),xml))
                    throw new IOException("Другой фон с таким именем: "+file.getName());
            }else pending.put(file.toPath(),xml);
        }
        if(pending.isEmpty())return;
        Files.createDirectories(dir.toPath());
        for(Path file:pending.keySet())Files.write(file,pending.get(file),StandardOpenOption.CREATE_NEW);
    }
}
