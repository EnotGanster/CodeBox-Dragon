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
    private static final int MUTED=0xff675e76;
    private static final int PROJECTS=1,CREATE=2,BUILDS=3,LOGS=4,SELECT=5;
    private static final String[] titles={"Главная","Мои проекты","Создать и импорт","Готовые сборки","Журнал сборок","Выберите проект"};
    DragonHome(DragonStudio studio,ProjectManager projects){
        s=studio;a=s.a;manager=projects;
        scroll=new ScrollView(a);list=s.box(true);s.pad(list,12,5);
        scroll.addView(list);scroll.setVerticalScrollBarEnabled(false);
    }
    private int d(int x){return s.d(x);}
    private void go(int screen){a.homePage(screen);}
    private void gap(LinearLayout parent,int x){parent.addView(new View(a),d(x),d(x));}
    private void card(View v,int color,int radius){
        GradientDrawable shape=s.bg(color,radius);
        if(color==W)shape.setStroke(1,0xffe8e1f1);
        v.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x267534ca),shape,null));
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
    private static int ink(int level){
        return level==OK?0xff127745:level==WARN?0xffbd5600:level==ERROR?0xffc32338:V;
    }
    private final class Glyph extends View {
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
        LinearLayout v=s.box(false);card(v,W,14);s.pad(v,10,6);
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
            TextView back=s.button("←",B,v->go(0));back.setContentDescription("На главную");
            head.addView(back,d(46),d(48));head.addView(label(titles[section],22,T,true),s.flex(56));list.addView(head);
            if(section==CREATE)create();
            else if(section==PROJECTS)projects();
            else outputs(section);
        }
        LinearLayout nav=s.box(false);nav.setBackgroundColor(W);s.pad(nav,5,4);
        String[] tabs={"Главная","Библиотека","Настройки"};
        for(int i=0;i<3;i++){
            final int k=i;
            LinearLayout item=s.box(true);item.setGravity(Gravity.CENTER);card(item,i==0?L:W,13);
            item.addView(i==0?new Glyph(7,V):i==1?new Glyph(5,T):s.menuIcon(1,T),d(27),d(27));
            TextView t=label(tabs[i],13,i==0?V:T,i==0);t.setGravity(Gravity.CENTER);item.addView(t,-1,d(20));
            item.setOnClickListener(v->{if(k==0){if(section==0)scroll.smoothScrollTo(0,0);else go(0);}
                else if(k==1)a.onLibrary();else a.onSettings();});
            nav.addView(item,s.flex(54));
        }
        root.addView(nav);s.enter(list);return root;
    }
    private void home(){
        LinearLayout header=s.box(false);
        header.addView(s.pic(36,62,77,94),d(40),d(46));gap(header,6);
        header.addView(label("CodeBox Dragon",22,T,true),s.flex(54));
        TextView version=s.text("1.6",14,V,true);version.setGravity(Gravity.CENTER);version.setBackground(s.bg(L,10));
        header.addView(version,d(42),d(30));list.addView(header);
        ImageView hero=new ImageView(a);hero.setScaleType(ImageView.ScaleType.CENTER_CROP);
        hero.setBackground(s.bg(L,18));hero.setClipToOutline(true);hero.setContentDescription("Мои проекты");
        hero.setOnClickListener(v->go(PROJECTS));
        int width=Math.min(d(600),a.getResources().getDisplayMetrics().widthPixels-d(24));
        LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(width,width*5/8);
        size.gravity=Gravity.CENTER_HORIZONTAL;list.addView(hero,size);
        Bitmap cached=s.banner;
        if(cached!=null)hero.setImageBitmap(cached);
        else new Thread(()->{
            try(InputStream in=a.getAssets().open("home.jpg")){
                BitmapFactory.Options opts=new BitmapFactory.Options();opts.inSampleSize=width<900?2:1;
                Bitmap b=BitmapFactory.decodeStream(in,null,opts);
                a.runOnUiThread(()->{if(!a.isDestroyed()){s.banner=b;hero.setImageBitmap(b);}});
            }catch(IOException ignored){}
        },"DragonArtwork").start();
        gap(list,10);LinearLayout actions=s.box(false);
        actions.addView(tile("Мои проекты",3,V,W,()->go(PROJECTS)),s.flex(84));gap(actions,8);
        actions.addView(tile("Создать\nи импорт",4,L,0xff430978,()->go(CREATE)),s.flex(84));list.addView(actions);
        resumeCard();
        heading("Быстрый доступ");
        LinearLayout quick=s.box(false);
        quick.addView(tile("Сборки",5,W,T,()->go(BUILDS)),s.flex(86));gap(quick,6);
        quick.addView(tile("Журнал",6,W,T,()->go(LOGS)),s.flex(86));gap(quick,6);
        LinearLayout health=tile("Самодиагностика",WAIT,W,T,this::diagnostics);
        TextView subtitle=label("Проверяем…",12,V,false);subtitle.setGravity(Gravity.CENTER);health.addView(subtitle,-1,d(18));
        Glyph icon=(Glyph)health.getChildAt(0);
        DragonSelfCheck.bind(health,()->{
            DragonStatus state=DragonSelfCheck.result;
            icon.kind=state.level;icon.color=ink(state.level);icon.invalidate();
            icon.animate().cancel();icon.setRotation(0);
            subtitle.setText(state.heading);subtitle.setTextColor(icon.color);
            health.setContentDescription("Самодиагностика. "+state.heading);
        });
        LinearLayout.LayoutParams wide=s.flex(86);wide.weight=1.65f;
        quick.addView(health,wide);list.addView(quick);gap(list,10);
    }
    private void diagnostics(){
        LinearLayout body=s.box(true);s.pad(body,16,8);
        ScrollView sc=new ScrollView(a);sc.addView(body);
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle("Самодиагностика").setView(sc)
            .setPositiveButton("Закрыть",null).setNegativeButton("Повторить",null)
            .setNeutralButton("Настройки",(x,y)->a.onSettings()).create();
        dialog.setOnShowListener(x->{
            dialog.getButton(-2).setOnClickListener(v->DragonSelfCheck.run(a));
            DragonSelfCheck.bind(body,()->{
                DragonStatus state=DragonSelfCheck.result;body.removeAllViews();
                dialog.getButton(-2).setEnabled(state.level!=WAIT);
                TextView status=s.text(state.heading,18,ink(state.level),true);
                body.addView(status);
                if(state.level==WAIT){body.addView(new ProgressBar(a));return;}
                body.addView(s.text("Инструменты · "+android.text.format.DateFormat.format("HH:mm:ss",state.time),13,MUTED,false));
                for(Check item:state.items){
                    LinearLayout line=s.box(false);s.pad(line,0,7);
                    line.addView(new Glyph(item.level,ink(item.level)),d(29),d(29));gap(line,7);
                    LinearLayout detail=s.box(true);
                    TextView t=s.text(item.name,15,ink(item.level),true);t.setSingleLine(false);detail.addView(t);
                    TextView desc=s.text(item.detail,13,MUTED,false);desc.setSingleLine(false);detail.addView(desc);
                    line.addView(detail,new LinearLayout.LayoutParams(0,-2,1));body.addView(line);
                }
                sc.scrollTo(0,0);
            });
        });
        dialog.show();
    }
    private void resumeCard(){
        try{
            File[] files=manager.listProjects();
            if(files.length==0)return;
            Arrays.sort(files,(x,y)->Long.compare(s.time(y),s.time(x)));
            File project=files[0];
            String path=s.recent.getString("file:"+project.getName(),"");
            File file=new File(project,path);
            heading("Продолжить");
            row(list,project.getName(),file.isFile()?file.getName():"Открыть проект",8,()->{
                if(file.isFile())a.resumeSource(project,file);else a.onOpenProject(project);
            });
        }catch(IOException e){note("Не удалось загрузить проекты. "+e.getMessage());}
    }
    private void create(){
        heading("Новый проект");
        row(list,"Пустой проект","Java",4,a::onCreateProject);
        row(list,"Проект с макетом","Java / Kotlin",8,()->DragonStarter.choose(a,manager));
        heading("Импорт");
        row(list,"Импорт ZIP","",9,s::pickNew);
        row(list,"Из GitHub","",10,s::pickGitHub);
        heading("Разработка");
        row(list,"Ветки GitHub","",10,()->new DragonRemotePanel(s).open());
        row(list,"Сборка APK / AAB","Выбрать проект",5,()->go(SELECT));
    }
    private boolean star(File f){return s.recent.getBoolean("star:"+f.getName(),false);}
    private void projects(){
        EditText input=new EditText(a);input.setSingleLine();input.setHint("Поиск проектов");
        input.setTextColor(T);input.setHintTextColor(MUTED);input.setBackground(s.bg(L,15));s.pad(input,13,0);
        list.addView(input,-1,d(48));gap(list,9);
        LinearLayout order=s.box(false);TextView sort=s.button("",W,null),direction=s.button("",L,null);
        order.addView(sort,s.flex(46));gap(order,6);order.addView(direction,d(52),d(46));list.addView(order);gap(list,9);
        LinearLayout results=s.box(true);list.addView(results);
        Runnable render=new Runnable(){public void run(){
            boolean name=s.recent.getBoolean("alpha",false),flip=s.recent.getBoolean("flip",false);
            sort.setText(name?"По названию":"По дате открытия");direction.setText(flip?"↑":"↓");
            direction.setContentDescription("Изменить порядок сортировки");
            results.removeAllViews();
            try{
                File[] files=manager.listProjects();
                Arrays.sort(files,(x,y)->{
                    int cmp=Boolean.compare(star(y),star(x));if(cmp!=0)return cmp;
                    int by=name?x.getName().compareToIgnoreCase(y.getName()):Long.compare(s.time(y),s.time(x));
                    return flip?-by:by;
                });
                String filter=input.getText().toString().trim().toLowerCase(Locale.ROOT);
                for(File f:files){
                    String n=f.getName().toLowerCase(Locale.ROOT);
                    if(!n.contains(filter))continue;
                    String lang=new File(f,".dragon-kotlin").exists()?"Kotlin · ":"";
                    String date=android.text.format.DateUtils.getRelativeTimeSpanString(s.time(f),System.currentTimeMillis(),60000).toString();
                    LinearLayout r=row(results,f.getName(),lang+date,-1,()->a.onOpenProject(f));
                    ImageView image=n.contains("kart")||n.contains("card")?s.pic(46,935,107,103):
                        n.contains("safe")||n.contains("pass")||n.contains("vault")?s.pic(47,1087,104,102):s.pic(51,790,101,100);
                    r.addView(image,0,new LinearLayout.LayoutParams(d(41),d(41)));
                    TextView fav=s.button(star(f)?"★":"☆",W,v->{
                        s.recent.edit().putBoolean("star:"+f.getName(),!star(f)).apply();
                        run();
                    });
                    fav.setTextColor(star(f)?V:MUTED);fav.setContentDescription("Избранное · "+f.getName());
                    r.addView(fav,d(42),d(48));
                    TextView more=s.button("⋮",W,v->s.menu(f));more.setContentDescription("Меню проекта "+f.getName());
                    r.addView(more,d(42),d(48));
                }
                if(results.getChildCount()==0)results.addView(s.text(files.length==0?"Проектов пока нет":"Ничего не найдено",15,MUTED,false));
            }catch(IOException e){s.error(e);}
        }};
        sort.setOnClickListener(v->{s.recent.edit().putBoolean("alpha",!s.recent.getBoolean("alpha",false)).apply();render.run();});
        direction.setOnClickListener(v->{s.recent.edit().putBoolean("flip",!s.recent.getBoolean("flip",false)).apply();render.run();});
        input.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence c,int i,int n,int h){}
            public void onTextChanged(CharSequence c,int i,int n,int h){}
            public void afterTextChanged(Editable e){render.run();}
        });
        render.run();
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
                        row(list,name,"Последняя сборка · "+android.text.format.DateFormat.format("dd.MM HH:mm",log.lastModified()),6,()->{
                            DragonBuildWindow window=new DragonBuildWindow(a,project,true);window.show(null);window.openLog();
                        });count++;
                    }
                }else{
                    File folder=new File(new File(a.getFilesDir(),"build-output"),name);
                    if(!folder.getCanonicalFile().equals(folder.getAbsoluteFile()))continue;
                    File[] builds=folder.listFiles();
                    if(builds==null)continue;
                    for(File f:builds)if(f.isFile()&&f.length()>0&&f.getName().matches(".+-signed[.](apk|aab)")&&f.getCanonicalFile().equals(f)){
                        row(list,f.getName(),String.format(Locale.getDefault(),"%.2f МиБ · Сохранить",f.length()/1048576d),9,()->s.save(f));count++;
                    }
                }
            }
        }catch(IOException e){s.error(e);}
        if(count==0)note(screen==SELECT?"Сначала создайте или импортируйте проект.":screen==LOGS?"Журнал появится после первой сборки.":"Подписанных APK и AAB пока нет.");
        if(screen==BUILDS)row(list,"Собрать проект","APK / AAB",4,()->go(SELECT));
    }
}
