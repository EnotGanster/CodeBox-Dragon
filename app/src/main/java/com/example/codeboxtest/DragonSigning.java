package com.example.codeboxtest;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.widget.*;
import java.io.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.util.*;

final class DragonSigning {
    static final int PICK=7482;
    private static final String STORE="dragon-signing-v1";
    private static final Map<String,DragonSigning> keys=new HashMap<>();
    final PrivateKey key;
    final X509Certificate cert;
    final String fingerprint;

    private DragonSigning(PrivateKey key,X509Certificate cert) throws Exception {
        this.key=key;
        this.cert=cert;
        cert.checkValidity();
        if(!"RSA".equalsIgnoreCase(key.getAlgorithm())) throw new IOException("Требуется ключ RSA");
        StringBuilder text=new StringBuilder();
        for(byte b:MessageDigest.getInstance("SHA-256").digest(cert.getEncoded()))
            text.append(Integer.toHexString((b&255)+256).substring(1));
        fingerprint=text.toString();
    }

    static synchronized DragonSigning select(Context app,String project,String alias,StringBuilder log) throws Exception {
        String expected=app.getSharedPreferences(STORE,0).getString(project,null);
        if(expected!=null) {
            DragonSigning current=keys.get(project);
            if(current==null || !expected.equals(current.fingerprint))
                throw new IOException("Откройте ключ проекта. Удерживайте «Подготовить и проверить ключи» в настройках подписи.");
            current.cert.checkValidity();
            log.append("Переносимый ключ проекта: ").append(expected).append('\n');
            return current;
        }
        KeyStore store=DragonKeys.ensure(alias);
        log.append("AndroidKeyStore: ").append(alias).append('\n');
        return new DragonSigning((PrivateKey)store.getKey(alias,null),(X509Certificate)store.getCertificate(alias));
    }

    static DragonSigning open(byte[] data,char[] pass) throws Exception {
        if(pass.length==0 || data.length<4) throw new IOException("Требуется пароль");
        String type=data[0]==(byte)0xfe && data[1]==(byte)0xed?"JKS":"PKCS12";
        KeyStore ks=KeyStore.getInstance(type);
        ks.load(new ByteArrayInputStream(data),pass);
        Enumeration<String> aliases=ks.aliases();
        DragonSigning found=null;
        while(aliases.hasMoreElements()) {
            String name=aliases.nextElement();
            if(!ks.isKeyEntry(name)) continue;
            if(found!=null) throw new IOException("Нужен один ключ RSA");
            found=new DragonSigning((PrivateKey)ks.getKey(name,pass),(X509Certificate)ks.getCertificate(name));
        }
        if(found==null) throw new IOException("Нет ключа");
        byte[] probe=new byte[32];
        new SecureRandom().nextBytes(probe);
        Signature sig=Signature.getInstance("SHA256withRSA");
        sig.initSign(found.key);
        sig.update(probe);
        byte[] signed=sig.sign();
        sig.initVerify(found.cert);
        sig.update(probe);
        if(!sig.verify(signed)) throw new IOException("Ключ не соответствует сертификату");
        return found;
    }

    static void choose(Activity a) {
        SharedPreferences prefs=a.getSharedPreferences(STORE,0);
        String[] bound=prefs.getAll().keySet().toArray(new String[0]);
        if(bound.length==0) { pick(a);return; }
        new AlertDialog.Builder(a).setTitle("Ключ проекта")
          .setPositiveButton("Открыть контейнер",(v,w)->pick(a))
          .setNeutralButton("Вернуть встроенный",(v,w)->{
            new AlertDialog.Builder(a).setTitle("Вернуть AndroidKeyStore для проекта")
              .setItems(bound,(dialog,i)->{
                String project=bound[i];
                new AlertDialog.Builder(a).setTitle(project)
                  .setMessage("Смена сертификата может помешать обновлению ранее установленного приложения.")
                  .setNegativeButton("Отмена",null).setPositiveButton("Сменить",(x,y)->{
                    synchronized(DragonSigning.class) {
                        if(prefs.edit().remove(project).commit()) keys.remove(project);
                    }
                  }).show();
              }).show();
          }).setNegativeButton("Отмена",null).show();
    }

    private static void pick(Activity a) {
        try {
            a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),PICK);
        } catch(ActivityNotFoundException e) { Toast.makeText(a,"Нет файлового менеджера",1).show(); }
    }

    static void load(Activity a,Uri uri) {
        if(uri==null || !"content".equals(uri.getScheme())) return;
        EditText password=new EditText(a);
        password.setInputType(129);
        password.setSaveEnabled(false);
        password.setImportantForAutofill(8);
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle("Пароль контейнера RSA")
          .setView(password).setNegativeButton("Отмена",null).setPositiveButton("Открыть",(v,w)->{
            char[] pass=new char[password.length()];
            password.getText().getChars(0,pass.length,pass,0);
            password.setText("");
            new Thread(()->{
                byte[] buf=new byte[1024*1024+1];
                byte[] data=null;
                try(InputStream in=a.getContentResolver().openInputStream(uri)) {
                    int length=0,n;
                    while(length<buf.length && (n=in.read(buf,length,buf.length-length))>0) length+=n;
                    if(length==buf.length) throw new IOException("Размер");
                    data=Arrays.copyOf(buf,length);
                    DragonSigning result=open(data,pass);
                    a.runOnUiThread(()->result.assign(a));
                } catch(Exception e) {
                    a.runOnUiThread(()->Toast.makeText(a,"Проверьте пароль и формат. Нужен один RSA-ключ в PKCS12 до 1 МиБ.",1).show());
                } finally {
                    Arrays.fill(pass,'\0');
                    Arrays.fill(buf,(byte)0);
                    if(data!=null) Arrays.fill(data,(byte)0);
                }
            },"DragonKeyRead").start();
          }).create();
        dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
    }

    private void assign(Activity a) {
        if(a.isDestroyed() || a.isFinishing()) return;
        String[] projects=new File(a.getFilesDir(),"projects").list((dir,name)->
            name.matches("[A-Za-z][A-Za-z0-9_]{0,49}") && new File(dir,name).isDirectory());
        if(projects==null || projects.length==0) {Toast.makeText(a,"Сначала откройте проект",1).show();return;}
        Arrays.sort(projects);
        new AlertDialog.Builder(a).setTitle("Проект для подписи APK и AAB").setItems(projects,(dlg,i)->{
            String name=projects[i];
            SharedPreferences prefs=a.getSharedPreferences(STORE,0);
            new AlertDialog.Builder(a).setTitle(name).setMessage("SHA-256 сертификата\n"+fingerprint+
                "\nПосле перезапуска потребуется снова открыть контейнер. Смена сертификата может помешать обновлению.")
              .setPositiveButton("Привязать",(v,w)->{
                  synchronized(DragonSigning.class) {
                      if(prefs.edit().putString(name,fingerprint).commit()) keys.put(name,this);
                      else Toast.makeText(a,"Ошибка записи",1).show();
                  }
              }).setNegativeButton("Отмена",null).show();
        }).show();
    }
}
