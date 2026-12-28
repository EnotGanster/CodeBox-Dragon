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
        pad(actions,0,14);list.addView(actions);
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
    void menu(File f){
        new DragonMenu(this,f.getName(),"Мои проекты").project(f,false);
    }
    void error(Exception e){new AlertDialog.Builder(a).setTitle("CodeBox Dragon").setMessage(e.getMessage()==null?e.toString():e.getMessage()).setPositiveButton("Закрыть",null).show();}
    void pickNew(){
        try{a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip"),IMPORT);}
        catch(Exception e){error(e);}
    }
    void save(File f){
        pending=f.getAbsolutePath();
        try{a.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType(f.isDirectory()?"application/zip":f.getName().endsWith(".apk")?"application/vnd.android.package-archive":"application/octet-stream")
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
    void transfer(Uri uri,File src,String name){
        ProgressDialog wait=ProgressDialog.show(a,"",src==null?"Импорт проекта…":"Сохранение…",true,false);
        new Thread(()->{
            File temp=null,created=null;Exception failure=null;
            ProjectManager pm=new ProjectManager(a);
            try{
                if(src==null){
                    created=pm.createEmpty(name);
                    new ZipImportManager(a).extractZipDetailed(uri,created,false);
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
        t.setContentDescription("Собрать APK. Удерживайте для выбора формата");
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
        new Sheet(project).show(false);
    }
    final class Sheet {
        final File project;
        final Dialog dialog=new Dialog(a);
        final LinearLayout panel=box(true);
        final TextView apk=button("APK",L,v->start(false)),aab=button("AAB",L,v->start(true));
        final TextView status=text("",18,T,true);
        final LinearLayout result=box(true);
        final ProgressBar progress=new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);
        final TextView log=text("",12,T,false);
        final TextView toggle=button("Журнал сборки                    ⌄",W,v->{
            log.setVisibility(log.getVisibility()==View.GONE?View.VISIBLE:View.GONE);
            if(log.isShown())enter(log);
        });
        Sheet(File f){project=f;}
        void show(boolean bundle){
            if(a.getCurrentFocus()!=null)((android.view.inputmethod.InputMethodManager)a.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(a.getCurrentFocus().getWindowToken(),0);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            ScrollView scroll=new ScrollView(a);scroll.addView(panel);
            panel.setBackground(bg(W,19));pad(panel,12,10);
            View grip=new View(a);grip.setBackground(bg(0xffd3c8e3,3));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(d(42),d(5));lp.gravity=Gravity.CENTER_HORIZONTAL;
            panel.addView(grip,lp);grip.setOnClickListener(v->{if(!running.get())dialog.dismiss();});
            LinearLayout head=box(false);head.addView(text("Сборка",21,T,true),flex(57));
            head.addView(apk,d(72),d(36));head.addView(aab,d(72),d(36));panel.addView(head);
            panel.addView(status,-1,d(48));pad(status,12,0);
            panel.addView(progress,-1,d(8));panel.addView(result);panel.addView(toggle,-1,d(53));
            log.setSingleLine(false);log.setTextIsSelectable(true);log.setTypeface(Typeface.MONOSPACE);
            log.setVisibility(View.GONE);panel.addView(log);
            dialog.setContentView(scroll);
            Window win=dialog.getWindow();win.setBackgroundDrawable(new ColorDrawable(0));
            win.setGravity(Gravity.BOTTOM|Gravity.RIGHT);win.setDimAmount(.06f);
            dialog.show();
            int width=a.getResources().getConfiguration().screenWidthDp;
            win.setLayout(width>=700?a.getResources().getDisplayMetrics().widthPixels-d(Math.min(294,width*28/100)):-1,-2);
            enter(panel);start(bundle);
        }
        void start(boolean bundle){
            if(!running.compareAndSet(false,true)){Toast.makeText(a,"Сборка уже запущена",0).show();dialog.dismiss();return;}
            dialog.setCanceledOnTouchOutside(false);dialog.setCancelable(false);apk.setEnabled(false);aab.setEnabled(false);
            apk.setBackground(bg(bundle?L:V,10));apk.setTextColor(bundle?T:W);
            aab.setBackground(bg(bundle?V:L,10));aab.setTextColor(bundle?W:T);
            result.removeAllViews();status.setBackground(bg(L,10));status.setTextColor(V);
            status.setText(bundle?"Собираем AAB…":"Собираем APK…");
            progress.setIndeterminate(true);progress.setVisibility(View.VISIBLE);
            log.setText(project.getName());toggle.setVisibility(View.GONE);log.setVisibility(View.GONE);
            new Thread(()->{
                StringBuilder report=new StringBuilder();File file=null;
                try{
                    DragonApkBuilder.observer.set(label->a.runOnUiThread(()->{
                        if(dialog.isShowing()&&!a.isDestroyed())status.setText(label);
                    }));
                    for(int i=0;i<300&&DragonApplication.STATUS_RUNNING.equals(DragonApplication.getToolchainStatus(a));i++){
                        if(i==0)DragonApkBuilder.progress("Подготовка инструментов…");
                        Thread.sleep(200);
                    }
                    if(bundle){
                        DragonAabModuleBuilder.Result module=DragonAabModuleBuilder.prepare(a,project);
                        report.append(module.details);
                        if(module.success){
                            DragonAabArchiveBuilder.Result archive=DragonAabArchiveBuilder.assemble(a,module.baseModuleZip);
                            report.append("\n").append(archive.details);
                            if(archive.success){
                                DragonApkBuilder.progress("Подпись AAB…");
                                DragonAabJarSigner.Result signed=DragonAabJarSigner.sign(a,archive.unsignedBundle);
                                report.append("\n").append(signed.details);if(signed.success)file=signed.signedBundle;
                            }
                        }
                    }else{
                        DragonApkBuildFlow.Result signed=DragonApkBuildFlow.buildAndSign(a,project);
                        report.append(signed.details);if(signed.success)file=signed.signedApk;
                    }
                }catch(Exception|LinkageError e){report.append("\n").append(e);}
                finally{DragonApkBuilder.observer.remove();running.set(false);}
                final File output=file;
                a.runOnUiThread(()->finish(bundle,output,report.toString()));
            }).start();
        }
        void finish(boolean bundle,File file,String details){
            if(a.isDestroyed()||a.isFinishing()||!dialog.isShowing())return;
            dialog.setCancelable(true);dialog.setCanceledOnTouchOutside(true);
            apk.setEnabled(true);aab.setEnabled(true);progress.setVisibility(View.GONE);
            toggle.setVisibility(View.VISIBLE);log.setText(details);
            boolean ok=file!=null&&file.isFile()&&file.length()>0;
            status.setBackground(bg(ok?0xffdcf9e9:0xffffe7ed,11));status.setTextColor(ok?0xff005532:0xff981c40);
            status.setText(ok?"✓   Сборка успешна":"Ошибка сборки");
            if(ok){
                TextView seal=text(bundle?"Подпись AAB проверена":"Подпись APK v2 проверена",15,0xff087663,true);
                seal.setGravity(Gravity.CENTER);seal.setSingleLine(false);pad(seal,6,8);result.addView(seal,-1,-2);
                result.addView(text("   "+file.getName(),16,T,true),-1,d(48));
                if(bundle)result.addView(button("Сохранить AAB",V,v->save(file)),-1,d(46));
                else result.addView(pair("Установить",v->DragonTabletApkInstaller.install(a,project,null),"Сохранить",v->save(file),46));
            }else log.setVisibility(View.VISIBLE);
            enter(result);
        }
    }
}
