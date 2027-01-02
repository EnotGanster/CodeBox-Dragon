package com.example.codeboxtest;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;

final class GameEngine {
    static String detect(File root) throws IOException {
        List<String> modes=new ArrayList<>();
        if(new File(root,"kart.properties").isFile()) modes.add("Kart");
        if(new File(root,"web/index.html").isFile()) modes.add("Web");
        if(new File(root,"index.html").isFile()) modes.add("HTML");
        if(new File(root,"project.godot").isFile()) modes.add("Godot");
        if(new File(root,"ProjectSettings/ProjectVersion.txt").isFile()||new File(root,"unityLibrary").isDirectory()) modes.add("Unity");
        String[] names=root.list();
        if(names!=null) for(String n:names)if(n.endsWith(".uproject")){modes.add("Unreal");break;}
        if(modes.size()>1)throw new IOException("Несколько форматов "+modes+". Импортируйте один проект в отдельную папку.");
        return modes.isEmpty()?"Android":modes.get(0);
    }
    static String hint(String mode){
        switch(mode){
            case "Kart":return "Godot CARD-017 · APK из game и runtime";
            case "Web":return "Web · APK из web/index.html. Используйте локальные ресурсы без Brotli/Gzip.";
            case "HTML":return "Поместите весь веб-экспорт в папку web/ с файлом web/index.html.";
            case "Unreal":return "Unreal Engine · соберите Android APK в Unreal Editor с Android SDK и NDK.";
            case "Godot":case "Unity":return mode+" · нужен экспорт Android в редакторе движка или несжатый веб-экспорт в web/index.html.";
            default:return "Android · стандартная сборка";
        }
    }
    static File prepare(File root,File tmp,InputStream template)throws IOException{
        Path main=tmp.toPath().resolve(root.getName()).resolve("app/src/main");
        Files.createDirectories(main.resolve("java"));
        Files.copy(template,main.resolve("java/GameActivity.java"));
        String pkg="dragon.game.g"+UUID.nameUUIDFromBytes(root.getName().getBytes(UTF_8)).toString().replace("-","");
        String xml="<manifest xmlns:android='http://schemas.android.com/apk/res/android' package='"+pkg+"' android:versionCode='1' android:versionName='1.0'><uses-sdk android:minSdkVersion='26' android:targetSdkVersion='35'/><application android:label='"+
            root.getName().replaceAll("[^\\p{L}0-9 _-]","_")+"' android:allowBackup='false' android:theme='@android:style/Theme.Material.NoActionBar.Fullscreen'><activity android:name='dragon.player.GameActivity' android:configChanges='orientation|screenSize|keyboardHidden' android:exported='true'><intent-filter><action android:name='android.intent.action.MAIN'/><category android:name='android.intent.category.LAUNCHER'/></intent-filter></activity></application></manifest>";
        Files.write(main.resolve("AndroidManifest.xml"),xml.getBytes(UTF_8));
        copy(root.toPath().resolve("web"),main.resolve("assets"),0,new long[2]);
        return new File(tmp,root.getName());
    }
    private static void copy(Path src,Path dst,int depth,long[] count)throws IOException{
        if(depth>40||Files.isSymbolicLink(src)||++count[0]>15000)throw new IOException("Недопустимый путь web: "+src);
        if(Files.isDirectory(src)){
            Files.createDirectory(dst);
            try(DirectoryStream<Path> children=Files.newDirectoryStream(src)){
                for(Path child:children)copy(child,dst.resolve(child.getFileName()),depth+1,count);
            }
        }else{
            if(!Files.isRegularFile(src)||(count[1]+=Files.size(src))>200L*1024*1024)throw new IOException("Проверьте размер web (до 200 МиБ)");
            if(src.toString().matches(".*[.](br|gz)$"))throw new IOException("Отключите сжатие при веб-экспорте: "+src.getFileName());
            Files.copy(src,dst);
        }
    }
}
