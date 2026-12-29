package com.example.codeboxtest;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import android.net.Uri;
import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

final class DragonStudio {
    final MainActivity a;
    final SharedPreferences recent;
    static final int V=0xff680dcc,L=0xffebdfff,T=0xff1b1233,W=0xffffffff,B=0xfffbf9ff;
    static final int SAVE=7031, IMPORT=7032;
    static final AtomicBoolean running=new AtomicBoolean();
    String pending;
    DragonStudio(MainActivity a){
        this.a=a;
        recent=a.getSharedPreferences("studio",0);
        a.getWindow().setStatusBarColor(B);
        a.getWindow().setNavigationBarColor(W);
        a.getWindow().getDecorView().setSystemUiVisibility(8192|16);
    }
    int d(int n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
    LinearLayout box(boolean column){
        LinearLayout l=new LinearLayout(a);
        l.setOrientation(column?1:0);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    void pad(View v,int x,int y){v.setPadding(d(x),d(y),d(x),d(y));}
    LinearLayout.LayoutParams flex(int h){return new LinearLayout.LayoutParams(0,d(h),1);}
    GradientDrawable bg(int color,int radius){
        GradientDrawable g=new GradientDrawable();
        g.setColor(color);g.setCornerRadius(d(radius));return g;
    }
    TextView text(String s,int size,int color,boolean bold){
        TextView t=new TextView(a);t.setText(s);t.setTextColor(color);t.setTextSize(size);
        t.setGravity(Gravity.CENTER_VERTICAL);t.setSingleLine();
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if(bold)t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }
    TextView button(String s,int color,View.OnClickListener click){
        TextView t=text(s,17,color==V?W:color==L?0xff430978:T,true);
        t.setGravity(Gravity.CENTER);pad(t,5,0);
        t.setAutoSizeTextTypeUniformWithConfiguration(11,17,1,2);
        t.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x387734d2),bg(color,11),null));
        t.setOnClickListener(click);return t;
    }
    void enter(View v){
        v.setAlpha(0);v.setTranslationY(d(11));
        v.animate().alpha(1).translationY(0).setDuration(230).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
    }
    // Decode only the illustration or icon needed from the approved artwork.
    private final android.util.LruCache<String,Bitmap> pictures=new android.util.LruCache<>(12);
    Bitmap art(boolean tablet,int x,int y,int w,int h){
        String key=tablet+"/"+x+"/"+y+"/"+w+"/"+h;
        Bitmap bitmap=pictures.get(key);
        if(bitmap==null){bitmap=decode(tablet,x,y,w,h);pictures.put(key,bitmap);}
        return bitmap;
    }
    Bitmap decode(boolean tablet,int x,int y,int w,int h){
        int id=a.getResources().getIdentifier(tablet?"studio_tablet":"studio_phone","drawable",a.getPackageName());
        try(InputStream in=a.getResources().openRawResource(id)){
            BitmapRegionDecoder decoder=BitmapRegionDecoder.newInstance(in,false);
            try{return decoder.decodeRegion(new Rect(x,y,x+w,y+h),null);}
            finally{decoder.recycle();}
        }catch(IOException e){throw new IllegalStateException(e);}
    }
    ImageView pic(int x,int y,int w,int h){
        ImageView v=new ImageView(a);v.setImageBitmap(art(false,x,y,w,h));return v;
    }
    LinearLayout pair(String first,View.OnClickListener one,String second,View.OnClickListener two,int height){
        LinearLayout p=box(false);p.addView(button(first,V,one),flex(height));
        p.addView(new View(a),d(7),1);p.addView(button(second,L,two),flex(height));return p;
    }
    long time(File f){return recent.getLong("open:"+f.getName(),f.lastModified());}
    void opened(File f){recent.edit().putLong("open:"+f.getName(),System.currentTimeMillis()).apply();}
    View home(ProjectManager manager){
        LinearLayout page=box(true);page.setBackgroundColor(B);
        ScrollView scroll=new ScrollView(a);scroll.setVerticalScrollBarEnabled(false);
        page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout list=box(true);scroll.addView(list);pad(list,9,6);
        LinearLayout head=box(false);
        head.addView(pic(36,62,77,94),d(51),d(54));
        TextView name=text("CodeBox Dragon",22,T,true);
        name.setAutoSizeTextTypeUniformWithConfiguration(13,23,1,2);
        head.addView(name,flex(58));
        ImageView gear=pic(482,82,52,52);pad(gear,9,9);gear.setContentDescription("Настройки");
        gear.setOnClickListener(v->a.onSettings());head.addView(gear,d(46),d(46));
        list.addView(head);
        ImageView hero=pic(20,168,525,376);hero.setContentDescription("Мои проекты");
        hero.setAdjustViewBounds(true);hero.setScaleType(ImageView.ScaleType.FIT_XY);
        int width=a.getResources().getDisplayMetrics().widthPixels-d(18);
        LinearLayout.LayoutParams heroSize=new LinearLayout.LayoutParams(Math.min(width,d(500)),Math.min(width,d(500))*376/525);
        heroSize.gravity=Gravity.CENTER_HORIZONTAL;
        list.addView(hero,heroSize);
        LinearLayout actions=pair("＋  Создать",v->a.onCreateProject(),"⤓  Импорт ZIP",v->pickNew(),54);
        actions.getChildAt(2).setOnLongClickListener(v->{pickGitHub();return true;});
        pad(actions,0,14);list.addView(actions);
        list.addView(button("+  Проект с макетом · Java / Kotlin",L,v->DragonStarter.choose(a,manager)),-1,d(50));
        list.addView(button("GitHub  ·  Ветки и сборка",L,v->new DragonRemotePanel(this).open()),-1,d(48));
        list.addView(button("Обновить инструменты из APK",W,v->refreshTools()),-1,d(46));
        TextView title=text("Недавние",22,T,true);pad(title,6,6);list.addView(title);
        try{
            File[] files=manager.listProjects();
            Arrays.sort(files,(f,g)->Long.compare(time(g),time(f)));
            if(files.length==0)list.addView(text("Создайте проект или откройте ZIP",15,T,false),-1,d(64));
            for(File f:files){
                LinearLayout row=box(false);row.setBackground(bg(W,14));row.setElevation(d(2));pad(row,7,5);
                String n=f.getName().toLowerCase(Locale.ROOT);
                ImageView icon=n.contains("kart")||n.contains("card")?pic(46,935,107,103):
                    n.contains("safe")||n.contains("pass")||n.contains("vault")?pic(47,1087,104,102):pic(51,790,101,100);
                row.addView(icon,d(59),d(59));
                LinearLayout details=box(true);pad(details,10,0);
                details.addView(text(f.getName(),19,T,true));
                details.addView(text(android.text.format.DateUtils.getRelativeTimeSpanString(time(f),System.currentTimeMillis(),60000).toString(),14,0xff615772,false));
                row.addView(details,flex(64));ImageView more=new ImageView(a);
                more.setImageResource(a.getResources().getIdentifier("dg_more","drawable",a.getPackageName()));
                more.setColorFilter(V);pad(more,10,10);more.setBackground(bg(0xfff6efff,14));
                more.setContentDescription("Меню проекта "+f.getName());
                more.setOnClickListener(v->menu(f));row.addView(more,d(48),d(48));
                row.setOnClickListener(v->a.onOpenProject(f));
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(d(2),d(6),d(2),d(6));list.addView(row,lp);
            }
        }catch(IOException e){error(e);}
        LinearLayout nav=box(false);nav.setBackgroundColor(W);pad(nav,5,5);
        String[] titles={"Проекты","Библиотека","Настройки"};
        for(int i=0;i<3;i++){
            final int k=i;LinearLayout item=box(true);item.setGravity(Gravity.CENTER);
            if(k==0)item.setBackground(bg(L,12));
            item.addView(pic(new int[]{82,259,438}[i],1257,50,50),d(29),d(29));
            item.addView(text(titles[i],13,k==0?V:T,k==0));
            item.setOnClickListener(v->{if(k==0)scroll.smoothScrollTo(0,0);else if(k==1)a.onLibrary();else a.onSettings();});
            nav.addView(item,flex(57));
        }
        page.addView(nav);enter(list);return page;
    }
    View menuIcon(final int index,final int ink){
        final Path path=new Path();
        String[] shapes={"2,19 2,5 9,5 11,8 20,8 20,11;2,19 5,11 22,11 19,19 2,19", "19.73,9.93 21.88,10.44 21.88,13.56 19.73,14.07 18.93,16.00 20.09,17.88 17.88,20.09 16.00,18.93 14.07,19.73 13.56,21.88 10.44,21.88 9.93,19.73 8.00,18.93 6.12,20.09 3.91,17.88 5.07,16.00 4.27,14.07 2.12,13.56 2.12,10.44 4.27,9.93 5.07,8.00 3.91,6.12 6.12,3.91 8.00,5.07 9.93,4.27 10.44,2.12 13.56,2.12 14.07,4.27 16.00,5.07 17.88,3.91 20.09,6.12 18.93,8.00 19.73,9.93", "12,2 12,15;7,10 12,15 17,10;3,15 3,21 21,21 21,15", "12,16 12,3;7,8 12,3 17,8;3,15 3,21 21,21 21,15", "2,7 12,2 22,7 12,12 2,7;2,12 12,17 22,12;2,17 12,22 22,17", "3,6 21,6;9,6 9,3 15,3 15,6;5,6 6,21 18,21 19,6;10,10 10,17;14,10 14,17"};
        for(String line:shapes[index].split(";")){
            boolean first=true;
            for(String point:line.split(" ")){
                String[] xy=point.split(",");
                float x=Float.parseFloat(xy[0]),y=Float.parseFloat(xy[1]);
                if(first)path.moveTo(x,y);else path.lineTo(x,y);
                first=false;
            }
        }
        if(index==1)path.addCircle(12,12,3.2f,Path.Direction.CW);
        final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        pen.setColor(ink);pen.setStyle(Paint.Style.STROKE);
        pen.setStrokeJoin(Paint.Join.ROUND);pen.setStrokeCap(Paint.Cap.ROUND);pen.setStrokeWidth(1.8f);
        View icon=new View(a){
            @Override protected void onDraw(Canvas c){
                c.save();c.scale(getWidth()/36f,getHeight()/36f);c.translate(6,6);
                c.drawPath(path,pen);c.restore();
            }
        };
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        icon.setBackground(bg(index==1?0x33ffffff:0xbfffffff,11));
        return icon;
    }
    void menu(final File f){
        new DragonMenu(this,f.getName(),"Мои проекты").project(f,false);
    }
    void error(Exception e){new AlertDialog.Builder(a).setTitle("CodeBox Dragon").setMessage(e.getMessage()==null?e.toString():e.getMessage()).setPositiveButton("Закрыть",null).show();}
    private void refreshTools(){
        new AlertDialog.Builder(a).setTitle("Обновить инструменты?")
          .setMessage("Заменить Android SDK (android.jar), ECJ, D8 и Bundletool версиями из установленного Dragon? Ручные замены этих файлов будут потеряны.")
          .setNegativeButton("Отмена",null).setPositiveButton("Обновить",(dialog,i)->{
            if(!running.compareAndSet(false,true)){error(new IOException("Дождитесь окончания сборки"));return;}
            DragonProgress wait=DragonProgress.open(a,"Обновление…");
            new Thread(()->{
                try{
                    DragonToolchainInitializer.Result result=DragonToolchainInitializer.install(a,true);
                    a.runOnUiThread(()->{
                        if(!a.isDestroyed())new AlertDialog.Builder(a).setTitle("Обновлено файлов: "+result.installedCount)
                            .setMessage(result.details).setPositiveButton("Закрыть",null).show();
                    });
                }catch(Exception e){a.runOnUiThread(()->{if(!a.isDestroyed())error(e);});}
                finally{running.set(false);a.runOnUiThread(()->{if(!a.isDestroyed())wait.dismiss();});}
            },"DragonRefresh").start();
          }).show();
    }
    private void pickGitHub(){
        LinearLayout form=new LinearLayout(a);
        form.setOrientation(LinearLayout.VERTICAL);
        pad(form,18,6);
        EditText repo=new EditText(a), name=new EditText(a);
        repo.setSingleLine();repo.setHint("owner/repository или URL ветки");
        name.setSingleLine();name.setHint("Имя нового проекта");
        form.addView(repo);form.addView(name);
        new AlertDialog.Builder(a).setTitle("Открытый проект GitHub").setView(form)
            .setNegativeButton("Отмена",null).setPositiveButton("Скачать ZIP",(dialog,i)->{
                String value=repo.getText().toString().trim();
                try {
                    DragonGitHub.archive(value);
                    transfer(null,null,name.getText().toString().trim(),value);
                } catch(IOException e) {error(e);}
            }).show();
    }
    void pickNew(){
        try{a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip"),IMPORT);}
        catch(Exception e){error(e);}
    }
    void save(File f){
        pending=f.getAbsolutePath();
        try{a.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType((f.isDirectory()||f.getName().endsWith(".zip"))?"application/zip":f.getName().endsWith(".apk")?"application/vnd.android.package-archive":"application/octet-stream")
            .putExtra(Intent.EXTRA_TITLE,f.getName()+(f.isDirectory()?".zip":"")),SAVE);}
        catch(Exception e){pending=null;error(e);}
    }
    void result(int code,Uri uri){
        if(code==IMPORT){
            if(uri==null)return;
            EditText input=new EditText(a);input.setHint("MyApp");input.setSingleLine();
            new AlertDialog.Builder(a).setTitle("Импорт ZIP в новый проект").setView(input).setNegativeButton("Отмена",null)
                .setPositiveButton("Импортировать",(dlg,i)->transfer(uri,null,input.getText().toString().trim())).show();
        }else{
            String path=pending;pending=null;
            if(uri!=null&&path!=null)transfer(uri,new File(path),null);
        }
    }
    void transfer(Uri uri,File src,String name){transfer(uri,src,name,null);}
    private void transfer(Uri uri,File src,String name,String github){
        transfer(uri,src,name,github,null);
    }
    void transfer(Uri uri,File src,String name,String github,DragonRemote remote){
        DragonProgress wait=DragonProgress.open(a,src==null?"Импорт проекта…":"Сохранение…");
        new Thread(()->{
            File temp=null,created=null;Exception failure=null;
            ProjectManager pm=new ProjectManager(a);
            try{
                if(src==null){
                    created=pm.createEmpty(name);
                    if(github!=null || remote!=null) {
                        temp=File.createTempFile("github-",".zip",a.getCacheDir());
                        if(remote!=null)remote.download(temp);else DragonGitHub.download(github,temp);
                    }
                    new ZipImportManager(a).extractZipDetailed(temp==null?uri:Uri.fromFile(temp),created,false);
                }else{
                    File file=src;
                    if(src.isDirectory()){
                        temp=File.createTempFile("project",".zip",a.getCacheDir());
                        file=DragonProjectZipExporter.export(pm.findProject(src.getName()),temp).archive;
                    }
                    try(InputStream in=new FileInputStream(file);OutputStream out=a.getContentResolver().openOutputStream(uri,"wt")){
                        if(out==null)throw new IOException("Нет доступа к файлу");
                        byte[] buf=new byte[65536];int read;while((read=in.read(buf))!=-1)out.write(buf,0,read);
                    }
                }
            }catch(Exception e){
                failure=e;
                if(created!=null)created.delete(); // only an empty directory
            }finally{if(temp!=null)temp.delete();}
            final Exception err=failure;final File opened=created;
            a.runOnUiThread(()->{
                if(a.isDestroyed()||a.isFinishing())return;
                wait.dismiss();if(err!=null)error(err);
                else if(opened!=null)a.onOpenProject(opened);
                else Toast.makeText(a,"Файл сохранён",Toast.LENGTH_SHORT).show();
            });
        }).start();
    }
    TextView runButton(File f,DragonPhoneTabWorkspace w,int color){
        TextView t=button("Собрать",color,v->build(f,w));
        t.setHorizontallyScrolling(false);
        t.setMaxLines(1);
        t.setAutoSizeTextTypeUniformWithConfiguration(10,16,1,android.util.TypedValue.COMPLEX_UNIT_DIP);
        t.setContentDescription("Открыть сборку. Удерживайте для выбора формата");
        t.setOnLongClickListener(v->{
            new DragonMenu(this,f.getName(),"Формат сборки").showFormats(f,w);
            return true;
        });
        return t;
    }
    View banner(File f,DragonPhoneTabWorkspace w,View.OnClickListener menu){
        LinearLayout bar=box(false);
        bar.setBackground(new BitmapDrawable(a.getResources(),art(true,510,0,806,150)));
        LinearLayout label=box(false);
        label.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,new int[]{0xf31b0d42,0x991b0d42,0x001b0d42}));
        ImageView logo=new ImageView(a);
        // White line mark from the tablet illustration
        logo.setImageBitmap(art(true,24,10,92,100));
        label.addView(logo,d(51),d(52));
        TextView name=text(" CodeBox Dragon   │   "+f.getName(),18,W,true);
        name.setShadowLayer(5,0,1,0xff211338);label.addView(name,flex(68));
        label.setOnClickListener(v->a.onBackPressed());bar.addView(label,flex(68));
        TextView run=runButton(f,w,W);run.setTextColor(V);
        bar.addView(run,d(113),d(40));
        TextView more=button("⋮",0,menu);more.setTextColor(W);bar.addView(more,d(46),d(48));return bar;
    }
    View editor(File f,DragonPhoneTabWorkspace w){
        boolean wide=a.getResources().getConfiguration().screenWidthDp>=700;
        LinearLayout outer=box(true);outer.setBackgroundColor(W);
        if(wide)outer.addView(banner(f,w,v->w.more(v)));
        else{
            LinearLayout bar=box(false);pad(bar,4,5);
            bar.addView(button("←",W,v->w.requestClose()),d(43),d(48));
            bar.addView(text(f.getName(),20,T,true),flex(50));
            bar.addView(runButton(f,w,V),d(110),d(40));
            bar.addView(button("⋮",W,v->w.more(v)),d(40),d(46));outer.addView(bar);
        }
        LinearLayout content=box(false);
        outer.addView(content,new LinearLayout.LayoutParams(-1,0,1));
        if(wide){
            LinearLayout side=box(true);side.setBackgroundColor(B);pad(side,8,6);
            side.addView(text("Файлы проекта",17,T,true),-1,d(43));
            ScrollView scroll=new ScrollView(a);LinearLayout tree=box(true);
            scroll.addView(tree);side.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
            branch(tree,f,w,0);
            side.addView(button("↓  Импорт ZIP",L,v->{
                if(w.ready())a.importFromEditor(f);
            }),-1,d(44));
            side.addView(new View(a),1,d(6));
            side.addView(button("↑  Экспорт ZIP",L,v->{if(w.ready())save(f);}),-1,d(44));
            content.addView(side,d(Math.min(294,a.getResources().getConfiguration().screenWidthDp*28/100)),-1);
        }
        content.addView(w.getView(),new LinearLayout.LayoutParams(0,-1,1));enter(outer);return outer;
    }
    void branch(LinearLayout parent,File dir,DragonPhoneTabWorkspace w,int depth){
        File[] children=dir.listFiles();if(children==null||depth>40)return;
        Arrays.sort(children,(x,y)->x.isDirectory()==y.isDirectory()?x.getName().compareToIgnoreCase(y.getName()):x.isDirectory()?-1:1);
        for(File child:children){
            if(java.nio.file.Files.isSymbolicLink(child.toPath())||child.getName().startsWith("."))continue;
            boolean folder=child.isDirectory();
            TextView item=text((folder?"›   ":"    ")+child.getName(),14,folder?V:T,folder);
            item.setPadding(d(Math.min(depth*10,60)),0,0,0);parent.addView(item,-1,d(39));
            if(folder){
                LinearLayout group=box(true);parent.addView(group);group.setVisibility(View.GONE);
                item.setOnClickListener(v->{
                    boolean expand=group.getVisibility()!=View.VISIBLE;
                    if(expand&&group.getChildCount()==0)branch(group,child,w,depth+1);
                    group.setVisibility(expand?View.VISIBLE:View.GONE);
                    item.setText((expand?"⌄   ":"›   ")+child.getName());if(expand)enter(group);
                });
                if(w.getFile()!=null&&w.getFile().getPath().startsWith(child.getPath()+"/"))item.performClick();
            }else item.setOnClickListener(v->w.openFile(child));
        }
    }
    void build(File project,DragonPhoneTabWorkspace w){
        if(w!=null&&!w.ready())return;
        openBuild(project,w,null);
    }
    void openBuild(File project,DragonPhoneTabWorkspace editor,Boolean autoStart){
        View focus=a.getCurrentFocus();
        if(focus!=null)((android.view.inputmethod.InputMethodManager)a.getSystemService(Context.INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(focus.getWindowToken(),0);
        new DragonBuildWindow(a,project,editor==null).show(autoStart);
    }
}
