package com.example.codeboxtest;
import java.io.*;
import java.nio.file.*;
import java.util.zip.*;
import java.security.MessageDigest;

public class DexCheckTest {
    static void fixture(File path,int size,int value) throws IOException {
        try(ZipOutputStream out=new ZipOutputStream(new FileOutputStream(path))){
            if(size>=0) {
                out.putNextEntry(new ZipEntry("classes.dex"));
                byte[] data=new byte[32768];
                data[0]=(byte)value;
                for(int i=0;i<size;i++)out.write(data);
                out.closeEntry();
            }
        }
    }
    public static void main(String[] args)throws Exception{
        File f=Files.createTempFile("rc6-dex",".apk").toFile();
        try {
            fixture(f,1024,1);
            byte[] digest=DragonStartupCheck.dexDigest(f);
            fixture(f,1024,1);
            if(!MessageDigest.isEqual(digest,DragonStartupCheck.dexDigest(f)))throw new AssertionError();
            fixture(f,1024,2);
            if(MessageDigest.isEqual(digest,DragonStartupCheck.dexDigest(f)))throw new AssertionError();
            for(int n:new int[]{0,-1}){
                fixture(f,n,0);
                try{DragonStartupCheck.dexDigest(f);throw new AssertionError();}
                catch(IOException expected){}
            }
            System.out.println("PASS 4 DEX checks");
        }finally{Files.deleteIfExists(f.toPath());}
    }
}
