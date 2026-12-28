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
    private static final int RED=0xffbc3155, GREEN=0xff087663;

    DragonMenu(DragonStudio studio,String title,String category) {
        s=studio; a=s.a;
        dialog=new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        body=s.box(true);
        body.setBackground(s.bg(W,24));
        body.setClipToOutline(true);
        LinearLayout header=s.box(false);
        header.setBackground(new LayerDrawable(new Drawable[]{
            new BitmapDrawable(a.getResources(),s.art(true,510,0,806,150)),
            new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,new int[]{0xf827124c,0xb43b1560,0x22311958})}));
        s.pad(header,14,10);
        LinearLayout names=s.box(true);
        names.addView(s.text(category,12,0xffffdeac,true));
        TextView name=s.text(title,21,W,true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        names.addView(name);
        header.addView(names,new LinearLayout.LayoutParams(0,-2,1));
        ImageView close=icon("close",W,0x99241044);
        close.setContentDescription("Закрыть");
        close.setOnClickListener(v->dialog.dismiss());
        header.addView(close,s.d(44),s.d(44));
        header.setMinimumHeight(s.d(76));
        body.addView(header,-1,-2);
        ScrollView scroll=new ScrollView(a);
        scroll.addView(body,-1,-2);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setBackground(s.bg(W,24));scroll.setClipToOutline(true);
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
        boolean danger=id.equals("delete"), check=id.equals("check"), build=id.equals("build");
        int color=danger?RED:check?GREEN:V;
        int fill=danger?0xffffeef2:check?0xffddf7ed:L;
        LinearLayout row=s.box(false);
        row.setMinimumHeight(s.d(52));s.pad(row,10,6);
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x34680dcc),
            s.bg(build?V:danger?0xfffff6f8:0xfff8f6fd,15),null));
        TextView name=s.text(title,15,build?W:danger||check?color:T,true);
        name.setSingleLine(false); name.setEllipsize(null);
        name.setPadding(0,0,s.d(5),0);
        row.addView(name,new LinearLayout.LayoutParams(0,-2,1));
        row.addView(icon(id,build?W:color,build?0x33ffffff:fill),s.d(36),s.d(36));
        row.setOnClickListener(v->{dialog.dismiss();action.run();});
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.setMargins(s.d(10),s.d(body.getChildCount()==1?10:5),s.d(10),0);
        body.addView(row,lp);
    }
    void show(){
        body.addView(new View(a),1,s.d(10));
        Window w=dialog.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(0));w.setDimAmount(.44f);
        dialog.show();
        int width=a.getResources().getConfiguration().screenWidthDp;
        w.setLayout(s.d(Math.min(400,width-24)),-2);
        s.enter(body);
    }
    void project(File f,boolean inside){
        if(inside)row("Проверить проект","check",()->a.onCheckProject(f));
        else row("Открыть","open",()->a.onOpenProject(f));
        row("Собрать APK / AAB","build",()->new DragonMenu(s,f.getName(),"Формат сборки").showFormats(f,null));
        row("Импортировать из ZIP","import",()->a.onImportZip(f));
        row("Экспортировать в ZIP","export",()->s.save(f));
        if(inside){
            row("Библиотека кода","code",()->a.onCodeLibrary(f));
            row("Библиотека проектов","library",a::onExplorerOpenLibrary);
            row("Инструменты проекта","tools",()->tools(f));
        }else{
            row("Отправить в библиотеку","library",()->a.onSendProjectToLibrary(f));
            row("Удалить проект","delete",()->a.onDeleteProject(f));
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
        m.row("Собрать APK","build",()->s.build(f,workspace));
        m.row("Собрать AAB","tools",()->{
            if(workspace==null||workspace.ready())s.new Sheet(f).show(true);
        });
        m.show();
    }
}
