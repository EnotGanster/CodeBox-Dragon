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
    DragonRemotePanel(DragonStudio s){studio=s;a=s.a;form=s.box(true);s.pad(form,15,8);}
    private EditText field(String hint){
        EditText f=new EditText(a);f.setHint(hint);f.setSingleLine();f.setSaveEnabled(false);
        form.addView(f,-1,-2);return f;
    }
    private void label(String title){form.addView(studio.text(title,15,DragonStudio.T,true),-1,studio.d(40));}
    private void action(String title,Runnable run){
        form.addView(studio.button(title,DragonStudio.L,v->run.run()),-1,studio.d(47));
        form.addView(new android.view.View(a),1,studio.d(6));
    }
    private String value(EditText f){return f.getText().toString().trim();}
    private void use(Consumer<DragonRemote> fn){
        try{fn.accept(new DragonRemote(value(repo),value(branch),value(token)));}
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
                String reason=e instanceof IOException && e.getMessage()!=null && e.getMessage().startsWith("GitHub HTTP")?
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
    private void preview(DragonRemote r){
        String name=value(project),file=value(path),msg=value(message);
        if(msg.isEmpty()){showText("Введите сообщение коммита");return;}
        work(()->{
            File root=new ProjectManager(a).findProject(name);
            File src=new File(root,DragonRemote.source(file));
            if(!src.getCanonicalFile().equals(src.getAbsoluteFile())||!src.isFile()||src.length()>128*1024)
                throw new IOException("Недоступный файл");
            byte[] data=Files.readAllBytes(src.toPath());
            String content=UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(data)).toString();
            if(content.indexOf(0)>=0)throw new IOException("Нужен текст");
            String sha=r.fileSha(file);
            return (Runnable)()->confirm(sha==null?"Добавить файл?":"Заменить файл целиком?",
                r.repo+" · "+r.branch+"\n"+file+"\n"+msg+"\nПроверьте, что в тексте нет секретов.\n\n"+content,
                ()->work(()->r.commit(file,data,msg,sha),this::showText));
        },Runnable::run);
    }
    void open(){open(null,false);}
    void open(String nameHint,boolean bundle){
        repo=field("owner/repo");branch=field("Ветка");branch.setText("main");
        token=field("Токен для закрытых и записи");token.setInputType(129);token.setImportantForAutofill(8);
        action("Список веток",()->use(r->work(r::branches,this::showText)));
        next=field("Имя новой ветки");
        action("Создать ветку",()->use(r->{
            String name=value(next);
            confirm("Создать ветку?",r.repo+" · "+r.branch+" → "+name,()->work(()->r.create(name),s->{branch.setText(name);showText(s);}));
        }));
        label("Локальная копия");
        project=field("Имя проекта на телефоне");
        action("Импортировать в новый проект",()->use(r->{
            String name=value(project);
            if(name.isEmpty()){showText("Укажите имя нового проекта");return;}
            dialog.dismiss();studio.transfer(null,null,name,null,r);
        }));
        path=field("Путь, например app/build.gradle");message=field("Сообщение коммита");
        action("Просмотреть и отправить файл",()->use(this::preview));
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
        ScrollView scroll=new ScrollView(a);scroll.addView(form);
        dialog=new AlertDialog.Builder(a).setTitle("GitHub").setView(scroll).setNegativeButton("Закрыть",null).create();
        dialog.getWindow().addFlags(8192);dialog.setOnDismissListener(d->token.getText().clear());dialog.show();
    }
}
