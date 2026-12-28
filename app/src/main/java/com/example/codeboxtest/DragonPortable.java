package com.example.codeboxtest;

import static com.example.codeboxtest.DragonAabJarSigner.*;
import java.io.*;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.text.SimpleDateFormat;
import java.util.*;
import javax.security.auth.x500.X500Principal;

/** New independent signing identities only. Existing AndroidKeyStore keys stay on device. */
final class DragonPortable {
    private static byte[] time(Calendar date) {
        boolean utc=date.get(Calendar.YEAR)<2050;
        SimpleDateFormat fmt=new SimpleDateFormat(utc?"yyMMddHHmmss'Z'":"yyyyMMddHHmmss'Z'",Locale.US);
        fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
        return der(utc?23:24,fmt.format(date.getTime()).getBytes(StandardCharsets.US_ASCII));
    }
    static byte[] create(char[] password,String type) throws Exception {
        if(password.length<12 || password.length>256) throw new IOException("Пароль должен содержать 12–256 символов");
        if(!"PKCS12".equals(type) && !"JKS".equals(type)) throw new IOException("Формат контейнера");
        KeyStore store=KeyStore.getInstance(type);
        store.load(null,password);
        SecureRandom random=new SecureRandom();
        KeyPairGenerator generator=KeyPairGenerator.getInstance("RSA");
        generator.initialize(3072,random);
        KeyPair pair=generator.generateKeyPair();
        byte[] principal=new X500Principal("CN=Dragon Android Signing").getEncoded();
        Calendar begin=new GregorianCalendar(TimeZone.getTimeZone("UTC"));
        begin.add(Calendar.DAY_OF_MONTH,-1);
        Calendar end=(Calendar)begin.clone();
        end.add(Calendar.YEAR,30);
        byte[] algorithm=alg(oid(1,2,840,113549,1,1,11));
        byte[] body=seq(der(160,integer(BigInteger.valueOf(2))),integer(new BigInteger(128,random).setBit(127)),
                algorithm,principal,seq(time(begin),time(end)),principal,pair.getPublic().getEncoded());
        Signature signer=Signature.getInstance("SHA256withRSA");
        signer.initSign(pair.getPrivate(),random);
        signer.update(body);
        byte[] signed=signer.sign();
        byte[] bits=new byte[signed.length+1];
        System.arraycopy(signed,0,bits,1,signed.length);
        byte[] encoded=seq(body,algorithm,der(3,bits));
        X509Certificate cert=(X509Certificate)CertificateFactory.getInstance("X.509")
                .generateCertificate(new ByteArrayInputStream(encoded));
        cert.checkValidity();
        cert.verify(pair.getPublic());
        store.setKeyEntry("dragon",pair.getPrivate(),password,new X509Certificate[]{cert});
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        store.store(out,password);
        return out.toByteArray();
    }
    static boolean supportsJks() {
        try {KeyStore.getInstance("JKS");return true;}
        catch(KeyStoreException e){return false;}
    }
    static DragonSigning verifyCopy(byte[] original,InputStream input,char[] pass) throws Exception {
        if(input==null) throw new IOException("Файл недоступен для проверки");
        try(DataInputStream in=new DataInputStream(input)) {
            byte[] data=new byte[original.length];
            try {
                in.readFully(data);
                if(in.read()!=-1 || !Arrays.equals(data,original)) throw new IOException("Сохранённый файл отличается");
                return DragonSigning.open(data,pass);
            } finally {Arrays.fill(data,(byte)0);}
        }
    }
}
