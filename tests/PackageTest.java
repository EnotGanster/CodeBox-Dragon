package com.example.codeboxtest;
import java.io.*;
import java.util.zip.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.nio.file.*;

public final class PackageTest {
    static File f(String path) {return new File(path).getAbsoluteFile();}
    static void entries(File archive,String prefix,String dex) throws Exception {
        try(ZipFile zip=new ZipFile(archive)) {
            for(String name:new String[]{"assets/probe.txt",dex+"classes.dex",dex+"classes2.dex","lib/arm64-v8a/libprobe.so"})
                assert zip.getEntry(prefix+name)!=null:name;
        }
    }
    public static void main(String[] args) throws Exception {
        StringBuilder log=new StringBuilder();
        DragonInputs inputs=new DragonInputs(f("."),f("AndroidManifest.xml"),log);
        assert inputs.min==26 && inputs.target==34 && inputs.compile==35;
        assert inputs.libs.size()==1 && inputs.jars.size()==1;
        for(String mode:new String[]{"debug","release","r8"}) {
            inputs.mode=mode;
            File out=f(mode);
            assert out.mkdir();
            DragonApkBuilder.runDex(PackageTest.class.getClassLoader(),
                 Class.forName("com.android.tools.r8."+inputs.compiler()),f(args[0]),out,
                 java.util.Collections.singletonList(f("First.class")),inputs,log);
            assert new File(out,"classes.dex").length()>112;
            System.out.println("PASS "+mode);
        }
        File[] dex={f("dex/classes.dex"),f("dex/classes2.dex")};
        File apk=f("unsigned.apk"), signed=f("test.apk");
        DragonApkBuilder.packageUnsigned(f("res.apk"),dex,inputs.libs,apk);
        KeyStore store=KeyStore.getInstance("PKCS12");
        try(InputStream in=new FileInputStream("test.p12")) {store.load(in,"android".toCharArray());}
        byte[] container=Files.readAllBytes(f("test.p12").toPath());
        DragonSigning signing=DragonSigning.open(container,"android".toCharArray());
        assert signing.cert.equals(store.getCertificate("test"));
        try { DragonSigning.open(container,"wrong".toCharArray());throw new AssertionError("Wrong password"); }
        catch(IOException expected) { System.out.println("PASS PKCS12"); }
        PrivateKey key=(PrivateKey)store.getKey("test","android".toCharArray());
        X509Certificate cert=(X509Certificate)store.getCertificate("test");
        DragonApkV2Signer.signWithKey(apk,signed,key,cert,DragonApkV2Signer.locateZip(apk));
        DragonApkV2Signer.verifySigned(signed);
        entries(signed,"","");
        File module=DragonAabModuleBuilder.pack(f("proto.apk"),f("dex"),f("Sample"),inputs.libs);
        File unsigned=f("unsigned.aab"), aab=f("test.aab");
        int count=DragonAabArchiveBuilder.buildArchive(module,unsigned,log);
        DragonAabArchiveBuilder.verifyArchive(unsigned,count);
        DragonAabJarSigner.signWithKey(unsigned,aab,key,cert);
        DragonAabJarSigner.verifySigned(aab,cert);
        entries(aab,"base/","dex/");
        Files.write(f("app/build.gradle.kts").toPath(),"minSdk = 28".getBytes("UTF-8"));
        try {
            new DragonInputs(f("."),f("AndroidManifest.xml"),log);
            throw new AssertionError("SDK conflict missed");
        } catch(IOException expected) {assert expected.getMessage().contains("SDK");}
        System.out.println("PASS PackageTest");
    }
}
