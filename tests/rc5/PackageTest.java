package com.example.codeboxtest;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.util.zip.*;

public class PackageTest {
    static void fixture(File file, boolean bundle, boolean empty) throws Exception {
        String[] names=bundle?new String[]{"BundleConfig.pb","base/manifest/AndroidManifest.xml",
            "base/resources.pb","base/dex/classes.dex"}:new String[]{"AndroidManifest.xml","classes.dex"};
        try(ZipOutputStream zip=new ZipOutputStream(new FileOutputStream(file))){
            for(String name:names){
                zip.putNextEntry(new ZipEntry(name));
                if(!empty || !name.contains("Manifest"))zip.write("dex\n035\0sample".getBytes("UTF-8"));
                zip.closeEntry();
            }
            if(bundle&&!empty)for(int i=0;i<1500;i++){
                zip.putNextEntry(new ZipEntry("base/assets/file"+i));
                zip.write(i);
                zip.closeEntry();
            }
        }
    }
    static void corrupt(File file)throws IOException{
        byte[] bytes=Files.readAllBytes(file.toPath());
        for(int i=0;i<bytes.length-16;i++){
            if(bytes[i]==80&&bytes[i+1]==75&&bytes[i+2]==1&&bytes[i+3]==2){
                bytes[i+16]^=1;
                Files.write(file.toPath(),bytes);
                return;
            }
        }
        throw new AssertionError();
    }
    public static void main(String[] args)throws Exception{
        KeyStore keys=KeyStore.getInstance("PKCS12");
        char[] password="fixture".toCharArray();
        try(InputStream in=new FileInputStream(args[0])){keys.load(in,password);}
        PrivateKey key=(PrivateKey)keys.getKey("fixture",password);
        X509Certificate cert=(X509Certificate)keys.getCertificate("fixture");
        File dir=Files.createTempDirectory("package-test").toFile();
        File input=new File(dir,"input.zip"), output=new File(dir,"output.aab");
        try {
            for(boolean bundle:new boolean[]{false,true}){
                fixture(input,bundle,false);
                if(bundle){
                    if(DragonAabJarSigner.signWithKey(input,output,key,cert)!=1504)throw new AssertionError();
                    DragonAabJarSigner.verifySigned(output,cert);
                }else DragonApkV2Signer.checkApkEntries(input,true);
                System.out.println("PASS "+(bundle?"AAB JAR/CMS 1504 entries":"APK structure"));
                corrupt(input);
                for(int i=0;i<2;i++){
                    if(i==1)fixture(input,bundle,true);
                    try{
                        if(bundle)DragonAabJarSigner.signWithKey(input,output,key,cert);
                        else DragonApkV2Signer.checkApkEntries(input,true);
                        throw new AssertionError("Accepted invalid input");
                    }catch(IOException expected){System.out.println("PASS rejection: "+expected);}
                }
            }
            if(args.length>1){
                DragonApkV2Signer.verifySigned(new File(args[1]));
                System.out.println("PASS APK verification "+args[1]);
                DragonApkV2Signer.signWithKey(new File(args[1]),output,key,cert);
                DragonApkV2Signer.verifySigned(output);
                System.out.println("PASS temporary APK v1/v2/v3");
            }
        } finally {input.delete();output.delete();dir.delete();}
    }
}
