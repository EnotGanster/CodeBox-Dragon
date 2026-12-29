package com.example.codeboxtest;

import java.io.*;
import java.util.*;
import java.util.zip.*;

public class ProbeTest {
    public static void main(String[] args) throws Exception {
        File project=new File(".dragon-check-0123456789abcdef0123456789abcdef").getCanonicalFile();
        if(args.length==0){
            assert "FAILED".equals(DragonStartupCheck.effectiveState("CHECKING",false));
            for(String state:new String[]{"READY","FAILED","UNKNOWN","CHECKING"}){
                assert "CHECKING".equals(DragonStartupCheck.effectiveState(state,true));
                if(!"CHECKING".equals(state))assert state.equals(DragonStartupCheck.effectiveState(state,false));
            }
            for(String bad:new String[]{".dragon-check-","../Test",".dragon-check-123",project.getName()+"x",".dragon-check-../../Test"})
                assert !DragonAabModuleBuilder.validOutputName(bad);
            assert DragonAabModuleBuilder.validOutputName(project.getName());
            assert DragonAabModuleBuilder.validOutputName("Test_01");
            DragonStartupCheck.prepareFixture(project);
            return;
        }
        File module=DragonAabModuleBuilder.pack(new File("proto.apk"),new File("dex"),project,Collections.emptyMap());
        File bundle=new File("test.aab"), signed=new File("signed.aab");
        int count=DragonAabArchiveBuilder.buildArchive(module,bundle,new StringBuilder());
        DragonAabArchiveBuilder.verifyArchive(bundle,count);
        char[] pass="probe-local-only".toCharArray();
        DragonSigning signer=DragonSigning.open(DragonPortable.create(pass,"PKCS12"),pass);
        DragonAabJarSigner.signWithKey(bundle,signed,signer.key,signer.cert);
        DragonAabJarSigner.verifySigned(signed,signer.cert);
        try(ZipFile zip=new ZipFile(signed)){
            for(String key:new String[]{"base/manifest/AndroidManifest.xml","base/dex/classes.dex","base/resources.pb","BundleConfig.pb"})
                assert zip.getEntry(key).getSize()>0;
        }
        System.out.println("PASS probe AAB module, container, signature and required entries");
    }
}
