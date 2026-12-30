package com.example.codeboxtest;
import java.io.File;
import com.android.apksig.ApkVerifier;
public class SignatureMatrix {
    public static void main(String[] args)throws Exception{
        for(int api=26;api<=36;api++){
            ApkVerifier.Result result=new ApkVerifier.Builder(new File(args[0])).setMinCheckedPlatformVersion(api).setMaxCheckedPlatformVersion(api).build().verify();
            if(!result.isVerified())throw new Exception("API "+api+" "+result.getErrors());
            System.out.println("PASS signature policy API "+api);
        }
    }
}
