package com.example.codeboxtest;

import java.io.*;
import java.net.*;
import java.util.Base64;
import org.json.*;
import javax.net.ssl.HttpsURLConnection;
import static java.nio.charset.StandardCharsets.UTF_8;

final class DragonRemote {
    final String repo, branch;
    private final String token;
    DragonRemote(String repo,String branch,String token) throws IOException {
        if(!repo.matches("[A-Za-z0-9][A-Za-z0-9-]{0,38}/[A-Za-z0-9_][A-Za-z0-9_.-]{0,99}"))
            throw new IOException("Введите владельца и репозиторий в формате owner/repo");
        checkBranch(branch);
        if(!token.isEmpty()&&!token.matches("[A-Za-z0-9_]{10,512}"))throw new IOException("Проверьте токен GitHub");
        this.repo=repo; this.branch=branch; this.token=token;
    }
    static void checkBranch(String value)throws IOException {
        if(!value.matches("[A-Za-z0-9_][A-Za-z0-9_./-]{0,199}") || value.contains("..") ||
            value.contains("/.") || value.contains("//") || value.endsWith("/") || value.endsWith(".") ||
            value.endsWith(".lock") || value.contains(".lock/")) throw new IOException("Недопустимая ветка");
    }
    static String module(String value)throws IOException {
        if(!value.matches("[A-Za-z0-9_-]+(:[A-Za-z0-9_-]+)*")||value.length()>150)
            throw new IOException("Модуль Gradle, например app или mobile:app");
        return value;
    }
    static String source(String path)throws IOException {
        if(path.equals(".github/workflows/dragon-build.yml"))return path;
        if(!path.matches("([A-Za-z0-9_-]+/)*[A-Za-z0-9_-][A-Za-z0-9_.-]*[.](java|kt|kts|xml|gradle|md|pro)") ||
            path.contains("..") || path.length()>400)throw new IOException("Укажите путь исходного файла относительно корня проекта");
        return path;
    }
    static URL redirect(String location)throws IOException {
        if(location==null)throw new IOException("GitHub не вернул адрес архива");
        URL url=new URL(location);
        if(!"https".equals(url.getProtocol()) || !"codeload.github.com".equals(url.getAuthority()))
            throw new IOException("Недопустимый адрес архива");
        return url;
    }
    private HttpsURLConnection connect(String path,String verb,JSONObject body)throws IOException {
        HttpsURLConnection c=(HttpsURLConnection)new URL("https://api.github.com/repos/"+repo+path).openConnection();
        c.setInstanceFollowRedirects(false); c.setUseCaches(false);
        c.setConnectTimeout(15000);c.setReadTimeout(45000);
        c.setRequestMethod(verb);
        c.setRequestProperty("User-Agent","CodeBox-Dragon");
        c.setRequestProperty("Accept","application/vnd.github+json");
        if(!token.isEmpty())c.setRequestProperty("Authorization","Bearer "+token);
        if(body!=null){
            c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");
            try(OutputStream out=c.getOutputStream()){out.write(body.toString().getBytes(UTF_8));}
        }
        return c;
    }
    private IOException error(int status){
        return new IOException("GitHub HTTP "+status+" · "+(status==409||status==422?"Ветка, файл или параметры изменились. Проверьте перед повтором.":"Проверьте доступ, имя ветки и права токена."));
    }
    private String api(String path,String verb,JSONObject body,boolean missing)throws IOException{
        HttpsURLConnection c=connect(path,verb,body);
        try{
            int status=c.getResponseCode();
            if(missing && status==404)return null;
            if(status<200||status>=300)throw error(status);
            if(status==204)return "";
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buf=new byte[8192];int n;
                while((n=in.read(buf))!=-1){
                    if(out.size()+n>4194304)throw new IOException("Слишком большой ответ GitHub");
                    out.write(buf,0,n);
                }
                return out.toString("UTF-8");
            }
        }finally{c.disconnect();}
    }
    private String get(String path)throws IOException{return api(path,"GET",null,false);}
    void download(File file)throws IOException{
        HttpsURLConnection c=connect("/zipball/"+branch,"GET",null);
        try{
            int status=c.getResponseCode();
            if(status!=302)throw error(status);
            DragonGitHub.download(redirect(c.getHeaderField("Location")),file);
        }finally{c.disconnect();}
    }
    String branches()throws Exception{
        JSONArray list=new JSONArray(get("/branches?per_page=100"));
        StringBuilder text=new StringBuilder();
        for(int i=0;i<list.length();i++)text.append(list.getJSONObject(i).getString("name")).append('\n');
        return text.toString();
    }
    String create(String name)throws Exception{
        checkBranch(name);
        String sha=new JSONObject(get("/git/ref/heads/"+branch)).getJSONObject("object").getString("sha");
        api("/git/refs","POST",new JSONObject().put("ref","refs/heads/"+name).put("sha",sha),false);
        return "Создана ветка "+name;
    }
    String fileSha(String path)throws Exception{
        String raw=api("/contents/"+source(path)+"?ref="+branch,"GET",null,true);
        return raw==null?null:new JSONObject(raw).getString("sha");
    }
    String commit(String path,byte[] content,String message,String sha)throws Exception{
        if(message.isEmpty())throw new IOException("Введите сообщение коммита");
        JSONObject data=new JSONObject().put("branch",branch).put("message",message)
            .put("content",Base64.getEncoder().encodeToString(content));
        if(sha!=null)data.put("sha",sha);
        String response=api("/contents/"+source(path),"PUT",data,false);
        return "Коммит "+new JSONObject(response).getJSONObject("commit").getString("sha");
    }
    String run(String module,String task)throws Exception{
        if(!task.matches("assembleDebug|assembleRelease|bundleDebug|bundleRelease|testDebugUnitTest|lintDebug|compileDebugKotlin|dependencies"))throw new IOException("Задача Gradle");
        JSONObject inputs=new JSONObject().put("module",module(module)).put("task",task);
        api("/actions/workflows/dragon-build.yml/dispatches","POST",new JSONObject().put("ref",branch).put("inputs",inputs),false);
        return "GitHub принял запрос. Проверьте статус в разделе запусков.";
    }
    String runs()throws Exception{
        JSONArray list=new JSONObject(get("/actions/workflows/dragon-build.yml/runs?per_page=10&branch="+branch)).getJSONArray("workflow_runs");
        StringBuilder text=new StringBuilder();
        for(int i=0;i<list.length();i++){
            JSONObject row=list.getJSONObject(i);
            text.append("#").append(row.getLong("run_number")).append(" · ").append(row.getString("head_sha").substring(0,7))
                .append(" · ").append(row.isNull("conclusion")?row.getString("status"):row.getString("conclusion")).append('\n');
        }
        return list.length()==0?"Запусков пока нет":text.toString();
    }
}
