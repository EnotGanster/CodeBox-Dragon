package com.example.codeboxtest;

import android.app.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import android.text.*;
import java.io.*;
import java.util.*;
import static com.example.codeboxtest.DragonStudio.*;
import static com.example.codeboxtest.DragonStatus.*;

final class DragonHome {
    private final DragonStudio s;
    private final MainActivity a;
    private final ProjectManager manager;
    private final LinearLayout list;
    private final ScrollView scroll;
    private final TabletStudio tablet;
    private int MUTED=0xff675e76;
    private int W=DragonStudio.W,T=DragonStudio.T,V=DragonStudio.V,B=DragonStudio.B,L=DragonStudio.L;
    private static final int PROJECTS=1,CREATE=2,BUILDS=3,LOGS=4,SELECT=5,AI=6;
    private static final String[] titles={"Главная","Мои проекты","Создать и импорт","Готовые сборки","Журнал сборок","Выберите проект","Dragon AI · проект"};
    DragonHome(DragonStudio studio,ProjectManager projects){
        s=studio;a=s.a;manager=projects;
        tablet=DragonTabletLayout.isTabletWindow(a)?new TabletStudio(s,false):null;
        if(tablet!=null){MUTED=tablet.muted;W=tablet.panel;T=tablet.fg;V=tablet.accent;B=tablet.bg;L=tablet.tint;}
        scroll=new ScrollView(a);list=s.box(true);s.pad(list,12,5);
        scroll.addView(list);
        scroll.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            int inset=Math.max(d(12),(r-l-d(tablet==null?560:850))/2);
            if(list.getPaddingLeft()!=inset)list.setPadding(inset,d(5),inset,d(10));
        });scroll.setVerticalScrollBarEnabled(false);
    }
    private int d(int x){return s.d(x);}
    private void go(int screen){a.homePage(screen);}
    private void gap(LinearLayout parent,int x){parent.addView(new View(a),d(x),d(x));}
    private void card(View v,int color,int radius){
        GradientDrawable shape=color==V?s.primary(21):s.bg(color,Math.max(radius,19));
        if(color==W)shape.setStroke(1,tablet==null?0xffe5e1f3:tablet.edge);
        v.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(color==V?0x44ffffff:0x267534ca),shape,null));
        if(color==W)v.setElevation(d(1));
    }
    private TextView label(String caption,int sp,int color,boolean bold){
        TextView t=s.text(caption,sp,color,bold);
        t.setAutoSizeTextTypeUniformWithConfiguration(10,sp,1,2);return t;
    }
    private void heading(String text){
        TextView h=s.text(text,18,T,true);s.pad(h,1,0);list.addView(h,-1,d(40));
    }
    private void note(String text){
        TextView v=s.text(text,15,MUTED,false);v.setSingleLine(false);s.pad(v,5,12);list.addView(v,-1,-2);
    }
    private int ink(int level){
        return level==OK?0xff10663e:level==WARN?0xff944400:level==ERROR?0xffac1931:V;
    }
    final class Glyph extends View {
        int kind,color;
        final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        Glyph(int k,int c){super(a);kind=k;color=c;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        void lines(Canvas canvas,float... points){
            Path p=new Path();p.moveTo(points[0],points[1]);
            for(int i=2;i<points.length;i+=2)p.lineTo(points[i],points[i+1]);
            canvas.drawPath(p,pen);
        }
        @Override protected void onDraw(Canvas c){
            c.save();c.scale(getWidth()/28f,getHeight()/28f);c.translate(2,2);
            pen.setStyle(Paint.Style.STROKE);pen.setStrokeCap(Paint.Cap.ROUND);pen.setStrokeJoin(Paint.Join.ROUND);
            pen.setStrokeWidth(1.85f);pen.setColor(color);
            switch(kind){
                case OK:c.drawCircle(12,12,10,pen);lines(c,6.5f,12,10.5f,16,18,8);break;
                case WARN:case ERROR:
                    if(kind==WARN)c.drawCircle(12,12,10,pen);
                    else lines(c,12,2,23,21,1,21,12,2);
                    pen.setStrokeWidth(2.5f);lines(c,12,kind==ERROR?9:6,12,13);c.drawPoint(12,17,pen);break;
                case 3:lines(c,2,19,2,5,9,5,11,8,22,8,22,19,2,19);break;
                case 4:c.drawRoundRect(2,3,22,21,4,4,pen);lines(c,7,12,17,12);lines(c,12,7,12,17);break;
                case 5:lines(c,2,7,12,2,22,7,12,12,2,7);lines(c,2,12,12,17,22,12);lines(c,2,17,12,22,22,17);break;
                case 6:c.drawCircle(12,12,10,pen);lines(c,12,6,12,12,17,15);break;
                case 7:lines(c,2,11,12,2,22,11,22,21,15,21,15,15,9,15,9,21,2,21,2,11);break;
                case 8:lines(c,7,7,2,12,7,17);lines(c,17,7,22,12,17,17);lines(c,14,4,10,20);break;
                case 9:lines(c,12,2,12,16);lines(c,6,10,12,16,18,10);lines(c,2,16,2,21,22,21,22,16);break;
                case 14:lines(c,10,2,12.7f,9.3f,20,12,12.7f,14.7f,10,22,7.3f,14.7f,0,12,7.3f,9.3f,10,2);
                    lines(c,20,1,20,7);lines(c,17,4,23,4);break;
                case 11:lines(c,5,3,21,12,5,21,5,3);break;
                case 12:c.drawCircle(12,12,10,pen);c.drawArc(5,5,19,19,90,180,true,pen);break;
                case 10:c.drawCircle(6,5,3,pen);c.drawCircle(6,19,3,pen);c.drawCircle(18,5,3,pen);lines(c,6,8,6,16);lines(c,18,8,18,11,6,15);break;
                default:c.drawArc(2,2,22,22,30,275,false,pen);
            }
            c.restore();
        }
    }
    private LinearLayout tile(String text,int glyph,int bg,int fg,Runnable fn){
        LinearLayout v=s.box(true);v.setGravity(Gravity.CENTER);card(v,bg,14);s.pad(v,3,4);
        int size=bg==W?27:31;
        v.addView(new Glyph(glyph,fg),d(size),d(size));
        TextView title=label(text,bg==W?14:16,fg,true);title.setGravity(Gravity.CENTER);
        if(text.contains("\n")){title.setSingleLine(false);title.setMaxLines(2);}
        v.addView(title,-1,d(text.contains("\n")?37:23));
        v.setOnClickListener(x->fn.run());return v;
    }
    private LinearLayout row(LinearLayout parent,String title,String detail,int icon,Runnable click){
        LinearLayout v=s.box(false);card(v,W,14);s.pad(v,9,8);
        if(icon>=0)v.addView(new Glyph(icon,V),d(32),d(32));
        LinearLayout words=s.box(true);s.pad(words,8,0);
        words.addView(label(title,16,T,true),-1,d(24));
        if(!detail.isEmpty())words.addView(label(detail,13,MUTED,false),-1,d(21));
        v.addView(words,s.flex(49));v.setOnClickListener(x->click.run());
        if(icon>=0)v.addView(s.text("›",24,MUTED,false),d(16),d(34));
        parent.addView(v,-1,-2);gap(parent,7);return v;
    }
    View page(int section){
        LinearLayout root=s.box(true);root.setBackgroundColor(B);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        if(section==0)home();
        else{
            LinearLayout head=s.box(false);
            TextView back=s.button("←",B,v->go(0));back.setTextColor(T);back.setContentDescription("На главную");
            head.addView(back,d(48),d(48));head.addView(label(titles[section],22,T,true),s.flex(56));list.addView(head);
            if(section==AI){
                note("Выберите проект для чата, проверки сборки или автопилота.");
                load(items->{
                    if(items.isEmpty())row(list,"Создать или импортировать","Сначала добавьте проект",4,()->go(CREATE));
                    for(DragonDashboard.Item item:DragonDashboard.filter(items,"",false,false,this::star))
                        row(list,item.file.getName(),item.kotlin?"Kotlin · чат":"Чат и исправления",14,()->new DragonAI(a,item.file).open(false));
                });
            }
            else if(section==CREATE)create();
            else if(section==PROJECTS)projects();
            else outputs(section);
        }
        if(tablet!=null){
            LinearLayout shell=tablet.box(false,B,0);shell.addView(tablet.rail(this,section),d(64),-1);
            shell.addView(root,new LinearLayout.LayoutParams(0,-1,1));
            s.enter(list);return shell;
        }
        LinearLayout nav=s.box(false);nav.setBackground(s.bg(W,26));nav.setElevation(d(4));s.pad(nav,6,6);
        String[] tabs={"Главная","Библиотека","Настройки"};
        for(int i=0;i<3;i++){
            final int k=i;
            LinearLayout item=s.box(true);item.setGravity(Gravity.CENTER);if(i==0)card(item,L,18);else item.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x206241cf),null,s.bg(W,18)));
            item.addView(i==0?new Glyph(7,V):i==1?new Glyph(5,T):s.menuIcon(1,T),d(27),d(27));
            TextView t=label(tabs[i],13,i==0?V:T,i==0);t.setGravity(Gravity.CENTER);item.addView(t,-1,d(20));
            item.setOnClickListener(v->{if(k==0){if(section==0)scroll.smoothScrollTo(0,0);else go(0);}
                else if(k==1)a.onLibrary();else a.onSettings();});
            nav.addView(item,s.flex(54));
        }
        LinearLayout.LayoutParams dock=new LinearLayout.LayoutParams(-1,-2);dock.setMargins(d(10),d(4),d(10),d(9));root.addView(nav,dock);s.enter(list);return root;
    }
    private void home(){
        LinearLayout header=s.box(false);
        header.addView(s.pic(36,62,77,94),d(36),d(42));gap(header,8);
        header.addView(label("CodeBox Dragon",22,T,true),s.flex(60));
        TextView version=label("4.3.0",13,V,true);
        version.setGravity(Gravity.CENTER);version.setBackground(s.bg(L,16));
        header.addView(version,d(54),d(30));list.addView(header);
        FrameLayout hero=new FrameLayout(a);
        hero.setBackground(s.primary(26));hero.setClipToOutline(true);
        ImageView image=new ImageView(a);hero.addView(image,-1,-1);
        int width=Math.min(d(560),a.getResources().getDisplayMetrics().widthPixels-d(24));
        DragonArtwork.show(image,false,width);
        View shade=new View(a);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
            new int[]{0xf0141039,0x5a211749,0x00151036}));
        hero.addView(shade,-1,-1);
        LinearLayout lower=s.box(false);s.pad(lower,16,14);
        LinearLayout words=s.box(true);
        TextView count=label("Открыть проекты",13,0xfff0eaff,false);
        words.addView(count,-1,d(21));
        words.addView(label("Мои проекты",25,Color.WHITE,true),-1,d(34));
        lower.addView(words,s.flex(56));
        TextView arrow=label("→",23,Color.WHITE,true);
        arrow.setGravity(Gravity.CENTER);arrow.setBackground(s.bg(0x40ffffff,21));
        lower.addView(arrow,d(42),d(42));
        hero.addView(lower,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));
        hero.setForeground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x44ffffff),null,s.bg(W,26)));
        hero.setOnClickListener(v->go(PROJECTS));
        LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(-1,d(DragonDashboard.heroHeight(DragonTabletLayout.widthDp(a)-24)));
        list.addView(hero,size);
        gap(list,12);
        LinearLayout actions=s.box(false);
        actions.addView(tile("Создать и импорт",4,V,W,()->go(CREATE)),s.flex(80));gap(actions,10);
        actions.addView(tile("Dragon AI",14,L,0xff49329c,()->go(AI)),s.flex(80));list.addView(actions);
        gap(list,12);healthCard();
        LinearLayout recent=s.box(true);list.addView(recent);
        heading("Быстрый доступ");
        LinearLayout quick=s.box(false);
        quick.addView(shortcut("Сборки",5,BUILDS),s.flex(56));gap(quick,10);
        quick.addView(shortcut("Журнал",6,LOGS),s.flex(56));list.addView(quick);gap(list,10);
        load(items->{
            count.setText(items.isEmpty()?"Проектов пока нет":"Всего проектов · "+items.size());
            if(items.isEmpty())return;
            File project=DragonDashboard.filter(items,"",false,false,f->false).get(0).file;
            File file=new File(project,s.recent.getString("file:"+project.getName(),""));
            recent.addView(label("Продолжить",18,T,true),-1,d(46));
            row(recent,project.getName(),file.isFile()?file.getName():"Открыть проект",8,()->{
                if(file.isFile())a.resumeSource(project,file);else a.onOpenProject(project);
            });
        });
    }
    static final java.util.concurrent.ExecutorService loader=java.util.concurrent.Executors.newSingleThreadExecutor();
    private void load(java.util.function.Consumer<List<DragonDashboard.Item>> ready){
        scroll.post(()->loader.execute(()->{
            try{
                List<DragonDashboard.Item> items=DragonDashboard.index(manager.listProjects(),s::time);
                a.runOnUiThread(()->{if(scroll.isAttachedToWindow()&&!a.isDestroyed())ready.accept(items);});
            }catch(IOException e){
                a.runOnUiThread(()->{if(scroll.isAttachedToWindow()&&!a.isDestroyed())note("Не удалось прочитать проекты. "+e.getMessage());});
            }
        }));
    }
    private View shortcut(String title,int kind,int section){
        LinearLayout item=s.box(false);card(item,W,14);s.pad(item,10,0);
        item.addView(new Glyph(kind,V),d(25),d(25));gap(item,8);
        item.addView(label(title,15,T,true),s.flex(36));
        item.setOnClickListener(v->go(section));return item;
    }
    private void healthCard(){
        LinearLayout health=s.box(false);s.pad(health,12,9);
        FrameLayout badge=new FrameLayout(a);
        Glyph icon=new Glyph(WAIT,V);
        ProgressBar busy=new ProgressBar(a,null,android.R.attr.progressBarStyleSmall);
        busy.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(V));
        for(View child:new View[]{icon,busy})
            badge.addView(child,new FrameLayout.LayoutParams(d(26),d(26),Gravity.CENTER));
        health.addView(badge,d(40),d(40));gap(health,10);
        LinearLayout words=s.box(true);
        TextView title=s.text("Самодиагностика",16,T,true);
        TextView status=s.text("",14,V,false);
        title.setSingleLine(false);status.setSingleLine(false);
        words.addView(title);words.addView(status);
        health.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        health.addView(s.text("›",25,MUTED,false),d(15),d(36));
        health.setOnClickListener(v->diagnostics());
        health.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        list.addView(health,-1,-2);
        DragonSelfCheck.bind(health,()->{
            DragonStatus state=DragonSelfCheck.result;
            int color=ink(state.level);
            card(health,state.level==OK?0xffe6f7ef:state.level==WARN?0xfffff1da:
                state.level==ERROR?0xffffe9eb:L,16);
            badge.setBackground(s.bg(W,20));
            busy.setVisibility(state.level==WAIT?View.VISIBLE:View.GONE);
            icon.setVisibility(state.level==WAIT?View.GONE:View.VISIBLE);
            icon.kind=state.level;icon.color=color;icon.invalidate();
            String summary=state.heading;
            if(state.level!=WAIT)summary+="  ·  "+android.text.format.DateFormat.format("HH:mm",state.time);
            status.setText(summary);status.setTextColor(color);
            health.setContentDescription("Самодиагностика. "+summary+". Открыть отчёт");
        });
    }
    void diagnostics(){
        LinearLayout body=s.box(true);s.pad(body,16,8);if(tablet!=null)body.setBackgroundColor(B);
        ScrollView sc=new ScrollView(a);sc.addView(body);
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle("Самодиагностика").setView(sc)
            .setPositiveButton("Закрыть",null).setNegativeButton("Повторить",null)
            .setNeutralButton("Настройки",(x,y)->a.onSettings()).create();
        dialog.setOnShowListener(x->{
            dialog.getButton(-2).setOnClickListener(v->DragonSelfCheck.run(a));
            DragonSelfCheck.bind(body,()->{
                DragonStatus state=DragonSelfCheck.result;body.removeAllViews();
                dialog.getButton(-2).setEnabled(state.level!=WAIT);
                TextView status=s.text(state.heading,18,tablet==null?ink(state.level):tablet.ink(state.level),true);
                body.addView(status);
                if(state.level==WAIT){body.addView(new ProgressBar(a));return;}
                body.addView(s.text("Инструменты · "+android.text.format.DateFormat.format("HH:mm:ss",state.time),13,MUTED,false));
                for(Check item:state.items){
                    LinearLayout line=s.box(false);s.pad(line,10,9);line.setBackground(s.bg(tablet!=null&&tablet.dark?W:item.level==ERROR?0xffffe9eb:item.level==WARN?0xfffff1da:B,12));
                    line.addView(new Glyph(item.level,tablet==null?ink(item.level):tablet.ink(item.level)),d(29),d(29));gap(line,7);
                    LinearLayout detail=s.box(true);
                    TextView t=s.text(item.name,15,tablet==null?ink(item.level):tablet.ink(item.level),true);t.setSingleLine(false);detail.addView(t);
                    TextView desc=s.text(item.detail,13,MUTED,false);desc.setSingleLine(false);detail.addView(desc);
                    line.addView(detail,new LinearLayout.LayoutParams(0,-2,1));gap(body,7);body.addView(line);
                }
                if(state.level!=OK){
                    body.addView(s.button("Исправить автоматически",DragonStudio.L,v->{dialog.dismiss();DragonCenter.repair(a);}),-1,d(52));
                }
                sc.scrollTo(0,0);
            });
        });
        dialog.show();
    }
    private void create(){
        heading("Новый проект");
        row(list,"Пустой проект","Java",4,a::onCreateProject);
        row(list,"Проект с макетом","Java / Kotlin",8,()->DragonStarter.choose(a,manager));
        heading("Импорт");
        row(list,"Импорт ZIP","",9,s::pickNew);
        row(list,"GitHub · мои проекты","",10,s::pickGitHub);
        heading("Разработка");
        row(list,"Ветки GitHub","",10,()->new DragonRemotePanel(s).open());
        row(list,"Сборка APK / AAB","Выбрать проект",5,()->go(SELECT));
    }
    private boolean star(File f){return s.recent.getBoolean("star:"+f.getName(),false);}
    private void projects(){
        row(list,"Обслуживание","Копии, кэш и производительность",6,()->DragonControl.open(a));
        row(list,"Корзина","Вернуть проект",3,()->DragonCenter.trash(a));
        EditText input=new EditText(a);input.setSingleLine();input.setHint("Поиск проектов");
        input.setTextColor(T);input.setHintTextColor(MUTED);input.setBackground(s.bg(L,15));s.pad(input,13,0);
        list.addView(input,-1,d(48));gap(list,9);
        LinearLayout order=s.box(false);TextView sort=s.button("",W,null),direction=s.button("",L,null);
        sort.setTextColor(T);direction.setTextColor(T);order.addView(sort,s.flex(48));gap(order,6);order.addView(direction,d(52),d(48));list.addView(order);gap(list,9);
        LinearLayout results=s.box(true);list.addView(results);
        TextView loading=s.text("Загружаем проекты…",15,MUTED,false);results.addView(loading);
        load(index->{
        Runnable render=new Runnable(){public void run(){
            boolean name=s.recent.getBoolean("alpha",false),flip=s.recent.getBoolean("flip",false);
            sort.setText(name?"По названию":"По дате открытия");direction.setText(flip?"↑":"↓");
            direction.setContentDescription("Изменить порядок сортировки");
            results.removeAllViews();
            for(DragonDashboard.Item item:DragonDashboard.filter(index,input.getText().toString(),name,flip,DragonHome.this::star)){
                    File f=item.file;
                    String n=item.key;
                    String lang=item.kotlin?"Kotlin · ":"";
                    String date=android.text.format.DateUtils.getRelativeTimeSpanString(item.time,System.currentTimeMillis(),60000).toString();
                    LinearLayout r=row(results,f.getName(),lang+date,-1,()->a.onOpenProject(f));
                    ImageView image=n.contains("kart")||n.contains("card")?s.pic(46,935,107,103):
                        n.contains("safe")||n.contains("pass")||n.contains("vault")?s.pic(47,1087,104,102):s.pic(51,790,101,100);
                    r.addView(image,0,new LinearLayout.LayoutParams(d(36),d(36)));
                    TextView fav=s.button(star(f)?"★":"☆",W,v->{
                        s.recent.edit().putBoolean("star:"+f.getName(),!star(f)).apply();
                        run();
                    });
                    fav.setTextColor(star(f)?V:MUTED);fav.setContentDescription("Избранное · "+f.getName());
                    r.addView(fav,d(48),d(48));
                    TextView more=s.button("⋮",W,v->s.menu(f));more.setTextColor(T);more.setContentDescription("Меню проекта "+f.getName());
                    r.addView(more,d(48),d(48));
                }
                if(results.getChildCount()==0)results.addView(s.text(index.isEmpty()?"Проектов пока нет":"Ничего не найдено",15,MUTED,false));
        }};
        sort.setOnClickListener(v->{s.recent.edit().putBoolean("alpha",!s.recent.getBoolean("alpha",false)).apply();render.run();});
        direction.setOnClickListener(v->{s.recent.edit().putBoolean("flip",!s.recent.getBoolean("flip",false)).apply();render.run();});
        input.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence c,int i,int n,int h){}
            public void onTextChanged(CharSequence c,int i,int n,int h){}
            public void afterTextChanged(Editable e){input.removeCallbacks(render);input.postDelayed(render,120);}
        });
        render.run();
        });
    }
    private void outputs(int screen){
        int count=0;
        try{
            File[] files=manager.listProjects();
            Arrays.sort(files,(x,y)->Long.compare(s.time(y),s.time(x)));
            for(File project:files){
                String name=project.getName();
                if(screen==SELECT){
                    row(list,name,"",3,()->s.build(project,null));count++;
                }else if(screen==LOGS){
                    File log=new File(a.getFilesDir(),"last-build-"+name+".txt");
                    if(log.isFile()){
                        row(list,name,"История · "+android.text.format.DateFormat.format("dd.MM HH:mm",log.lastModified()),6,()->{
                            DragonCenter.history(a,project);
                        });count++;
                    }
                }else{
                    File folder=new File(new File(a.getFilesDir(),"build-output"),name);
                    if(!folder.getCanonicalFile().equals(folder.getAbsoluteFile()))continue;
                    File[] builds=folder.listFiles();
                    if(builds==null)continue;
                    for(File f:builds)if(f.isFile()&&f.length()>0&&f.getName().matches(".+-signed[.](apk|aab)")&&f.getCanonicalFile().equals(f)){
                        row(list,f.getName(),String.format(Locale.getDefault(),"%.2f МиБ · Действия",f.length()/1048576d),9,()->DragonCenter.output(a,project,f));count++;
                    }
                }
            }
        }catch(IOException e){s.error(e);}
        if(count==0)note(screen==SELECT?"Сначала создайте или импортируйте проект.":screen==LOGS?"Журнал появится после первой сборки.":"Подписанных APK и AAB пока нет.");
        if(screen==BUILDS)row(list,"Собрать проект","APK / AAB",4,()->go(SELECT));
    }
}
