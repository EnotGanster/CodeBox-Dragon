package com.example.codeboxtest;

import android.app.AlertDialog;
import android.widget.Toast;
import java.io.*;
import java.util.*;
import org.json.*;
import static java.nio.charset.StandardCharsets.UTF_8;

final class DragonPilot {
    private final DragonAI ui;
    private final MainActivity a;
    private final DragonCycle cycle=new DragonCycle();
    private final List<String> paths;
    private DragonChanges approved;
    private final String goal;
    private final boolean auto;
    private final int generation;
    private boolean active(){return generation==a.backgroundGeneration&&!cycle.stopped&&!a.isDestroyed()&&!a.isFinishing()&&ui.dialog.isShowing();}
    DragonPilot(DragonAI owner,boolean auto){
        ui=owner;a=ui.a;generation=a.backgroundGeneration;this.auto=auto;
        paths=new ArrayList<>(ui.selected);
        goal=ui.withNotes(ui.question.getText().toString().trim());
    }
    void begin(){
        if(ui.token.isEmpty()){ui.settings();return;}
        if(paths.isEmpty()){ui.fail("Выберите исходники для исправления.");return;}
        if(auto)for(String path:paths)if(!path.endsWith(".java")){ui.fail("Для автопилота выберите только Java.");return;}
        if(goal.length()>3700){ui.fail("Сократите задачу вместе с заметкой до 3700 символов.");return;}
        ui.job(()->{
            approved=new DragonChanges(ui.root,paths);
            return payload(approved,"");
        },preview->{
            AlertDialog d=new AlertDialog.Builder(a).setTitle(auto?"Разрешить автопилот?":"Цикл с проверкой")
                .setMessage("Сначала сборка APK. При ошибке до двух платных запросов на "+ui.endpoint+
                ". Передаются выбранные файлы с последующими изменениями и очищенный журнал каждой ошибки. В журнале могут остаться личные данные."+
                (auto?"\n\nПравки Java записываются без повторного подтверждения. Перед записью создаётся копия. Даже при неудаче изменения останутся в проекте. Проверьте код перед установкой.":
                "\n\nКаждый запрос и правки потребуют подтверждения.")+
                "\n\nДля остановки нажмите «Назад» при сборке или «Стоп» при запросе.\n\n"+preview)
                .setNegativeButton("Отмена",null).setPositiveButton("Начать",(x,i)->{ui.pending=null;build();}).create();
            d.getWindow().addFlags(8192);d.show();
        });
    }
    String payload(DragonChanges batch,String log)throws Exception{
        JSONObject src=new JSONObject();
        for(String path:paths){
            String code=batch.get(path).before;
            if(DragonChanges.SECRET.matcher(code).find())throw new IOException("Возможный секрет · "+path);
            src.put(path,code);
        }
        String json=new JSONObject().put("files",src).put("history",new JSONArray()).put("log",log)
            .put("question","Исправь ошибку сборки минимальными заменами. Если данных мало, верни пустой edits. "+
                (auto?"До трёх непустых замен Java до 2048 символов. ":"")+goal).toString();
        if(json.getBytes(UTF_8).length>184320||log.length()>16000)throw new IOException("Запрос слишком большой. Выберите меньше файлов.");
        if(DragonChanges.SECRET.matcher(json).find())throw new IOException("Возможный секрет в данных");
        return json;
    }
    void build(){
        if(!active())return;
        if(a.editorVisible()||DragonStudio.running.get()){ui.fail("Закройте редактор и дождитесь завершения сборки.");return;}
        try{
            if(DragonBuildWindow.usesKotlin(ui.root))throw new IOException("Локальная сборка доступна для Java");
            if(!new DragonResume(a.getFilesDir()).pending(false).isEmpty())throw new IOException("Сначала завершите очередь APK");
        }catch(Exception e){ui.fail(e.getMessage());return;}
        ui.record((auto?"Автопилот":"Проверка")+" · сборка "+(cycle.attempts+1));
        new DragonBuildWindow(a,ui.root,true).runCycle(this::completed);
    }
    void completed(boolean ok,boolean interrupted,String report){
        if(!active())return;
        String log=DragonChanges.cleanReport(a.getFilesDir(),report);
        String reason=cycle.finish(ok,interrupted,log);
        if(reason!=null){
            ui.record(reason);
            Toast.makeText(a,reason,Toast.LENGTH_LONG).show();
            if(!ok&&!interrupted)ui.fail(reason+"\n\n"+log);
            return;
        }
        ui.record("Ошибка сборки · запрос "+cycle.attempts+" из 2");
        ui.job(()->{
            DragonChanges batch=new DragonChanges(ui.root,paths);
            cycle.verify(approved,batch);
            String json=payload(batch,log);
            return (Runnable)()->{
                if(!active())return;
                if(auto){send(batch,json);return;}
                AlertDialog d=new AlertDialog.Builder(a).setTitle("Проверить запрос · "+cycle.attempts+"/2")
                    .setMessage(json).setNegativeButton("Стоп",null)
                    .setPositiveButton("Отправить",(x,i)->send(batch,json)).create();
                d.getWindow().addFlags(8192);d.show();
            };
        },Runnable::run);
    }
    void send(DragonChanges batch,String json){
        if(!active())return;
        String host=ui.endpoint,token=ui.token;
        DragonExchange exchange=new DragonExchange();
        AlertDialog wait=new AlertDialog.Builder(a).setTitle("Dragon AI · "+cycle.attempts+"/2")
            .setMessage("Анализ ошибки. Остановка отменит применение ответа.")
            .setCancelable(false).setNegativeButton("Стоп",null).show();
        Runnable cancel=()->{
            exchange.cancel();
            a.cancelPilotRequest=null;
            ui.record(cycle.stop("Запрос остановлен"));
            wait.dismiss();
        };
        a.cancelPilotRequest=cancel;
        wait.getButton(-2).setOnClickListener(v->cancel.run());
        new Thread(()->{
            try{
                JSONObject result=new JSONObject(DragonAI.request(host,token,json,exchange));
                String answer=result.getString("answer");
                JSONArray edits=result.getJSONArray("edits");
                if(answer.length()>12000||edits.length()>(auto?3:12))throw new IOException("Превышен лимит правок или ответа");
                for(int i=0;i<edits.length();i++){
                    JSONObject edit=edits.getJSONObject(i);
                    String path=edit.getString("path"),before=edit.getString("before"),after=edit.getString("after");
                    if(auto)DragonCycle.checkAuto(path,before,after);
                    batch.replace(path,before,after);
                }
                approved=batch;
                boolean empty=batch.diff().isEmpty();
                a.runOnUiThread(()->{
                    if(a.cancelPilotRequest==cancel)a.cancelPilotRequest=null;
                    if(!active())return;
                    wait.dismiss();
                    ui.chat.setText(answer);
                    ui.scroll.scrollTo(0,0);
                    if(empty){ui.record(cycle.stop("Нет правок"));ui.fail(answer);return;}
                    if(auto)save(batch);
                    else DragonAI.review(a,batch,null,()->{ui.record("Правки подтверждены и сохранены");build();});
                });
            }catch(Exception e){
                a.runOnUiThread(()->{
                    if(a.cancelPilotRequest==cancel)a.cancelPilotRequest=null;
                    if(!active())return;
                    wait.dismiss();ui.record(cycle.stop("Ошибка запроса или проверки правок"));
                    ui.fail(e instanceof IOException?e.getMessage():"Неверный ответ сервера");
                });
            }
        },"DragonPilot").start();
    }
    void save(DragonChanges batch){
        // Only commit while the user is still in the originating session.
        ui.scroll.postDelayed(()->{
            if(!active())return;
            if(ui.dialog.getWindow().getDecorView().hasWindowFocus())write(batch);
            else ui.record(cycle.stop("Автопилот остановлен вне окна"));
        },350);
    }
    void write(DragonChanges batch){
        if(!active()||a.editorVisible())return;
        if(!DragonStudio.running.compareAndSet(false,true)){DragonCenter.busy(a);return;}
        ui.job(()->{
            try{return batch.apply(a.getFilesDir());}
            finally{DragonStudio.running.set(false);}
        },copy->{ui.record("Правки сохранены · "+copy.getName());build();});
    }
}
