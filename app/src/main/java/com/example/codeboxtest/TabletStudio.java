package com.example.codeboxtest;

import android.app.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;

final class TabletStudio {
    final DragonStudio s;
    final MainActivity a;
    final int bg,panel,fg,muted,tint,accent,primary,ok,edge;
    final boolean dark,wide;
    static final String[] modes={"Студия • светлая главная и тёмный редактор","Светлая","Тёмная","AMOLED","Серо-синяя","Графитовая"};
    static int mode(Activity a){return a.getSharedPreferences("studio",0).getInt("tabletTheme",4);}
    static boolean night(Activity a){return DragonTabletLayout.isTabletWindow(a)&&mode(a)!=1&&mode(a)!=4;}
    TabletStudio(DragonStudio studio,boolean work){
        s=studio;a=s.a;wide=DragonTabletLayout.isWideWindow(a);
        int m=mode(a);dark=(m>=2&&m!=4)||m==0&&work;
        bg=m==4?0xffe8eff7:m==5?0xff202327:m==3?Color.BLACK:dark?0xff0e1020:DragonStudio.B;
        panel=m==4?0xfff9fbff:m==5?0xff2b3036:m==3?0xff101014:dark?0xff191b31:Color.WHITE;
        fg=m==4?0xff182f47:m==5?0xfff0f4f8:dark?0xfff4f2ff:0xff201733;muted=m==4?0xff465f77:m==5?0xffbbc6ce:dark?0xffbebbd6:0xff625b76;
        tint=m==4?0xffdbeafa:m==5?0xff39434c:dark?0xff342556:DragonStudio.L;accent=m==4?0xff205684:m==5?0xffabd6ff:dark?0xffd2adff:0xff662aba;
        primary=m==4?0xff245c8c:m==5?0xff336187:dark?0xff7638cd:DragonStudio.V;ok=dark?0xff6de3b1:0xff116e48;
        edge=m==4?0xffc5d5e6:m==5?0xff48525d:dark?0xff343450:0xffe5def0;
    }
    int d(int n){return s.d(n);}
    LinearLayout box(boolean column,int color,int padding){
        LinearLayout b=s.box(column);b.setBaselineAligned(false);
        b.setGravity(column?Gravity.TOP:Gravity.CENTER_VERTICAL);
        b.setBackgroundColor(color);s.pad(b,padding,padding);return b;
    }
    LinearLayout card(){
        LinearLayout c=box(true,panel,15);GradientDrawable g=s.bg(panel,23);
        g.setStroke(d(1),edge);c.setBackground(g);return c;
    }
    void gap(LinearLayout p,int n){p.addView(new View(a),d(n),d(n));}
    TextView text(String str,int sp,int ink,boolean bold){
        TextView v=s.text(str,sp,ink,bold);v.setTooltipText(str);return v;
    }
    TextView button(String str,boolean main,Runnable call){
        TextView v=s.button(str,main?primary:tint,x->call.run());
        v.setTextColor(main?Color.WHITE:accent);v.setTooltipText(str);
        v.setFocusable(true);return v;
    }
    void paint(ImageView v){
        DragonArtwork.show(v,true,a.getResources().getDisplayMetrics().widthPixels);
    }
    void theme(){
        new AlertDialog.Builder(a).setTitle("Оформление планшета")
            .setSingleChoiceItems(modes,mode(a),(dialog,i)->{
                s.recent.edit().putInt("tabletTheme",i).apply();dialog.dismiss();a.homePage(0);
            }).setNegativeButton("Отмена",null).show();
    }
    View rail(DragonHome home,int section){
        ScrollView sc=new ScrollView(a);sc.setBackgroundColor(panel);
        LinearLayout b=box(true,panel,8);sc.addView(b);
        b.addView(s.pic(36,62,77,94),d(48),d(54));gap(b,14);
        String[] names={"Главная","Проекты","Создать и импорт","Собрать проект","Сборки","Журнал","GitHub","Оформление","Настройки"};
        int[] icons={7,3,4,11,5,6,10,12,13};
        Runnable[] events={()->a.homePage(0),()->a.homePage(1),()->a.homePage(2),
            ()->a.homePage(5),()->a.homePage(3),()->a.homePage(4),
            s::pickGitHub,this::theme,a::onSettings};
        for(int i=0;i<names.length;i++){
            final int k=i;
            FrameLayout item=new FrameLayout(a);
            item.addView(icons[i]==13?s.menuIcon(1,accent):home.new Glyph(icons[i],accent),
                new FrameLayout.LayoutParams(d(26),d(26),Gravity.CENTER));
            item.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x407e55cc),s.bg(i<6&&new int[]{0,1,2,5,3,4}[i]==section?tint:panel,14),null));
            item.setContentDescription(names[i]);item.setTooltipText(names[i]);item.setFocusable(true);
            item.setOnClickListener(v->events[k].run());b.addView(item,d(48),d(48));gap(b,5);
        }
        return sc;
    }
    View home(DragonHome home, ProjectManager manager){
        LinearLayout root=box(false,bg,0);root.addView(rail(home,0),d(64),-1);
        LinearLayout body=box(true,bg,0);root.addView(body,new LinearLayout.LayoutParams(0,-1,1));
        LinearLayout bar=box(false,panel,10);
        TextView title=text("CodeBox Dragon",22,fg,true);title.setAutoSizeTextTypeUniformWithConfiguration(14,22,1,2);
        bar.addView(title,s.flex(48));bar.addView(button("＋ Создать",true,()->a.homePage(2)),d(116),d(48));
        gap(bar,8);
        if(wide){bar.addView(button("Импорт ZIP",false,s::pickNew),d(126),d(48));gap(bar,8);}
        bar.addView(button("Dragon AI",false,()->a.homePage(6)),d(112),d(48));body.addView(bar);
        ScrollView scroll=new ScrollView(a);body.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout columns=box(!wide,bg,14);columns.setGravity(Gravity.TOP);scroll.addView(columns);
        LinearLayout left=box(true,bg,0),right=box(true,bg,0);
        if(wide){
            columns.addView(left,new LinearLayout.LayoutParams(0,-2,1.55f));gap(columns,14);
            columns.addView(right,new LinearLayout.LayoutParams(0,-2,1));
        }else{columns.addView(left,-1,-2);gap(columns,14);columns.addView(right,-1,-2);}
        TextView loading=text("Загружаем проекты…",16,muted,false);
        left.addView(loading,-1,d(52));
        root.post(()->DragonHome.loader.execute(()->{
            try{
                File[] files=manager.listProjects();
                Arrays.sort(files,(x,y)->Long.compare(s.time(y),s.time(x)));
                File newest=null,owner=null;
                for(File f:files)for(String ext:new String[]{"apk","aab"}){
                    File x=new File(new File(new File(a.getFilesDir(),"build-output"),f.getName()),f.getName()+"-signed."+ext);
                    try{if(x.isFile()&&x.length()>0&&x.equals(x.getCanonicalFile())&&(newest==null||x.lastModified()>newest.lastModified())){newest=x;owner=f;}}catch(IOException ignored){}
                }
                final File pkg=newest,project=owner;
                a.runOnUiThread(()->{
                    if(a.isDestroyed()||!root.isAttachedToWindow())return;
                    left.removeView(loading);
                    dashboard(home,files,left,right,pkg,project);
                });
            }catch(IOException e){a.runOnUiThread(()->{
                if(root.isAttachedToWindow())loading.setText("Не удалось прочитать проекты");
            });}
        }));
        s.enter(columns);return root;
    }
    private void dashboard(DragonHome home,File[] files,LinearLayout left,LinearLayout right,File pkg,File project){
        File last=files.length==0?null:files[0];
        FrameLayout hero=new FrameLayout(a);hero.setBackground(s.bg(tint,26));hero.setClipToOutline(true);
        ImageView image=new ImageView(a);paint(image);hero.addView(image,-1,-1);
        View shade=new View(a);shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            new int[]{0xff20133f,0xcb33205e,0x40311a54,0x00311a54}));
        hero.addView(shade,-1,-1);
        LinearLayout caption=box(true,0,18);caption.setGravity(Gravity.CENTER_VERTICAL);
        caption.addView(text(last==null?"DRAGON   /   4.6.0":"ПОСЛЕДНИЙ ПРОЕКТ",12,Color.WHITE,true),-1,d(28));
        TextView name=text(last==null?"Dragon":last.getName(),34,Color.WHITE,true);
        name.setAutoSizeTextTypeUniformWithConfiguration(17,34,1,2);
        caption.addView(name,-1,d(53));gap(caption,10);
        caption.addView(button(last==null?"Начать  →":"Продолжить  →",true,()->{
            if(last==null){a.homePage(2);return;}
            File file=new File(last,s.recent.getString("file:"+last.getName(),""));
            if(file.isFile())a.resumeSource(last,file);else a.onOpenProject(last);
        }),d(158),d(48));
        hero.addView(caption,d(216),-1);left.addView(hero,-1,d(DragonTabletLayout.widthDp(a)>=1200?240:188));
        LinearLayout h=box(false,bg,0);h.addView(text("Проекты",21,fg,true),s.flex(64));
        h.addView(button("Все  ·  "+files.length,false,()->a.homePage(1)),d(100),d(48));left.addView(h);
        if(last==null)left.addView(button("Импортировать из GitHub",false,s::pickGitHub),-1,d(52));
        for(int i=0;i<Math.min(DragonTabletLayout.widthDp(a)>=1200?9:6,files.length);i++){
            File f=files[i];LinearLayout row=box(false,panel,8);row.setBackground(s.bg(panel,19));
            String n=f.getName().toLowerCase(Locale.ROOT);
            row.addView(n.contains("kart")||n.contains("card")?s.pic(46,935,107,103):
                n.contains("safe")?s.pic(47,1087,104,102):s.pic(51,790,101,100),d(44),d(44));gap(row,12);
            LinearLayout words=box(true,panel,0);
            words.addView(text(f.getName(),17,fg,true),-1,d(25));
            words.addView(text(android.text.format.DateUtils.getRelativeTimeSpanString(s.time(f)).toString(),13,muted,false),-1,d(22));
            row.addView(words,s.flex(48));row.setOnClickListener(v->a.onOpenProject(f));
            row.setOnLongClickListener(v->{s.menu(f);return true;});
            TextView more=button("⋮",false,()->s.menu(f));more.setContentDescription("Меню "+f.getName());
            row.addView(more,d(48),d(48));left.addView(row);gap(left,8);
        }
        if(!wide){right.addView(button("Импорт ZIP",false,s::pickNew),-1,d(48));gap(right,12);}
        LinearLayout health=card();right.addView(health);
        health.setOnClickListener(v->home.diagnostics());
        DragonSelfCheck.bind(health,()->{
            DragonStatus st=DragonSelfCheck.result;health.removeAllViews();
            health.addView(text("Самодиагностика",19,fg,true),-1,d(34));
            health.addView(text(st.heading+(st.level<0?"":"   ·   "+android.text.format.DateFormat.format("HH:mm",st.time)),14,ink(st.level),true),-1,d(28));
            if(st.level<0)health.addView(new ProgressBar(a),-1,d(42));
            int i=0;
            for(DragonStatus.Check check:st.items){
                if(i++==5)break;
                LinearLayout line=box(false,panel,0);
                line.addView(home.new Glyph(check.level,ink(check.level)),d(24),d(24));gap(line,9);
                line.addView(text(check.name,15,fg,false),s.flex(39));health.addView(line);
            }
            gap(health,8);health.addView(button("Полный отчёт",false,home::diagnostics),-1,d(48));
        });
        gap(right,14);LinearLayout out=card();right.addView(out);
        out.addView(text("Последняя сборка",19,fg,true),-1,d(36));
        if(pkg!=null){
            out.addView(text(pkg.getName(),16,accent,true),-1,d(32));
            out.addView(text(android.text.format.DateFormat.format("dd.MM  HH:mm",pkg.lastModified())+
                String.format(Locale.getDefault(),"   ·   %.1f МиБ",pkg.length()/1048576d),14,muted,false),-1,d(28));
            if(pkg.getName().endsWith(".apk")){gap(out,8);out.addView(button("Установить APK",true,()->DragonTabletApkInstaller.install(a,project,null)),-1,d(48));}
            gap(out,8);out.addView(button("Экспорт",false,()->s.save(pkg)),-1,d(48));
        }else out.addView(button(last==null?"Создать проект":"Собрать проект",true,()->a.homePage(last==null?2:5)),-1,d(48));
        gap(right,12);right.addView(button("Библиотека",false,a::onLibrary),-1,d(48));
    }
    int ink(int level){return level==0?ok:level==1?(dark?0xffffca77:0xff995000):level==2?(dark?0xffff909f:0xffb01936):accent;}
    View editor(File f,DragonPhoneTabWorkspace w){
        LinearLayout root=box(true,bg,0),bar=box(false,panel,6),row=box(false,bg,0);
        root.addView(bar);root.addView(row,new LinearLayout.LayoutParams(-1,0,1));
        FrameLayout desktop=new FrameLayout(a);desktop.addView(root,-1,-1);
        TabletConsole floating=new TabletConsole(this,f);desktop.addView(floating,d(500),d(260));
        desktop.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            if(floating.getVisibility()==View.VISIBLE&&(b-t<d(260)||r-l<d(480)))floating.hidePanel();
            else floating.place(floating.getX(),floating.getY());
        });
        LinearLayout side=box(true,panel,8);
        LinearLayout.LayoutParams sideSize=new LinearLayout.LayoutParams(d(s.recent.getInt("treeWidth",235)),-1);
        sideSize.width=Math.min(sideSize.width,d(DragonTabletLayout.widthDp(a)/3));
        row.addView(side,sideSize);
        View grip=new View(a);grip.setBackgroundColor(edge);row.addView(grip,d(9),-1);
        grip.setContentDescription("Изменить ширину дерева файлов");
        grip.setOnTouchListener((v,e)->{
            int[] origin=new int[2];row.getLocationOnScreen(origin);
            if(e.getAction()==MotionEvent.ACTION_MOVE){
                sideSize.width=Math.max(d(155),Math.min(row.getWidth()*2/5,(int)e.getRawX()-origin[0]));
                side.requestLayout();
            }
            if(e.getAction()==MotionEvent.ACTION_UP)s.recent.edit().putInt("treeWidth",Math.round(sideSize.width/a.getResources().getDisplayMetrics().density)).apply();
            return true;
        });
        side.addView(text("Файлы проекта",17,fg,true),-1,d(46));
        ScrollView treeScroll=new ScrollView(a);LinearLayout tree=box(true,panel,0);
        treeScroll.addView(tree);side.addView(treeScroll,new LinearLayout.LayoutParams(-1,0,1));
        s.branch(tree,f,w,0);side.addView(button("Импорт ZIP",false,()->{if(w.ready())a.importFromEditor(f);}),-1,d(48));
        gap(side,5);side.addView(button("Экспорт ZIP",false,()->{if(w.ready())s.save(f);}),-1,d(48));
        LinearLayout center=box(true,bg,0);row.addView(center,new LinearLayout.LayoutParams(0,-1,1));
        center.addView(w.getView(),new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout tools=box(true,panel,4);
        ScrollView rail=new ScrollView(a);rail.addView(tools);boolean expanded=DragonTabletLayout.widthDp(a)>=1050&&s.recent.getBoolean("proLabels",true);row.addView(rail,d(expanded?158:56),-1);
        ScrollView console=new ScrollView(a);console.setBackgroundColor(panel);
        TextView report=text("",13,fg,false);report.setSingleLine(false);report.setEllipsize(null);
        report.setTypeface(Typeface.MONOSPACE);report.setTextIsSelectable(true);s.pad(report,12,9);console.addView(report);
        center.addView(console,-1,d(138));console.setVisibility(View.GONE);
        center.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            if(b-t<d(360))console.setVisibility(View.GONE);
        });
        Runnable toggleTree=()->{
            int show=side.getVisibility()==View.GONE?View.VISIBLE:View.GONE;
            side.setVisibility(show);grip.setVisibility(show);s.recent.edit().putBoolean("proTree",show==View.VISIBLE).apply();if(show==View.VISIBLE)s.enter(side);
        };
        if(!s.recent.getBoolean("proTree",wide)){side.setVisibility(View.GONE);grip.setVisibility(View.GONE);}
        Runnable logs=()->{
            if(console.getVisibility()==View.VISIBLE){console.setVisibility(View.GONE);return;}
            View current=a.getCurrentFocus();
            if(current!=null)((android.view.inputmethod.InputMethodManager)a.getSystemService(Activity.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(current.getWindowToken(),0);
            console.setVisibility(View.VISIBLE);s.enter(console);
            report.setText("Загрузка журнала…");
            new Thread(()->{
                String result="Для этого проекта пока нет журнала сборки.";
                try(RandomAccessFile in=new RandomAccessFile(new File(a.getFilesDir(),"last-build-"+f.getName()+".txt"),"r")){
                    int n=(int)Math.min(32768,in.length());in.seek(in.length()-n);
                    byte[] data=new byte[n];in.readFully(data);result=new String(data,"UTF-8");
                }catch(IOException ignored){}
                String ready=result;report.post(()->{report.setText(ready);console.post(()->console.fullScroll(View.FOCUS_DOWN));});
            },"StudioConsole").start();
        };
        if(s.recent.getBoolean("proLog",DragonTabletLayout.widthDp(a)>=1200)&&a.getResources().getConfiguration().screenHeightDp>=680)logs.run();
        Runnable focus=()->{
            boolean show=rail.getVisibility()==View.GONE;
            rail.setVisibility(show?View.VISIBLE:View.GONE);
            root.setSystemUiVisibility(show?View.SYSTEM_UI_FLAG_VISIBLE:
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION);
            if((show&&wide&&side.getVisibility()==View.GONE)||(!show&&side.getVisibility()==View.VISIBLE))toggleTree.run();
            if(!show){console.setVisibility(View.GONE);floating.hidePanel();}
        };
        Runnable split=()->{
            if(side.getVisibility()==View.VISIBLE)toggleTree.run();
            w.toggleSplit();
        };
        TextView back=button("←",false,w::requestClose);back.setContentDescription("Закрыть вкладку");bar.addView(back,d(48),d(48));
        gap(bar,6);bar.addView(button("Файлы",false,toggleTree),d(78),d(48));gap(bar,8);
        bar.addView(text(f.getName(),18,fg,true),s.flex(48));
        TextView build=s.runButton(f,w,DragonStudio.V);bar.addView(build,d(110),d(48));gap(bar,6);
        bar.addView(button("Фокус",false,focus),d(78),d(48));gap(bar,6);
        TextView menu=button("⋮",false,()->{});menu.setOnClickListener(w::more);menu.setContentDescription("Команды файла");bar.addView(menu,d(48),d(48));
        Runnable floatLog=()->{console.setVisibility(View.GONE);floating.toggle();};
        Runnable panels=()->{
            boolean[] values={side.getVisibility()==View.VISIBLE,s.recent.getBoolean("proLabels",expanded),s.recent.getBoolean("proLog",DragonTabletLayout.widthDp(a)>=1200)};
            new AlertDialog.Builder(a).setTitle("Панели редактора").setMultiChoiceItems(new String[]{"Дерево файлов","Подписи на широкой панели","Журнал при открытии"},values,(d,i,on)->values[i]=on)
            .setPositiveButton("Сохранить",(d,i)->{
                if(values[0]!=(side.getVisibility()==View.VISIBLE))toggleTree.run();
                s.recent.edit().putBoolean("proLabels",values[1]).putBoolean("proLog",values[2]).apply();
                Toast.makeText(a,"Настройки сохранятся для следующего открытия",0).show();
            }).setNegativeButton("Отмена",null).show();
        };
        String[] captions={"✓","◫",">_","▶","↑","✚","♫","▣","☷"};
        String[] tips={"Сохранить все • Ctrl+S","Два файла рядом","Последний журнал","Собрать APK • Ctrl+B","Экспорт ZIP","Диагностика","Ресурсы","Плавающий журнал","Настроить панели"};
        Runnable[] calls={()->{if(w.ready())Toast.makeText(a,"Файлы сохранены",Toast.LENGTH_SHORT).show();},split,logs,
            ()->{if(w.ready())s.openBuild(f,w,false);},()->{if(w.ready())s.save(f);},()->DoctorPanel.open(a),()->new AssetStudio(a,f).open(),floatLog,panels};
        for(int i=0;i<calls.length;i++){
            String[] labels={"Сохранить","Два окна","Консоль","Сборка","Экспорт","Doctor","Ресурсы","Окно лога","Панели"};
            TextView item=button(expanded?labels[i]:captions[i],false,calls[i]);item.setContentDescription(tips[i]);item.setTooltipText(tips[i]);
            tools.addView(item,-1,d(48));gap(tools,7);
        }
        s.enter(root);return desktop;
    }
}
