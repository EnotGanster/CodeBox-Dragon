package com.example.codeboxtest;

import android.app.*;
import android.content.Intent;
import android.net.Uri;
import android.widget.*;
import java.io.*;
import java.nio.file.Files;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import static java.nio.charset.StandardCharsets.UTF_8;

final class DragonRemotePanel {
    private final DragonStudio studio;
    private final Activity a;
    private final LinearLayout form;
    private AlertDialog dialog;
    private EditText repo,branch,token,project,path,message,module,next;
    private Spinner task;
    private CheckBox remembered;
    void selected(String repository,String ref,String name){
        open(name,false);repo.setText(repository);branch.setText(ref);
    }
    DragonRemotePanel(DragonStudio s){studio=s;a=s.a;form=s.box(true);s.pad(form,15,8);}
    private EditText field(String hint){
        EditText f=new EditText(a);f.setHint(hint);f.setSingleLine();f.setSaveEnabled(false);
        form.addView(f,-1,-2);return f;
    }
    private void label(String title){form.addView(studio.text(title,15,DragonStudio.T,true),-1,-2);}
    private void action(String title,Runnable run){
        form.addView(studio.button(title,DragonStudio.L,v->run.run()),-1,studio.d(47));
        form.addView(new android.view.View(a),1,studio.d(6));
    }
    private String value(EditText f){return f.getText().toString().trim();}
    private void use(Consumer<DragonRemote> fn){
        String secret=value(token);
        if(secret.isEmpty()&&remembered.isChecked()){
            try{secret=new GitHubShelf(studio).credential();}
            catch(Exception ex){showText("Подключите GitHub заново");return;}
        }
        try{fn.accept(new DragonRemote(value(repo),value(branch),secret));}
        catch(IOException e){studio.error(e);}
    }
    private void showText(String text){
        new AlertDialog.Builder(a).setTitle("Dragon").setMessage(text).setPositiveButton("Закрыть",null).show();
    }
    private <T> void work(Callable<T> call,Consumer<T> done){
        DragonProgress wait=DragonProgress.open(a,"Выполняется…");
        new Thread(()->{
            try{
                T result=call.call();
                a.runOnUiThread(()->{if(!a.isDestroyed()){wait.dismiss();done.accept(result);}});
            }catch(Exception e){
                String reason=e instanceof IOException && e.getMessage()!=null && (e.getMessage().startsWith("GitHub HTTP")||e.getMessage().startsWith("Dragon ·"))?
                    e.getMessage():"Не удалось завершить операцию. Проверьте сеть, путь, ветку и права. Перед повтором проверьте результат на GitHub.";
                a.runOnUiThread(()->{if(!a.isDestroyed()){wait.dismiss();showText(reason);}});
            }
        },"DragonRemote").start();
    }
    private void confirm(String title,String details,Runnable fn){
        AlertDialog d=new AlertDialog.Builder(a).setTitle(title).setMessage(details)
            .setNegativeButton("Отмена",null).setPositiveButton("Подтвердить",(x,i)->fn.run()).create();
        d.getWindow().addFlags(8192);d.show();
    }
    private void compare(DragonRemote r){
        String local=value(project),key=value(path),msg=value(message);
        work(()->{
            File root=new ProjectManager(a).findProject(local);
            File f=DragonMobileCodeEditor.validateFile(root,new File(root,DragonRemote.source(key)));
            if(f.length()>131072)throw new IOException("Dragon · Файл больше 128 КиБ");
            byte[] bytes=Files.readAllBytes(f.toPath());
            String left=DragonMobileCodeEditor.decodeUtf8(bytes,DragonMobileCodeEditor.startsWithBom(bytes));
            String stamp=DragonMobileCodeEditor.hash(bytes);
            DragonRemote.Source remote=r.read(key);
            String right=remote.text.startsWith("\ufeff")?remote.text.substring(1):remote.text;
            return (Runnable)()->{
                if(remote.sha!=null&&left.equals(right)){showText("Файлы совпадают");return;}
                AlertDialog.Builder b=new AlertDialog.Builder(a).setTitle(key)
                    .setMessage(r.repo+" · "+r.branch+"\n− На устройстве   + На GitHub\n"+DragonFormat.compare(left,right))
                    .setNegativeButton("Закрыть",null)
                    .setPositiveButton("Отправить",(d,i)->{
                        if(msg.isEmpty()){showText("Укажите сообщение коммита");return;}
                        confirm("Отправить локальный файл?",r.repo+" · "+r.branch+"\n"+key+"\n"+msg+"\n\n"+left,()->work(()->{
                            if(!stamp.equals(DragonMobileCodeEditor.hash(Files.readAllBytes(DragonMobileCodeEditor.validateFile(root,f).toPath()))))
                                throw new IOException("Dragon · Файл изменился. Сравните снова");
                            return r.commit(key,bytes,msg,remote.sha);
                        },this::showText));
                    });
                if(remote.sha!=null)b.setNeutralButton("Получить / объединить",(d,i)->{
                    EditText merged=new EditText(a);merged.setGravity(android.view.Gravity.TOP);merged.setMinLines(4);merged.setMaxLines(11);
                    merged.setSaveEnabled(false);merged.setText(right);
                    AlertDialog edit=new AlertDialog.Builder(a).setTitle("Версия GitHub · можно править").setView(merged)
                        .setNegativeButton("Отмена",null)
                        .setNeutralButton("Оставить мою",(x,y)->showText("Локальный файл не изменён"))
                        .setPositiveButton("Проверить",(x,y)->{
                            String result=merged.getText().toString();
                            if(result.equals(left))return;
                            confirm("Заменить после резервной копии?",key+"\n"+DragonFormat.compare(left,result),()->work(()->{
                                if(!DragonStudio.running.compareAndSet(false,true))throw new IOException("Dragon · Дождитесь окончания операции");
                                try{
                                    if(!remote.sha.equals(r.fileSha(key)))throw new IOException("Dragon · На GitHub новая версия. Сравните снова");
                                    DragonCheckpoint.create(a.getFilesDir(),root);
                                    DragonMobileCodeEditor.commitDraft(root,f,result,stamp,false);
                                    return "Обновлён локальный файл "+key+". Для отправки изменений повторите сравнение.";
                                }finally{DragonStudio.running.set(false);}
                            },this::showText));
                        }).create();
                    edit.getWindow().addFlags(8192);edit.show();
                });
                AlertDialog view=b.create();view.getWindow().addFlags(8192);view.show();
            };
        },Runnable::run);
    }
    private void artifacts(DragonRemote r){
        work(()->{
            org.json.JSONArray items=r.artifacts();
            java.util.ArrayList<String> labels=new java.util.ArrayList<>(),digests=new java.util.ArrayList<>();
            java.util.ArrayList<Long> ids=new java.util.ArrayList<>();
            for(int i=0;i<items.length();i++){
                org.json.JSONObject item=items.getJSONObject(i);
                if(item.optBoolean("expired"))continue;
                long id=item.getLong("id");
                ids.add(id);digests.add(item.optString("digest",""));
                labels.add(item.getString("name")+" · #"+id+"\n"+item.optString("created_at")+" · "+(item.optLong("size_in_bytes")/1024)+" КиБ");
            }
            return (Runnable)()->{
                if(ids.isEmpty()){showText("Доступных архивов нет");return;}
                new AlertDialog.Builder(a).setTitle("Артефакты репозитория · ZIP").setItems(labels.toArray(new String[0]),
                    (d,i)->work(()->r.artifact(a.getCacheDir(),ids.get(i),digests.get(i)),studio::save)).setNegativeButton("Закрыть",null).show();
            };
        },Runnable::run);
    }
    private void bridge(DragonRemote r){
        String name=value(project);
        work(()->{
            File root=new ProjectManager(a).findProject(name);
            java.util.List<String> options=DragonChanges.files(root);
            options.removeIf(key->{try{DragonRemote.source(key);return false;}catch(IOException e){return true;}});
            return (Runnable)()->{
                java.util.Set<String> selection=new java.util.LinkedHashSet<>();
                String pref="bridge:"+name+":"+r.repo+":"+r.branch;
                android.content.SharedPreferences prefs=a.getSharedPreferences("dragon-bridge",0);
                selection.addAll(prefs.getStringSet(pref,java.util.Collections.emptySet()));
                DragonAI.chooseFiles(a,options,selection,()->{
                    if(selection.isEmpty())return;
                    prefs.edit().putStringSet(pref,new java.util.HashSet<>(selection)).apply();
                    work(()->{
                        String head=r.head();
                        DragonChanges plan=new DragonChanges(root,selection);
                        for(String key:selection){
                            DragonRemote.Source file=r.readAt(key,head);
                            if(file.sha==null)throw new IOException("Dragon · В ветке нет файла "+key);
                            plan.set(key,file.text.startsWith("\ufeff")?file.text.substring(1):file.text);
                        }
                        if(!head.equals(r.head()))throw new IOException("Dragon · Ветка обновилась, повторите синхронизацию");
                        return (Runnable)()->{
                            if(plan.diff().isEmpty()){showText("Файлы совпадают · "+head.substring(0,8));return;}
                            confirm("Получить изменения?",r.repo+" · "+r.branch+" · "+head.substring(0,8)+
                                "\nСравните локальные файлы (−) с GitHub (+). При конфликте используйте объединение одного файла.\n\n"+plan.diff(),
                                ()->DragonAI.review(studio.a,plan,dialog::dismiss));
                        };
                    },Runnable::run);
                });
            };
        },Runnable::run);
    }
    private void sendLog(DragonRemote r){
        String name=value(project);
        work(()->{
            File root=new ProjectManager(a).findProject(name);
            r.requirePrivate();
            String key="dragon-reports/"+root.getName()+"-last.md";
            String sha=r.fileSha(key);
            String report="# Dragon · "+root.getName()+"\n\n"+DragonChanges.report(a.getFilesDir(),root);
            return (Runnable)()->confirm("Записать журнал в закрытый репозиторий?",r.repo+" · "+r.branch+"\n"+key+
                "\nПроверьте текст. Отчёт станет доступен читателям репозитория и останется в истории Git.\n\n"+report,()->work(()->{
                    r.requirePrivate();
                    return r.commit(key,report.getBytes(UTF_8),"Dragon · отчёт сборки "+name,sha);
                },this::showText));
        },Runnable::run);
    }
    private void batch(DragonRemote r){
        String name=value(project),msg=value(message);
        if(msg.isEmpty()){showText("Введите сообщение коммита");return;}
        EditText paths=new EditText(a);paths.setHint("По одному пути в строке");paths.setText(value(path));paths.setMinLines(5);
        new AlertDialog.Builder(a).setTitle("Исходники для коммита").setView(paths).setNegativeButton("Отмена",null)
            .setPositiveButton("Сравнить",(dlg,n)->{
                String entries=paths.getText().toString();
                work(()->{
                    DragonRemote.Batch b=new DragonRemote.Batch(new ProjectManager(a).findProject(name),r.head(),entries);
                    StringBuilder changes=new StringBuilder(r.repo+" · "+r.branch+"\n"+msg+"\n");
                    for(String key:b.text.keySet()){
                        DragonRemote.Source old=r.read(key);
                        changes.append("\n").append(key).append("\n").append(DragonFormat.compare(old.text,b.text.get(key))).append("\n");
                    }
                    return (Runnable)()->confirm("Заменить файлы целиком?",changes+"\nПроверьте все файлы на наличие секретов. Большие различия показаны частично.",
                        ()->work(()->r.push(b,msg),this::showText));
                },Runnable::run);
            }).show();
    }
    private void publish(DragonRemote r,String tag){
        String name=value(project);
        work(()->{
            DragonRemote.tag(tag);
            File p=new ProjectManager(a).findProject(name);
            File apk=new File(a.getFilesDir(),"build-output/"+p.getName()+"/"+p.getName()+"-signed.apk");
            if(!apk.isFile()||!apk.getAbsoluteFile().equals(apk.getCanonicalFile()))throw new IOException("Dragon · Сначала соберите APK");
            DragonApkV2Signer.verifySigned(apk);
            String hash=DragonPatch.hash(apk);
            return (Runnable)()->confirm("Загрузить APK в черновик?",r.repo+" · "+r.branch+" · "+tag+"\n"+apk.getName()+"\nSHA-256\n"+hash+
                "\nСверьте локальную сборку с веткой. Публикация потребует отдельного подтверждения.",
                ()->work(()->r.draft(tag,apk,hash),id->new AlertDialog.Builder(a).setTitle("Черновик загружен")
                    .setMessage(r.repo+" · "+tag+"\n"+apk.getName())
                    .setNegativeButton("Оставить черновик",null)
                    .setNeutralButton("GitHub",(d,i)->{
                        try{a.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/"+r.repo+"/releases")));}catch(Exception e){studio.error(e);}
                    })
                    .setPositiveButton("Опубликовать…",(d,i)->confirm("Опубликовать релиз?",r.repo+" · "+tag+
                        "\nAPK будет доступен всем читателям репозитория. В открытом репозитории его сможет скачать любой.",
                        ()->work(()->r.publish(id,tag,hash),this::showText))).show()));
        },Runnable::run);
    }
    void open(){open(null,false);}
    void open(String nameHint,boolean bundle){
        repo=field("owner/repo");branch=field("Ветка");branch.setText("main");
        token=field("Токен для закрытых и записи");token.setInputType(129);token.setImportantForAutofill(8);
        remembered=new CheckBox(a);
        android.content.SharedPreferences cfg=a.getSharedPreferences("github-local",0);
        remembered.setText("Использовать подключение "+cfg.getString("login",""));
        if(cfg.contains("secret")){remembered.setChecked(true);form.addView(remembered);}
        if(nameHint!=null){
            String[] link=a.getSharedPreferences("github-links",0).getString(nameHint,"").split(" ");
            if(link.length==2){repo.setText(link[0]);branch.setText(link[1]);}
        }
        action("Список веток",()->use(r->work(r::branches,this::showText)));
        next=field("Имя новой ветки");
        action("Создать ветку",()->use(r->{
            String name=value(next);
            confirm("Создать ветку?",r.repo+" · "+r.branch+" → "+name,()->work(()->r.create(name),s->{branch.setText(name);showText(s);}));
        }));
        action("Удалить выбранную ветку…",()->use(r->work(r::head,sha->
            confirm("Удалить ветку на GitHub?",r.repo+" · "+r.branch+"\n"+sha+"\nОсновная ветка защищена. Удаление может привести к потере работы.",
                ()->work(()->r.remove(sha),this::showText)))));
        label("Локальная копия");
        project=field("Имя проекта на телефоне");
        action("Bridge · получить файлы ветки",()->use(this::bridge));
        action("Bridge · отправить журнал",()->use(this::sendLog));
        action("Импортировать в новый проект",()->use(r->{
            String name=value(project);
            if(name.isEmpty()){showText("Укажите имя нового проекта");return;}
            dialog.dismiss();studio.transfer(null,null,name,null,r);
        }));
        path=field("Путь, например app/build.gradle");message=field("Сообщение коммита");
        action("Сравнить · получить · отправить",()->use(this::compare));
        action("Несколько файлов · один коммит",()->use(this::batch));
        label("GitHub Actions · Gradle\nСначала загрузите файлы проекта и .github/workflows/dragon-build.yml в репозиторий. Задача использует выбранную ветку.");
        module=field("Модуль");module.setText("app");
        task=new Spinner(a);task.setAdapter(new ArrayAdapter<String>(a,android.R.layout.simple_spinner_dropdown_item,
            new String[]{"assembleDebug","assembleRelease","bundleDebug","bundleRelease","testDebugUnitTest","lintDebug","compileDebugKotlin","dependencies"}));
        if(nameHint!=null)project.setText(nameHint);
        if(bundle)task.setSelection(2);
        form.addView(task,-1,studio.d(52));
        action("Запустить задачу Gradle",()->use(r->{
            String m=value(module),t=task.getSelectedItem().toString();
            confirm("Запустить GitHub Actions?",r.repo+" · "+r.branch+"\n:"+m+":"+t+
                "\nБудет выполнен код из GitHub. Локальные изменения не отправляются. Используйте доверенную ветку. Могут расходоваться минуты Actions.",
                ()->work(()->r.run(m,t),this::showText));
        }));
        action("Последние 10 запусков",()->use(r->work(r::runs,this::showText)));
        action("Открыть запуск и логи в браузере",()->use(r->work(r::recentRuns,rows->{
            if(rows.length==0){showText("Нет запусков для этой ветки");return;}
            String[] names=new String[rows.length];for(int n=0;n<rows.length;n++)names[n]=rows[n][0];
            new AlertDialog.Builder(a).setTitle(r.repo+" · "+r.branch).setItems(names,(d,n)->{
                try{a.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/"+r.repo+"/actions/runs/"+rows[n][1])));}catch(Exception e){studio.error(e);}
            }).show();
        })));
        action("Журналы и файлы на GitHub ↗",()->use(r->{
            try{a.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/"+r.repo+"/actions/workflows/dragon-build.yml")));}
            catch(Exception e){studio.error(e);}
        }));
        action("Сохранить шаблон workflow",()->work(()->{
            File out=new File(a.getCacheDir(),"dragon-build.yml");
            try(InputStream in=a.getAssets().open("dragon-build.yml")){
                Files.copy(in,out.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }return out;
        },studio::save));
        action("Скачать артефакт Actions",()->use(this::artifacts));
        label("Релиз выбранного проекта");
        EditText tag=field("Новый тег, например v1.0.0");
        action("Создать черновик с APK",()->use(r->publish(r,value(tag))));
        ScrollView scroll=new ScrollView(a);scroll.addView(form);
        dialog=new AlertDialog.Builder(a).setTitle("GitHub").setView(scroll).setNegativeButton("Закрыть",null).create();
        dialog.getWindow().addFlags(8192);dialog.setOnDismissListener(d->token.getText().clear());dialog.show();
    }
}
