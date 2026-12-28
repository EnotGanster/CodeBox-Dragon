package com.example.codeboxtest;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Export only fixed labels and numeric metrics. Raw compiler output stays private. */
final class DragonHealth {
    static String hint(String text) {
        String lower=text.toLowerCase(Locale.ROOT);
        if(lower.contains("outofmemoryerror") || lower.contains("нехватка памяти"))
            return "Закройте ресурсоёмкие приложения и повторите сборку в режиме debug.";
        if(lower.contains("перегрев")) return "Дайте устройству остыть перед повторной сборкой.";
        if(lower.contains("no space left") || lower.contains("свободно менее"))
            return "Освободите внутреннюю память устройства. Данные Dragon и ключи удалять не нужно.";
        if(lower.contains("повтор класса") || lower.contains("defined multiple times"))
            return "Проверьте дубликаты в app/libs и зависимостях Maven.";
        if(lower.contains("конфликт версий")) return "Согласуйте версии модулей или задайте проверенный dragon-dependencies.lock.";
        if(lower.contains("cannot be resolved") || lower.contains("cannot find symbol"))
            return "Сверьте имя класса, пакет, import и подключённые зависимости.";
        if(lower.contains("minsd") || lower.contains("sdk в манифесте"))
            return "Сверьте minSdk, targetSdk и требования библиотек с манифестом и Gradle.";
        if(lower.contains("sha-256 не совпадает")) return "Сверьте источник и контрольную сумму библиотеки, проверка обязательна.";
        if(lower.contains("синтакс") || lower.contains("syntax error")) return "Проверьте первую указанную строку и скобки в предыдущей строке.";
        if(lower.contains("unknownhost") || lower.contains("timeout") || lower.contains("timed out"))
            return "Проверьте сеть и доступность репозитория.";
        if(lower.contains("ключ проекта")) return "Откройте прежний контейнер через настройки подписи.";
        return "Проверьте первую ошибку этапа в локальном журнале.";
    }

    static boolean ready(File dir) {
        for(String name:new String[]{"android.jar","ecj-dex.jar","d8.jar"}) {
            File jar=new File(dir,name);
            if(!jar.isFile() || Files.isSymbolicLink(jar.toPath())) return false;
            try(ZipFile zip=new ZipFile(jar)) {
                ZipEntry item=zip.getEntry(name.equals("android.jar")?"android/app/Activity.class":"classes.dex");
                if(item==null || item.getSize()<=0) return false;
            } catch(IOException e) {return false;}
        }
        return true;
    }

    static File withoutBom(File f,File work,int index) throws IOException {
        try(InputStream in=new BufferedInputStream(new FileInputStream(f))) {
            if(in.read()!=239 || in.read()!=187 || in.read()!=191) return f;
            File dir=new File(work,"utf8-"+index);
            Files.createDirectories(dir.toPath());
            File out=new File(dir,f.getName());
            Files.copy(in,out.toPath(),StandardCopyOption.REPLACE_EXISTING);
            return out;
        }
    }

    static void export(File dest,File tools,int api,int cpu,long heap,long free,String output,int errors,int warnings) throws IOException {
        try(ZipOutputStream zip=new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(dest)))) {
            put(zip,"device.txt","API="+api+"\nCPU="+cpu+"\nheapMiB="+heap+"\nfreeMiB="+free+"\n");
            StringBuilder state=new StringBuilder("ready="+ready(tools)+"\n");
            for(String name:new String[]{"android.jar","ecj-dex.jar","d8.jar","bundletool.jar"}) {
                File f=new File(tools,name);
                state.append(name).append('=').append(f.isFile()?f.length():0).append('\n');
            }
            put(zip,"tools.txt",state.toString());
            StringBuilder build=new StringBuilder("errors="+errors+"\nwarnings="+warnings+"\n");
            for(String row:output.split("\\n")) {
                if(row.matches("(ECJ|D8|R8|AAPT2 compile|AAPT2 link|Проверка): [0-9]{1,12} мс|Потоков DEX: [0-9]{1,3}|Время, мс: [0-9]{1,12}|Файлов DEX: [0-9]{1,5}|Кэш [.](dex|flat|jar): HIT|Статус: FAILED|ECJ: повторно скомпилировано [0-9]+ из [0-9]+ файлов"))
                    build.append(row).append('\n');
                if(build.length()>65536) break;
            }
            if(errors>0 || output.contains("FAILED")) build.append(hint(output)).append('\n');
            put(zip,"build.txt",build.toString());
        }
    }

    private static void put(ZipOutputStream zip,String name,String text) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(text.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
