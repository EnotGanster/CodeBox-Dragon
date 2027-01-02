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
        if(path.equals("app/src/main/cpp/CMakeLists.txt")||path.equals("gradle.properties"))return path;
        if(!path.matches("([A-Za-z0-9_-]+/)*[A-Za-z0-9_-][A-Za-z0-9_.-]*[.](java|kt|kts|xml|gradle|md|pro|toml|cpp|hpp|h|c|cmake)") ||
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
    String[][] recentRuns()throws Exception{
        JSONArray runs=new JSONObject(get("/actions/runs?per_page=20&branch="+URLEncoder.encode(branch,"UTF-8"))).getJSONArray("workflow_runs");
        String[][] list=new String[runs.length()][2];
        for(int i=0;i<runs.length();i++){JSONObject row=runs.getJSONObject(i);
            list[i][0]=row.optString("name")+" #"+row.getLong("run_number")+" · "+(row.isNull("conclusion")?row.getString("status"):row.getString("conclusion"));
            list[i][1]=Long.toString(row.getLong("id"));}
        return list;
    }
    String latest()throws Exception{return new JSONObject(get("/releases/latest")).getString("tag_name");}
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
    String head()throws Exception{
        return new JSONObject(get("/git/ref/heads/"+branch)).getJSONObject("object").getString("sha");
    }
    String remove(String expected)throws Exception{
        if(branch.equals(new JSONObject(get("")).getString("default_branch"))||!head().equals(expected))
            throw new IOException("GitHub HTTP 409 · Основная ветка или новый коммит");
        api("/git/refs/heads/"+branch,"DELETE",null,false);
        return "Ветка удалена · "+branch;
    }
    static class Source {
        final String sha,text;
        Source(String sha,String text){this.sha=sha;this.text=text;}
    }
    void requirePrivate()throws Exception{
        if(!"private".equals(new JSONObject(get("")).optString("visibility")))
            throw new IOException("Dragon · Журнал можно отправить только в приватный репозиторий");
    }
    Source read(String path)throws Exception{return readAt(path,branch);}
    Source readAt(String path,String ref)throws Exception{
        checkBranch(ref);
        String raw=api("/contents/"+source(path)+"?ref="+ref,"GET",null,true);
        if(raw==null)return new Source(null,"");
        JSONObject obj=new JSONObject(raw);
        if(!"file".equals(obj.getString("type"))||obj.getInt("size")>131072||!"base64".equals(obj.getString("encoding")))
            throw new IOException("Dragon · Допускаются текстовые файлы до 128 КиБ");
        byte[] bytes=Base64.getMimeDecoder().decode(obj.getString("content"));
        String content=UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString();
        if(content.indexOf(0)>=0)throw new IOException("Dragon · Не текстовый файл");
        return new Source(obj.getString("sha"),content);
    }
    JSONArray artifacts()throws Exception{
        return new JSONObject(get("/actions/artifacts?per_page=50")).getJSONArray("artifacts");
    }
    static URL artifactUrl(String location)throws IOException{
        if(location==null)throw new IOException("Нет адреса");
        URL url=new URL(location);
        String host=url.getHost();
        if(!"https".equals(url.getProtocol())||url.getUserInfo()!=null||url.getPort()!=-1||
            !(host.endsWith(".blob.core.windows.net")||host.endsWith(".actions.githubusercontent.com")||
              host.equals("objects.githubusercontent.com")||host.equals("release-assets.githubusercontent.com")))
            throw new IOException("Недопустимый адрес артефакта");
        return url;
    }
    File artifact(File cache,long id,String digest)throws Exception{
        HttpsURLConnection c=connect("/actions/artifacts/"+id+"/zip","GET",null);
        File target=File.createTempFile("actions-"+id+"-",".zip",cache);
        boolean ok=false;
        try{
            int code=c.getResponseCode();
            if(code!=302)throw error(code);
            URL external=artifactUrl(c.getHeaderField("Location"));
            DragonGitHub.download(external,target);
            if(digest.startsWith("sha256:")&&!digest.substring(7).equalsIgnoreCase(DragonPatch.hash(target)))
                throw new IOException("Dragon · Контрольная сумма не совпала");
            ok=true;return target;
        }finally{c.disconnect();if(!ok)target.delete();}
    }
    static void tag(String tag)throws IOException{
        if(!tag.matches("[a-zA-Z0-9][a-zA-Z0-9_.-]{0,79}")||tag.contains("..")||tag.endsWith(".")||tag.endsWith(".lock"))
            throw new IOException("Dragon · Проверьте тег релиза");
    }
    long draft(String tag,File apk,String expected)throws Exception{
        tag(tag);
        if(!expected.equals(DragonPatch.hash(apk)))throw new IOException("Dragon · APK изменился");
        String commit=head();
        JSONObject payload=new JSONObject().put("tag_name",tag).put("target_commitish",commit).put("name",tag).put("draft",true);
        JSONObject release=new JSONObject(api("/releases","POST",payload,false));
        if(!release.getBoolean("draft"))throw new IOException("Ожидался черновик");
        long id=release.getLong("id");
        URL url=new URL("https://uploads.github.com/repos/"+repo+"/releases/"+id+"/assets?name="+URLEncoder.encode(apk.getName(),"UTF-8"));
        HttpsURLConnection c=(HttpsURLConnection)url.openConnection();
        try{
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(120000);
            c.setRequestMethod("POST");c.setRequestProperty("Authorization","Bearer "+token);
            c.setRequestProperty("User-Agent","CodeBox-Dragon");c.setRequestProperty("Content-Type","application/vnd.android.package-archive");
            c.setDoOutput(true);
            try(FileInputStream in=new FileInputStream(apk)){
                c.setFixedLengthStreamingMode(in.getChannel().size());
                try(OutputStream out=c.getOutputStream()){
                    byte[] buffer=new byte[65536];int n;
                    while((n=in.read(buffer))!=-1)out.write(buffer,0,n);
                }
            }
            if(c.getResponseCode()!=201)throw error(c.getResponseCode());
            return id;
        }catch(IOException e){throw new IOException("Dragon · Черновик создан, загрузку APK проверьте в Releases");}
        finally{c.disconnect();}
    }
    static final class Batch {
        final File root;final String base;
        final java.util.Map<String,String> text=new java.util.LinkedHashMap<>();
        Batch(File root,String base,String entries)throws IOException{
            this.root=root;this.base=base;
            int size=0;
            for(String entry:entries.split("\n")){
                if(entry.trim().isEmpty())continue;
                String path=source(entry.trim());
                File f=DragonMobileCodeEditor.validateFile(root,new File(root,path));
                if(f.length()>131072||text.size()>=12||(size+=f.length())>524288)
                    throw new IOException("Dragon · До 12 файлов по 128 КиБ и до 512 КиБ в сумме");
                String value=UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(java.nio.file.Files.readAllBytes(f.toPath()))).toString();
                if(value.indexOf(0)>=0||text.put(path,value)!=null)throw new IOException("Dragon · Повтор имени или двоичный файл");
            }
            if(text.isEmpty())throw new IOException("Dragon · Укажите пути к файлам");
        }
        void verify()throws IOException{
            for(String path:text.keySet()){
                File f=DragonMobileCodeEditor.validateFile(root,new File(root,path));
                if(f.length()>131072||!java.util.Arrays.equals(text.get(path).getBytes(UTF_8),java.nio.file.Files.readAllBytes(f.toPath())))
                    throw new IOException("Dragon · Локальный файл изменился");
            }
        }
    }
    String push(Batch batch,String message)throws Exception{
        batch.verify();
        if(!batch.base.equals(head()))throw error(409);
        String tree=new JSONObject(get("/git/commits/"+batch.base)).getJSONObject("tree").getString("sha");
        JSONArray items=new JSONArray();
        for(String path:batch.text.keySet())
            items.put(new JSONObject().put("path",path).put("mode","100644").put("type","blob").put("content",batch.text.get(path)));
        JSONObject revision=new JSONObject(api("/git/trees","POST",new JSONObject().put("base_tree",tree).put("tree",items),false));
        JSONObject data=new JSONObject().put("message",message).put("tree",revision.getString("sha")).put("parents",new JSONArray().put(batch.base));
        String sha=new JSONObject(api("/git/commits","POST",data,false)).getString("sha");
        if(!batch.base.equals(head()))throw error(409);
        api("/git/refs/heads/"+branch,"PATCH",new JSONObject().put("sha",sha).put("force",false),false);
        return "Отправлено файлов "+batch.text.size()+"\nКоммит "+sha;
    }
    String publish(long id,String tag,String digest)throws Exception{
        JSONObject draft=new JSONObject(get("/releases/"+id));
        JSONArray files=draft.getJSONArray("assets");
        if(!draft.getBoolean("draft")||!tag.equals(draft.getString("tag_name"))||files.length()!=1||
            !"sha256:".concat(digest).equalsIgnoreCase(files.getJSONObject(0).optString("digest"))||
            !"uploaded".equals(files.getJSONObject(0).getString("state")))throw new IOException("Dragon · Проверьте состав и SHA-256 черновика на GitHub");
        JSONObject published=new JSONObject(api("/releases/"+id,"PATCH",new JSONObject().put("draft",false),false));
        return "Релиз опубликован\n"+published.getString("html_url");
    }
}
