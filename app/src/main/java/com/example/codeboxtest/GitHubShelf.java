package com.example.codeboxtest;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.security.keystore.*;
import android.widget.*;
import java.io.*;
import java.net.URL;
import java.security.KeyStore;
import java.util.Base64;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;
import static java.nio.charset.StandardCharsets.UTF_8;

final class GitHubShelf {
    private final DragonStudio s;
    private final Activity a;
    private final SharedPreferences prefs;
    private static final String KEY="dragon.github.v1";
    GitHubShelf(DragonStudio studio){
        s=studio;a=s.a;prefs=a.getSharedPreferences("github-local",0);
    }
    private static KeyStore store() throws Exception {
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);return ks;
    }
    private static SecretKey key(boolean create)throws Exception {
        SecretKey k=(SecretKey)store().getKey(KEY,null);
        if(k!=null)return k;
        if(!create)throw new IOException();
        KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(KEY,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return g.generateKey();
    }
    private void save(String login,String token)throws Exception{
        SharedPreferences.Editor e=prefs.edit().clear().putString("login",login);
        if(!token.isEmpty()){
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key(true));
            e.putString("secret",Base64.getEncoder().encodeToString(c.doFinal(token.getBytes(UTF_8))))
             .putString("iv",Base64.getEncoder().encodeToString(c.getIV()));
        }
        if(!e.commit())throw new IOException();
    }
    String credential()throws Exception{
        if(!prefs.contains("secret"))return "";
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,Base64.getDecoder().decode(prefs.getString("iv",""))));
        return new String(c.doFinal(Base64.getDecoder().decode(prefs.getString("secret",""))),UTF_8);
    }
    private static String get(String route,String token)throws Exception{
        HttpsURLConnection c=(HttpsURLConnection)new URL("https://api.github.com"+route).openConnection();
        try{
            c.setConnectTimeout(15000);c.setReadTimeout(30000);c.setUseCaches(false);c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent","CodeBox-Dragon");
            c.setRequestProperty("Accept","application/vnd.github+json");
            if(!token.isEmpty())c.setRequestProperty("Authorization","Bearer "+token);
            int status=c.getResponseCode();
            if(status!=200)throw new IOException("GitHub "+status+" · "+(status==401?"Обновите токен":status==404?"Проверьте логин":"Проверьте права и лимит запросов"));
            try(InputStream in=c.getInputStream();ByteArrayOutputStream b=new ByteArrayOutputStream()){
                byte[] buf=new byte[8192];int n;
                while((n=in.read(buf))!=-1){if(b.size()+n>4194304)throw new IOException();b.write(buf,0,n);}
                return b.toString("UTF-8");
            }
        }finally{c.disconnect();}
    }
    void open(){
        if(prefs.contains("login"))load(null,null,1);else setup();
    }
    private void setup(){
        LinearLayout box=s.box(true);s.pad(box,18,6);
        EditText login=new EditText(a),token=new EditText(a);
        login.setSingleLine();login.setHint("Логин GitHub");login.setText(prefs.getString("login",""));
        token.setSingleLine();token.setHint("Токен для закрытых проектов");token.setInputType(129);
        token.setSaveEnabled(false);token.setImportantForAutofill(8);
        box.addView(s.text("Открытые проекты — только логин. Для своих закрытых репозиториев вставьте токен вместо логина. Dragon запомнит его в зашифрованном виде.",14,DragonStudio.T,false));
        box.addView(login);box.addView(token);
        box.addView(s.button("Создать токен на GitHub ↗",DragonStudio.L,v->{
            try{a.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/settings/personal-access-tokens/new")));}
            catch(Exception ex){s.error(ex);}
        }),-1,s.d(48));
        box.addView(s.text("Для загрузки выберите нужные репозитории и Contents → Read-only. Пароль вводить не нужно.",13,DragonStudio.T,false));
        ScrollView scroll=new ScrollView(a);scroll.addView(box);
        AlertDialog d=new AlertDialog.Builder(a).setTitle("Подключить GitHub").setView(scroll)
            .setNeutralButton("По ссылке",(x,i)->s.publicLink()).setNegativeButton("Назад",null)
            .setPositiveButton("Открыть",null).create();
        d.getWindow().addFlags(8192);d.setOnDismissListener(x->token.getText().clear());d.show();
        d.getButton(-1).setOnClickListener(v->{
            String id=login.getText().toString().trim(),t=token.getText().toString().trim();
            if(t.isEmpty()&&!id.matches("[A-Za-z0-9][A-Za-z0-9-]{0,38}")){login.setError("Укажите логин");return;}
            if(!t.isEmpty()&&!t.matches("github_pat_[A-Za-z0-9_]{20,490}|ghp_[A-Za-z0-9]{30,100}")){token.setError("Нужен персональный токен GitHub");return;}
            d.dismiss();load(id,t,1);
        });
    }
    private void load(String id,String input,int page){
        DragonProgress wait=DragonProgress.open(a,"Загружаю репозитории…");
        new Thread(()->{
            try{
                String t=input==null?credential():input;
                String user=id==null?prefs.getString("login",""):id;
                if(input!=null&&!t.isEmpty())user=new JSONObject(get("/user",t)).getString("login");
                String route=t.isEmpty()?"/users/"+user+"/repos":"/user/repos";
                JSONArray rows=new JSONArray(get(route+"?sort=updated&direction=desc&per_page=30&page="+page,t));
                if(input!=null)save(user,t);
                final String title=user;
                a.runOnUiThread(()->{if(!a.isDestroyed()&&!a.isFinishing()){wait.dismiss();list(title,rows,t,page);}});
            }catch(Exception e){
                String msg=e instanceof IOException&&String.valueOf(e.getMessage()).startsWith("GitHub ")?e.getMessage():"Проверьте подключение к сети или подключите аккаунт заново.";
                a.runOnUiThread(()->{if(!a.isDestroyed()&&!a.isFinishing()){wait.dismiss();
                    new AlertDialog.Builder(a).setTitle("GitHub").setMessage(msg).setPositiveButton("Настроить",(d,i)->setup())
                        .setNeutralButton("Отключить",(d,i)->disconnect()).setNegativeButton("Закрыть",null).show();}});
            }
        },"GitHubShelf").start();
    }
    private void disconnect(){
        prefs.edit().clear().apply();
        try{store().deleteEntry(KEY);}catch(Exception ignored){}
        Toast.makeText(a,"Данные подключения удалены с устройства",Toast.LENGTH_LONG).show();
    }
    private void list(String login,JSONArray rows,String token,int page){
        String[] labels=new String[rows.length()];
        for(int i=0;i<labels.length;i++){
            JSONObject r=rows.optJSONObject(i);
            labels[i]=r==null?"—":r.optString("full_name")+"\n"+r.optString("default_branch")+(r.optBoolean("private")?" · закрытый":"");
        }
        AlertDialog.Builder b=new AlertDialog.Builder(a).setTitle(login+" · "+(token.isEmpty()?"открытые":"GitHub")+" · "+page);
        if(labels.length==0)b.setMessage("На этой странице нет проектов.");
        else b.setItems(labels,(d,i)->{
            try{
                JSONObject row=rows.getJSONObject(i);
                DragonRemote remote=new DragonRemote(row.getString("full_name"),row.getString("default_branch"),token);
                choose(remote);
            }catch(Exception e){s.error(e);}
        });
        if(page>1)b.setNegativeButton("Назад",(d,i)->load(null,null,page-1));
        if(labels.length==30)b.setPositiveButton("Далее",(d,i)->load(null,null,page+1));
        b.setNeutralButton("Меню",(d,i)->new AlertDialog.Builder(a).setTitle("GitHub").setItems(
            new String[]{"Сменить подключение","По ссылке","Ветки и отправка","Отключить на устройстве"},(x,k)->{
                if(k==0)setup();else if(k==1)s.publicLink();else if(k==2)new DragonRemotePanel(s).open();else disconnect();
            }).show()).show();
    }
    static String localName(String repo,File base){
        String n=repo.substring(repo.indexOf('/')+1).replaceAll("[^a-zA-Z0-9_]","_");
        if(!n.matches("[A-Za-z].*"))n="App_"+n;
        n=n.substring(0,Math.min(42,n.length()));
        String result=n;
        for(int i=2;new File(base,result).exists();i++)result=n+"_"+i;
        return result;
    }
    private void choose(DragonRemote remote){
        EditText name=new EditText(a);name.setSingleLine();
        name.setText(localName(remote.repo,new File(a.getFilesDir(),"projects")));
        new AlertDialog.Builder(a).setTitle(remote.repo).setMessage("Ветка "+remote.branch+" · новая копия на устройстве").setView(name)
            .setPositiveButton("Открыть в Dragon",(d,i)->s.transfer(null,null,name.getText().toString().trim(),null,remote))
            .setNeutralButton("Другие ветки",(d,i)->new DragonRemotePanel(s).selected(remote.repo,remote.branch,name.getText().toString().trim()))
            .setNegativeButton("Отмена",null).show();
    }
}
