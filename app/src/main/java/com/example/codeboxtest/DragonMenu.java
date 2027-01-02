package com.example.codeboxtest;

import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import java.io.File;
import static com.example.codeboxtest.DragonStudio.*;

final class DragonMenu {
    private final DragonStudio s;
    private final MainActivity a;
    private final Dialog dialog;
    private final LinearLayout body;
    DragonMenu(DragonStudio studio,String title,String category) {
        s=studio; a=s.a;
        dialog=new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        body=s.box(true);s.pad(body,10,10);
        LinearLayout header=s.box(false);s.pad(header,8,0);
        TextView name=s.text(title,20,T,true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        header.addView(name,new LinearLayout.LayoutParams(0,-2,1));
        TextView close=s.button("×",W,v->dialog.dismiss());
        close.setAutoSizeTextTypeWithDefaults(0);close.setTextSize(25);
        close.setContentDescription("Закрыть");
        header.addView(close,s.d(48),s.d(48));body.addView(header,-1,-2);
        ScrollView scroll=new ScrollView(a);
        scroll.addView(body,-1,-2);scroll.setVerticalScrollBarEnabled(false);
        scroll.setBackground(s.bg(W,26));scroll.setClipToOutline(true);
        dialog.setContentView(scroll);
        dialog.setCanceledOnTouchOutside(true);
    }

    ImageView icon(String id,int color,int fill){
        ImageView v=new ImageView(a);
        v.setImageResource(a.getResources().getIdentifier("dg_"+id,"drawable",a.getPackageName()));
        v.setColorFilter(color);
        v.setBackground(s.bg(fill,12));
        s.pad(v,7,7);
        return v;
    }
    void row(String title,String id,Runnable action){
        int i="open".equals(id)?0:"build".equals(id)?1:"import".equals(id)?2:
            "export".equals(id)?3:"library".equals(id)?4:"delete".equals(id)?5:-1;
        int[] fills={0xfff1e9fa,0xff650ccd,0xffe7f7eb,0xffedf3ff,0xfff1e9fa,0xfffff0f1};
        int[] inks={0xff650ccd,W,0xff14733c,0xff2258a4,0xff650ccd,0xffbb2637};
        int ink=i<0?V:inks[i];
        LinearLayout row=s.box(false);
        row.setMinimumHeight(s.d(56));s.pad(row,10,9);
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x20650ccd),
                i==1?s.primary(18):s.bg(i<0?0xfff4f2fc:fills[i],18),null));
        View glyph=i<0?icon(id,ink,0xbfffffff):s.menuIcon(i,ink);
        if(i!=1)row.addView(glyph,s.d(36),s.d(36));
        TextView name=s.text(title,15,ink,true);
        name.setSingleLine(false);name.setEllipsize(null);name.setHorizontallyScrolling(false);
        LinearLayout.LayoutParams text=new LinearLayout.LayoutParams(0,-2,1);
        text.leftMargin=s.d(i==1?4:10);text.rightMargin=s.d(4);row.addView(name,text);
        if(i==1)row.addView(glyph,s.d(36),s.d(36));
        row.setOnClickListener(v->{dialog.dismiss();action.run();});
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=s.d(6);body.addView(row,lp);
    }
    void show(){
        Window w=dialog.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(0));w.setDimAmount(.60f);
        dialog.show();
        int width=a.getWindow().getDecorView().getWidth();
        if(width<=0)width=a.getResources().getDisplayMetrics().widthPixels;
        w.setLayout(Math.min(s.d(404),width-s.d(26)),-2);
        s.enter(body);
    }
    void project(File f,boolean inside){
        row("Dragon Doctor · проверка системы","check",()->DoctorPanel.open(a));
        row("Game Studio · редактор сцен","library",()->new GameStudio(a,f).open());
        row("Studio · значки, спрайты и звук","library",()->new AssetStudio(a,f).open());
        row("Контрольные точки · сравнить","check",()->CheckpointDiff.open(a,f));
        if(inside)row("Проверить проект","check",()->a.onCheckProject(f));
        else row("Открыть","open",()->a.onOpenProject(f));
        row("Dragon AI · чат и исправления","code",()->new DragonAI(a,f).open(false));
        row("Dragon Bridge · GitHub","tools",()->new DragonRemotePanel(s).open(f.getName(),false));
        row("Собрать APK / AAB","build",()->s.build(f,null));
        row("Целостность проекта","check",()->DragonControl.audit(a,f));
        row("Зависимости Gradle","library",()->DragonCatalog.inspect(a,f));
        if(!inside)row("Поиск и замена в проекте","code",()->DragonSearch.form(a,f,null));
        row("Восстановление","tools",()->{if(DragonStudio.running.get())DragonCenter.busy(a);else DragonRecoveryCenter.show(a,f);});
        row("Импортировать из ZIP","import",()->a.onImportZip(f));
        row("Экспортировать в ZIP","export",()->s.save(f));
        if(inside){
            row("Библиотека кода","code",()->a.onCodeLibrary(f));
            row("Библиотека проектов","library",a::onExplorerOpenLibrary);
            row("Инструменты проекта","tools",()->tools(f));
        }else{
            row("Отправить в библиотеку","library",()->a.onSendProjectToLibrary(f));
            row("Удалить","delete",()->a.onDeleteProject(f));
        }
        show();
    }
    void tools(File f){
        DragonMenu m=new DragonMenu(s,f.getName(),"Инструменты проекта");
        m.row("Установить android.jar","jar",()->a.onChooseAndroidJar(f));
        m.row("Установить ZIP инструментов","tools",()->a.onChooseToolchainZip(f));
        m.row("Панель сборки","build",()->a.onBuildProject(f));
        m.show();
    }
    void showFormats(File f,DragonPhoneTabWorkspace workspace){
        DragonMenu m=this;
        m.row("Собрать APK","build",()->{if(workspace==null||workspace.ready())s.openBuild(f,workspace,false);});
        m.row("Собрать AAB","tools",()->{
            if(workspace==null||workspace.ready())s.openBuild(f,workspace,true);
        });
        m.show();
    }
}
