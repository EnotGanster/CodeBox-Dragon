package com.example.codeboxtest;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.math.BigInteger;
import java.security.*;
import java.security.cert.X509Certificate;
import java.util.Date;
import javax.security.auth.x500.X500Principal;

/** One creation lock shared by startup, manual preparation and both signers. */
final class DragonKeys {
    static final String APK="CodeBox_Dragon_Local_APK_v1", AAB="CodeBox_Dragon_Local_AAB_v1";
    static volatile String lastFailure="";
    static synchronized KeyStore ensure(String alias) throws Exception {
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (!store.containsAlias(alias)) {
            long now=System.currentTimeMillis();
            KeyPairGenerator generator=KeyPairGenerator.getInstance("RSA","AndroidKeyStore");
            generator.initialize(new KeyGenParameterSpec.Builder(alias,
                    KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                    .setKeySize(2048).setDigests(KeyProperties.DIGEST_SHA256)
                    .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                    .setCertificateSubject(new X500Principal(APK.equals(alias)?
                            "CN=CodeBox Dragon Local Signing":"CN=CodeBox Dragon AAB Testing"))
                    .setCertificateSerialNumber(BigInteger.valueOf(now))
                    .setCertificateNotBefore(new Date(now-86400000L))
                    .setCertificateNotAfter(new Date(now+25L*365*86400000L)).build());
            generator.generateKeyPair();
        }
        return store;
    }
    static synchronized void prepare(){
        StringBuilder errors=new StringBuilder();
        for(String alias:new String[]{APK,AAB}){
            try { verify(ensure(alias),alias); }
            catch(Exception e){errors.append(APK.equals(alias)?"APK: ":"AAB: ").append(e).append('\n');}
        }
        lastFailure=errors.toString();
    }
    static synchronized void verify(KeyStore store,String alias) throws Exception {
        Key key=store.getKey(alias,null);
        X509Certificate cert=(X509Certificate)store.getCertificate(alias);
        if(!(key instanceof PrivateKey)||cert==null)throw new KeyStoreException("Ключ недоступен: "+alias);
        cert.checkValidity();
        byte[] test=new byte[32];
        new SecureRandom().nextBytes(test);
        Signature signer=Signature.getInstance("SHA256withRSA");
        signer.initSign((PrivateKey)key);
        signer.update(test);
        Signature verifier=Signature.getInstance("SHA256withRSA");
        verifier.initVerify(cert.getPublicKey());
        verifier.update(test);
        if(!verifier.verify(signer.sign()))throw new SignatureException("Ошибка проверки: "+alias);
    }
}
