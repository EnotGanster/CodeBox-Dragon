package com.example.codeboxtest;
import java.io.*;
import java.util.*;
import java.util.zip.*;

final class BridgeTools {
    static String[] address(String raw)throws IOException{
        String value=raw.trim().replaceFirst("^https://github[.]com/","").replaceFirst("/$","");
        String[] parts=value.split("/tree/",2);
        String repo=parts[0].replaceFirst("[.]git$","");
        if(!repo.matches("[A-Za-z0-9][A-Za-z0-9-]{0,38}/[A-Za-z0-9_][A-Za-z0-9_.-]{0,99}"))
            throw new IOException("Dragon · Нужна ссылка на репозиторий GitHub или его ветку");
        if(parts.length>1)DragonRemote.checkBranch(parts[1]);
        return new String[]{repo,parts.length==2?parts[1]:""};
    }
    static int[] version(String s)throws IOException{
        if(!s.matches("v?[0-9]{1,6}[.][0-9]{1,6}[.][0-9]{1,6}"))throw new IOException("Dragon · Нужен стабильный тег vX.Y.Z");
        String[] chunks=s.replaceFirst("^v","").split("[.]");
        return new int[]{Integer.parseInt(chunks[0]),Integer.parseInt(chunks[1]),Integer.parseInt(chunks[2])};
    }
    static boolean newer(String candidate,String installed)throws IOException{
        int[] c=version(candidate),i=version(installed);
        for(int k=0;k<3;k++)if(c[k]!=i[k])return c[k]>i[k];
        return false;
    }
    static List<String> names(File zip)throws IOException{
        ArrayList<String> result=new ArrayList<>();
        try(ZipFile file=new ZipFile(zip)){
            if(file.size()>3000)throw new IOException("Dragon · Слишком много файлов");
            Enumeration<? extends ZipEntry> all=file.entries();
            while(all.hasMoreElements()){
                ZipEntry e=all.nextElement();
                String name=e.getName();
                if(e.isDirectory()||!name.endsWith(".apk"))continue;
                if(!name.matches("[a-zA-Z0-9_./+ -]{1,320}")||name.contains("..")||name.startsWith("/")||result.contains(name)||result.size()>=40)
                    throw new IOException("Dragon · Недопустимое имя или число APK");
                result.add(name);
            }
        }
        return result;
    }
    static File extract(File zip,String name,File cache)throws Exception{
        if(!names(zip).contains(name))throw new IOException("Dragon · В архиве нет выбранного APK");
        File target=File.createTempFile("DragonCloud-",".apk",cache);
        try{
            try(ZipFile z=new ZipFile(zip);InputStream in=z.getInputStream(z.getEntry(name));FileOutputStream out=new FileOutputStream(target)){
                byte[] buf=new byte[65536];long size=0;int n;
                while((n=in.read(buf))!=-1){
                    if((size+=n)>250L*1024*1024)throw new IOException("Dragon · APK больше 250 МиБ");
                    out.write(buf,0,n);
                }
            }
            DragonApkV2Signer.verifySigned(target);
            return target;
        }catch(Exception e){target.delete();throw new IOException("Dragon · Не удалось проверить APK с подписью v2. Скачайте ZIP для проверки вручную.",e);}
    }
}
