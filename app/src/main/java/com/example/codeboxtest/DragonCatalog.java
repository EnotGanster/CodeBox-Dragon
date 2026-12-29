package com.example.codeboxtest;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

final class DragonCatalog {
    private static final Pattern USE=Pattern.compile("(?m)^\\h*(?:implementation|api|runtimeOnly)\\h*\\(?\\h*libs\\.([a-zA-Z0-9_.]+)\\h*\\)?\\h*;?\\h*(?://.*)?$");
    private static String key(String s){return s.replace('-','.').replace('_','.');}
    private static String field(String s,String name){
        Matcher m=Pattern.compile("(?:^|[,{])\\s*"+Pattern.quote(name)+"\\s*=\\s*[\"']([^\"']+)[\"']").matcher(s);
        return m.find()?m.group(1):"";
    }
    static List<String> aliases(File p,String script)throws IOException{
        Matcher use=USE.matcher(script);
        List<String> out=new ArrayList<>();
        if(!use.find())return out;
        File toml=new File(p,"gradle/libs.versions.toml");
        if(!toml.isFile()||!toml.getAbsoluteFile().equals(toml.getCanonicalFile())||toml.length()>1048576)
            throw new IOException("Нужен gradle/libs.versions.toml");
        Map<String,String> versions=new HashMap<>(),libs=new HashMap<>();
        String section="";
        for(String line:Files.readAllLines(toml.toPath(),java.nio.charset.StandardCharsets.UTF_8)){
            String s=line.split("#",2)[0].trim();
            if(s.startsWith("[")){section=s;continue;}
            int eq=s.indexOf('=');
            if(eq<=0)continue;
            String k=s.substring(0,eq).trim(),v=s.substring(eq+1).trim();
            if(section.equals("[versions]"))versions.put(k,v.replace("\"","").replace("'",""));
            if(section.equals("[libraries]")&&libs.put(key(k),v)!=null)throw new IOException("Повтор псевдонима "+k);
        }
        do{
            String alias=use.group(1),v=libs.get(alias);
            if(v==null)throw new IOException("В каталоге не найдена библиотека libs."+alias);
            if(v.startsWith("{")){
                String module=field(v,"module"),version=field(v,"version");
                if(module.isEmpty())module=field(v,"group")+":"+field(v,"name");
                if(version.isEmpty())version=versions.get(field(v,"version.ref"));
                if(version==null)throw new IOException("Нет версии libs."+alias);
                out.add(module+":"+version);
            }else out.add(v.replace("\"","").replace("'",""));
        }while(use.find());
        return out;
    }
    static void inspect(MainActivity a,File project){
        DragonCenter.work(a,"Зависимости · "+project.getName(),()->{
            DragonMaven m=new DragonMaven(project,a.getFilesDir());
            String text="Прямые зависимости\n"+String.join("\n",m.roots);
            if(m.pending())return text+"\n\nПотребуется сеть. В панели сборки подтвердите загрузку библиотек.";
            if(!m.lock.exists())return "Поддерживаемые зависимости не найдены. Проверяются implementation, api и runtimeOnly с точными версиями.";
            DragonDependencies deps=new DragonDependencies(project,a.getFilesDir());
            List<String> missing=deps.missing();
            return (m.roots.isEmpty()?"Ручной список зависимостей":text)+"\n\n"+(missing.isEmpty()?"Все файлы доступны локально. SHA-256 проверены.":"Требуют загрузки\n"+String.join("\n",missing));
        });
    }
}
