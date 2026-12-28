package com.example.codeboxtest;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;

public class PortableTest {
    public static void main(String[] args) throws Exception {
        char[] pass="test-0123456789".toCharArray();
        assert DragonPortable.supportsJks();
        for(String type:new String[]{"PKCS12","JKS"}) {
            byte[] bytes=DragonPortable.create(pass,type);
            DragonSigning key=DragonPortable.verifyCopy(bytes,new ByteArrayInputStream(bytes),pass);
            key.cert.verify(key.cert.getPublicKey());
            assert key.cert.getNotAfter().getTime()>System.currentTimeMillis()+29L*365*86400000;
            assert key.fingerprint.equals(DragonSigning.open(bytes,pass).fingerprint);
            byte[] damaged=bytes.clone();
            damaged[damaged.length-1]^=1;
            try {DragonPortable.verifyCopy(bytes,new ByteArrayInputStream(damaged),pass);throw new AssertionError();}
            catch(IOException expected) { }
            try {DragonSigning.open(bytes,"wrong-password".toCharArray());throw new AssertionError();}
            catch(IOException | GeneralSecurityException expected) { }
            Files.write(new File(type+".key").toPath(),bytes);
            System.out.println("PASS "+type+" creation, 30-year certificate, re-open, incorrect password and damaged copy");
        }
    }
}
