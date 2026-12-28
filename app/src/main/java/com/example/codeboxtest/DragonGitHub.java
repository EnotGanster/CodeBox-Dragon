package com.example.codeboxtest;

import java.io.*;
import java.net.*;
import java.util.regex.*;
import java.util.zip.ZipFile;

final class DragonGitHub {
    private static final Pattern REPOSITORY=Pattern.compile(
        "(?:https://github[.]com/)?([A-Za-z0-9][A-Za-z0-9-]{0,38})/([A-Za-z0-9_][A-Za-z0-9_.-]{0,99})(?:/tree/([A-Za-z0-9_][A-Za-z0-9_./-]{0,199}))?/?");

    static URL archive(String value) throws IOException {
        Matcher match=REPOSITORY.matcher(value.trim());
        if(!match.matches()) throw new IOException("Ожидается owner/repository или ссылка на ветку GitHub");
        String repo=match.group(2).replaceFirst("[.]git$","");
        String ref=match.group(3);
        if(ref==null) ref="HEAD";
        else {
            ref=ref.replaceFirst("/$","");
            if(ref.contains("..") || ref.contains("//") || ref.contains("/.") || ref.endsWith(".") || ref.endsWith("/"))
                throw new IOException("Недопустимое имя ветки");
            if(!ref.matches("[a-fA-F0-9]{40}")) ref="refs/heads/"+ref;
        }
        return new URL("https://codeload.github.com/"+match.group(1)+"/"+repo+"/zip/"+ref);
    }

    static void download(String value,File output) throws IOException {
        download(archive(value),output);
    }

    static void download(URL url,File output) throws IOException {
        try(InputStream in=DragonDependencies.connect(url);OutputStream out=new FileOutputStream(output)) {
            long length=0;
            byte[] buf=new byte[65536];
            int n;
            while((n=in.read(buf))!=-1) {
                if((length+=n)>250L*1024*1024) throw new IOException("Проект превышает 250 МиБ");
                out.write(buf,0,n);
            }
        }
        try(ZipFile zip=new ZipFile(output)) {
            if(zip.size()==0) throw new IOException("Пустой архив GitHub");
        }
    }
}
