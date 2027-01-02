package com.example.codeboxtest;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.text.*;
import android.text.style.ForegroundColorSpan;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.Locale;

final class DragonBuildWindow {
    private int BG=0xff111225,CARD=0xff1e2039;
    private static final int GRAY=0xff3e4265,
        BLUE=0xff3455b3,VIOLET=0xff6241cf,PURPLE=0xff5641a9,TEAL=0xff146c65,
        STEEL=0xff2e5b77,GREEN=0xff6bebb2,MUTED=0xffc4cce1;
    private final MainActivity a;
    private final File project;
    private final Dialog dialog;
    private final LinearLayout page,actions;
    private final TextView status,sdk,percent;
    private final ProgressBar bar;
    private DragonLog log;
    private int priorOrientation;
    private boolean busy;
    private volatile DragonCompilerService.Job compiler;
    private String phase="IDLE";
    private long startedAt;
    private String summary="";

    private TabletStudio tablet;
    private LinearLayout stageColumn;
    private final StudioStages stages=new StudioStages();
    private final TextView[] stageRows=new TextView[5];
    private TextView tail,artifact;
    private LinearLayout phoneDetails;
    private ImageView artwork;
    private android.animation.ObjectAnimator glow;
    private boolean aab;
    private void setupStudio(){
        FrameLayout header=new FrameLayout(a);
        header.setBackground(bg(CARD,21));header.setClipToOutline(true);
        artwork=new ImageView(a);tablet.paint(artwork);header.addView(artwork,-1,-1);
        View shade=new View(a);shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            new int[]{0xff21163b,0xdd291849,0x22291849}));header.addView(shade,-1,-1);
        artifact=text(project.getName(),22,-1,true);artifact.setTextColor(-1);artifact.setGravity(Gravity.CENTER_VERTICAL);
        artifact.setSingleLine();artifact.setEllipsize(TextUtils.TruncateAt.END);
        artifact.setPadding(dp(18),0,dp(18),0);header.addView(artifact,-1,-1);
        stageColumn.addView(header,-1,dp(112));
        glow=android.animation.ObjectAnimator.ofFloat(artwork,View.ALPHA,1f,.52f,1f);
        glow.setDuration(2100);glow.setRepeatCount(-1);
        artwork.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
            public void onViewDetachedFromWindow(View v){glow.cancel();}
            public void onViewAttachedToWindow(View v){}
        });
    }
    private void showStages(){
        LinearLayout group=card();
        if(tablet==null){
            TextView toggle=text("Этапы и журнал  ▾",15,-1,true);
            toggle.setMinHeight(dp(48));toggle.setGravity(Gravity.CENTER_VERTICAL);
            group.addView(toggle,-1,-2);
            LinearLayout details=column();phoneDetails=details;details.setVisibility(View.GONE);
            group.addView(details,-1,-2);
            toggle.setOnClickListener(v->{
                boolean open=details.getVisibility()!=View.VISIBLE;
                details.setVisibility(open?View.VISIBLE:View.GONE);
                toggle.setText(open?"Этапы и журнал  ▴":"Этапы и журнал  ▾");
                if(open)refreshStages();
            });
            group=details;
        }
        for(int i=0;i<5;i++){
            stageRows[i]=text("",15,MUTED,true);
            stageRows[i].setMinHeight(dp(40));stageRows[i].setGravity(Gravity.CENTER_VERTICAL);
            group.addView(stageRows[i],-1,-2);
        }
        tail=text("",13,MUTED,false);tail.setTypeface(Typeface.MONOSPACE);
        tail.setMaxLines(5);tail.setGravity(Gravity.BOTTOM);
        tail.setOnClickListener(v->openLog());group.addView(tail,-1,-2);
    }
    private void refreshStages(){
        if(phoneDetails!=null&&phoneDetails.getVisibility()==View.GONE)return;
        for(int i=0;i<5;i++){
            boolean live=stages.active==i,bad=stages.failed==i;
            long millis=live?android.os.SystemClock.elapsedRealtime()-stages.since:stages.times[i];
            stageRows[i].setText((bad?"!    ":live?"▶   ":millis<0?"○   ":"✓   ")+StudioStages.names[i]+
                (millis<0?"    —":String.format(Locale.getDefault(),"    %.2f с",millis/1000d)));
            stageRows[i].setTextColor(tablet==null?(bad?DragonLog.RED:live?0xffc6b4ff:millis<0?MUTED:GREEN):(bad?tablet.ink(2):live?tablet.accent:millis<0?tablet.muted:tablet.ok));
        }
        tail.setText("ЖУРНАЛ\n"+log.text.substring(Math.max(0,log.text.length()-154)).trim());
        if(tablet==null)return;
        artifact.setText(project.getName()+(startedAt!=0||phase.equals("SUCCEEDED")||phase.equals("FAILED")?(aab?"  /  AAB":"  /  APK"):""));
        if(startedAt!=0&&!glow.isStarted()&&android.animation.ValueAnimator.areAnimatorsEnabled())glow.start();
        if(startedAt==0&&glow.isStarted()){glow.cancel();artwork.setAlpha(1f);}
    }
    DragonBuildWindow(MainActivity host,File folder,boolean extras){
        a=host;project=folder;if(DragonTabletLayout.isTabletWindow(a))tablet=new TabletStudio(a.studio,true);
        if(tablet!=null){BG=tablet.bg;CARD=tablet.panel;}
        dialog=window();page=page(dialog);
        LinearLayout top=row(page);
        top.addView(text("Сборка проекта",23,-1,true),flex());
        button(top,"Назад",GRAY,0);
        page.addView(text(project.getName()+"   ·   Локальная сборка",14,MUTED,false));
        stageColumn=page;
        LinearLayout commands=page;
        if(tablet!=null){
            if(tablet.wide){
                LinearLayout split=row(page);split.setGravity(Gravity.TOP);
                stageColumn=column();commands=column();
                split.addView(stageColumn,new LinearLayout.LayoutParams(0,-2,1.32f));
                tablet.gap(split,14);split.addView(commands,flex());
            }
            setupStudio();
        }
        LinearLayout card=card();
        status=text("",15,-1,true);card.addView(status,-1,-2);
        LinearLayout info=row(card);
        info.addView(text("Прогресс сборки по этапам",13,MUTED,false),flex());
        percent=text("0%",14,GREEN,true);info.addView(percent);
        bar=new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);bar.setProgressTintList(android.content.res.ColorStateList.valueOf(tablet==null?0xff00de8c:tablet.ok));
        card.addView(bar,-1,dp(14));
        showStages();
        sdk=text("",14,GREEN,false);card().addView(sdk);
        actions=column();commands.addView(actions,-1,-2);
        pair(actions,"Собрать APK",VIOLET,1,"Собрать AAB",BLUE,2);
        pair(actions,"Очередь APK",STEEL,18,"Очередь AAB",STEEL,19);
        pair(actions,"Установить APK",TEAL,3,"Запустить",STEEL,4);
        button(actions,"Проверить собранный APK",TEAL,17);

        button(actions,"Сохранить APK / AAB",PURPLE,7);
        button(actions,"Установить android.jar",GRAY,5);
        button(actions,"Установить инструменты из ZIP",GRAY,6);
        button(commands,"Dragon AI · разбор сборки",VIOLET,21);
        button(commands,"Dragon Doctor",TEAL,20);
        button(commands,"Открыть полный журнал",PURPLE,8);
        pair(commands,"Сохранить TXT",GRAY,9,"Поделиться",GRAY,10);

        if(extras)button(commands,"Другие инструменты проекта",GRAY,11);
        log=new DragonLog("Проект: "+folder.getName()+"\nСборка ещё не запускалась.",false);
        update(0);refresh();
        dialog.setOnShowListener(new DialogInterface.OnShowListener(){
            public void onShow(DialogInterface d){refresh();}
        });
    }
    private int dp(int x){return Math.round(x*a.getResources().getDisplayMetrics().density);}
    private Dialog window(){
        Dialog d=new Dialog(a,android.R.style.Theme_Material_NoActionBar);
        d.getWindow().setStatusBarColor(BG);d.getWindow().setNavigationBarColor(BG);
        d.getWindow().setBackgroundDrawable(new ColorDrawable(BG));return d;
    }
    private LinearLayout page(Dialog d){
        ScrollView scroll=new ScrollView(a);scroll.setFillViewport(true);scroll.setVerticalScrollBarEnabled(false);
        LinearLayout c=column();c.setPadding(dp(16),dp(10),dp(16),dp(16));
        scroll.addView(c,-1,-2);d.setContentView(scroll);return c;
    }
    private LinearLayout column(){LinearLayout c=new LinearLayout(a);c.setOrientation(LinearLayout.VERTICAL);return c;}
    private LinearLayout row(LinearLayout parent){
        LinearLayout r=new LinearLayout(a);r.setBaselineAligned(false);r.setGravity(Gravity.CENTER_VERTICAL);parent.addView(r,-1,-2);return r;
    }
    private LinearLayout.LayoutParams flex(){return new LinearLayout.LayoutParams(0,-2,1);}
    private GradientDrawable bg(int color,int radius){
        GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radius));return g;
    }
    private LinearLayout card(){
        LinearLayout c=column();c.setBackground(bg(CARD,21));c.setPadding(dp(14),dp(10),dp(14),dp(10));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(9);stageColumn.addView(c,lp);return c;
    }
    private TextView text(String s,int size,int color,boolean bold){
        TextView t=new TextView(a);t.setText(s);t.setTextSize(size);t.setTextColor(tablet!=null&&!tablet.dark?(color==GREEN?tablet.ok:color==MUTED?tablet.muted:color==-1?tablet.fg:color):color);
        if(bold)t.setTypeface(Typeface.DEFAULT_BOLD);t.setPadding(0,dp(3),0,dp(3));return t;
    }
    private void pair(LinearLayout p,String x,int cx,int ix,String y,int cy,int iy){
        LinearLayout r=new LinearLayout(a);
        r.setBaselineAligned(false);
        LinearLayout.LayoutParams layout=new LinearLayout.LayoutParams(-1,-2);
        layout.topMargin=dp(8);p.addView(r,layout);
        button(r,x,cx,ix);button(r,y,cy,iy);
    }
    private void button(LinearLayout parent,String name,int color,final int id){
        TextView b=text(name,14,-1,true);b.setTextColor(-1);b.setGravity(Gravity.CENTER);b.setMinHeight(dp(48));
        b.setIncludeFontPadding(true);
        b.setPadding(dp(6),dp(8),dp(6),dp(8));
        b.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        b.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        b.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x44ffffff),color==VIOLET?a.studio.primary(16):bg(color,16),null));
        boolean line=parent.getOrientation()==LinearLayout.HORIZONTAL;
        boolean paired=line&&id!=0&&id!=12;
        LinearLayout.LayoutParams lp=paired?new LinearLayout.LayoutParams(0,-1,1f):new LinearLayout.LayoutParams(line?-2:-1,-2);
        if(line&&parent.getChildCount()>0)lp.leftMargin=dp(8);
        lp.topMargin=line?0:dp(8);parent.addView(b,lp);
        if(id==9) b.setOnLongClickListener(v->{diagnostics();return true;});
        if(id==1 || id==2) b.setOnLongClickListener(v->{chooseQueue(id==2);return true;});
        b.setOnClickListener(new View.OnClickListener(){public void onClick(View v){
            try{click(id);}catch(Exception e){toast(e.toString());}
        }});
    }
    interface Completion {void done(boolean ok,boolean interrupted,String report);}
    private Completion once;
    void runCycle(Completion listener){
        once=listener;
        show(null);
        start(false,java.util.Collections.singletonList(project.getName()));
    }
    void show(Boolean autoStart){
        a.currentBuild=this;
        dialog.setOnDismissListener(d->{if(a.currentBuild==this)a.currentBuild=null;
            if(tablet!=null&&a.dashboardVisible()&&!a.isDestroyed())a.homePage(0);});
        dialog.show();
        if(autoStart!=null)start(autoStart);
        else if(once==null)restoreReport();
    }
    private File lastFile(){return new File(a.getFilesDir(),"last-build-"+project.getName()+".txt");}
    private void restoreReport(){
        final DragonLog initial=log;
        new Thread(()->{
            File f=lastFile();
            if(!f.isFile())return;
            try{
                String saved=new String(new android.util.AtomicFile(f).readFully(),"UTF-8");
                DragonLog previous=new DragonLog(saved,false);
                a.runOnUiThread(()->{
                    if(dialog.isShowing()&&!busy&&log==initial){
                        log=previous;phase="Последний журнал";update(0);
                        if(viewer!=null&&viewer.isShowing())render();
                    }
                });
            }catch(IOException ignored){}
        },"ReadBuildReport").start();
    }
    private static int signatureFlags(){
        return android.os.Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
    }
    private static android.content.pm.Signature[] signers(PackageInfo info){
        if(android.os.Build.VERSION.SDK_INT<28)return info.signatures;
        return info.signingInfo==null?null:info.signingInfo.getApkContentsSigners();
    }
    private static boolean sameSigner(PackageInfo left,PackageInfo right){
        android.content.pm.Signature[] a=signers(left), b=signers(right);
        return a!=null && b!=null && a.length>0 && a.length==b.length &&
            new java.util.HashSet<>(java.util.Arrays.asList(a)).equals(new java.util.HashSet<>(java.util.Arrays.asList(b)));
    }
    private void persist(File folder,String text){
        android.util.AtomicFile file=new android.util.AtomicFile(new File(a.getFilesDir(),"last-build-"+folder.getName()+".txt"));
        FileOutputStream out=null;
        try{
            out=file.startWrite();
            Writer writer=new BufferedWriter(new OutputStreamWriter(out,"UTF-8"));
            writer.write(text);
            writer.flush();
            file.finishWrite(out);
        }catch(IOException ex){if(out!=null)file.failWrite(out);}
    }
    private final Runnable timer=this::tick;
    private void tick(){
        if(!busy||!dialog.isShowing()||startedAt==0)return;
        update(bar.getProgress());
        status.removeCallbacks(timer);status.postDelayed(timer,1000);
    }
    void refresh(){
        File jar=new File(a.getFilesDir(),"build-tools/android.jar");
        boolean ok=jar.isFile()&&jar.length()>0;
        sdk.setTextColor(tablet==null?(ok?GREEN:DragonLog.YELLOW):tablet.ink(ok?0:1));
        sdk.setText(ok?String.format(Locale.US,"✓ Android SDK установлен\nandroid.jar  ·  %.2f МиБ\nВнутренняя память Dragon",jar.length()/1048576d):"android.jar пока не найден");
    }
    private void toast(String s){Toast.makeText(a,s,Toast.LENGTH_LONG).show();}
    private void update(int n){
        refreshStages();bar.setProgress(n);percent.setText(n+"%");
        status.setText("Статус: "+phase+"\nОшибок: "+log.errors+"   ·   Предупреждений: "+log.warnings+
            (busy&&startedAt!=0?"\nВремя: "+((android.os.SystemClock.elapsedRealtime()-startedAt)/1000)+" с":summary));
    }
    private void enable(View v,boolean yes){
        v.setEnabled(yes);
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)enable(g.getChildAt(i),yes);}
    }
    private void click(int id)throws Exception{
        if(busy&&(id<8||id==11||id==17)){toast("Дождитесь окончания сборки");return;}
        switch(id){
            case 0:dialog.dismiss();break;
            case 1:case 2:start(id==2);break;
            case 3:DragonTabletApkInstaller.install(a,project,null);break;
            case 4:launch();break;
            case 5:a.onChooseAndroidJar(project);break;
            case 6:a.onChooseToolchainZip(project);break;
            case 7:save();break;
            case 8:openLog();break;
            case 9:
                File txt=new File(a.getCacheDir(),project.getName()+"-build.txt");
                try(FileOutputStream stream=new FileOutputStream(txt)){stream.write(log.text.getBytes("UTF-8"));}
                a.studio.save(txt);break;
            case 10:
                if(log.text.length()>150000){toast("Большой журнал сохраните в TXT и отправьте файл");return;}
                a.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT,log.text),"Поделиться журналом"));break;
            case 21:
                if(busy){toast("Дождитесь завершения сборки");return;}
                dialog.dismiss();new DragonAI(a,project).open(true);break;
            case 20:DragonDoctor.show(a,project,log,()->{if(viewer!=null)viewer.dismiss();dialog.dismiss();});break;
            case 17:audit();break;
            case 18:chooseQueue(false);break;
            case 19:chooseQueue(true);break;

            case 11:dialog.dismiss();a.showBuildTools(project);break;
            case 12:viewer.dismiss();break;
            case 13:Selection.selectAll((Spannable)body.getText());break;
            case 14:case 15:
                int x=body.getSelectionStart(),y=body.getSelectionEnd();
                if(id==14&&(x<0||y<0||x==y)){toast("Выделите текст в журнале");return;}
                String clip=id==15?log.text:body.getText().subSequence(Math.min(x,y),Math.max(x,y)).toString();
                if(clip.length()>150000){toast("Для большого текста используйте «Сохранить TXT»");return;}
                ((android.content.ClipboardManager)a.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Dragon",clip));
                toast("Скопировано в буфер обмена");break;
        }
    }
    private File signed(String ext){return new File(a.getFilesDir(),"build-output/"+project.getName()+"/"+project.getName()+"-signed."+ext);}
    private void save(){
        final File apk=signed("apk"),bundle=signed("aab");
        if(apk.isFile()&&bundle.isFile()){
            new AlertDialog.Builder(a).setTitle("Сохранить файл").setItems(new String[]{"APK","AAB"},new DialogInterface.OnClickListener(){
                public void onClick(DialogInterface d,int i){a.studio.save(i==0?apk:bundle);}
            }).show();
        }else if(apk.isFile()||bundle.isFile())a.studio.save(apk.isFile()?apk:bundle);
        else toast("Сначала соберите APK или AAB");
    }
    private void launch(){
        File f=signed("apk");
        PackageManager pm=a.getPackageManager();
        PackageInfo pkg=f.isFile()?pm.getPackageArchiveInfo(f.getPath(),0):null;
        if(pkg==null){toast("Сначала соберите APK");return;}
        Intent intent=pm.getLaunchIntentForPackage(pkg.packageName);
        if(intent==null)toast("Установите APK или проверьте наличие стартового экрана");
        else a.startActivity(intent);
    }
    private Dialog viewer;
    private TextView body;
    void openLog(){
        viewer=window();
        viewer.setOnDismissListener(new DialogInterface.OnDismissListener(){
            public void onDismiss(DialogInterface d){if(viewer==d){body=null;viewer=null;}}
        });
        LinearLayout c=column();c.setPadding(dp(14),dp(10),dp(14),dp(14));
        LinearLayout h=row(c);h.addView(text("Полный журнал сборки",20,-1,true),flex());button(h,"Закрыть",GRAY,12);
        c.addView(text("Ошибки — красным  ·  Предупреждения — жёлтым  ·  Остальное — белым",13,MUTED,false));
        pair(c,"Выделить всё",GRAY,13,"Копировать выделенное",STEEL,14);
        button(c,"Копировать весь журнал",TEAL,15);
        ScrollView scroll=new ScrollView(a);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,0,1);
        lp.topMargin=dp(10);c.addView(scroll,lp);scroll.setBackground(bg(0xff1b2034,14));
        body=text("",14,DragonLog.WHITE,false);body.setTextColor(DragonLog.WHITE);body.setTypeface(Typeface.MONOSPACE);
        body.setPadding(dp(12),dp(12),dp(12),dp(12));body.setTextIsSelectable(true);
        body.setHighlightColor(0x885975cb);scroll.addView(body,-1,-2);render();
        viewer.setContentView(c);viewer.show();
    }
    private void render(){
        SpannableString value=new SpannableString(log.text);
        for(DragonLog.Span s:log.spans)value.setSpan(new ForegroundColorSpan(s.color),s.from,s.to,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        body.setText(value,TextView.BufferType.SPANNABLE);
    }
    private int progress(String s){
        if(s.startsWith("Компиляция ресурсов"))return 26;
        if(s.startsWith("Связывание"))return 35;
        if(s.contains("Java"))return 45;
        if(s.contains("DEX"))return 66;
        if(s.contains("Упаковка")||s.contains("модуля"))return 82;
        if(s.startsWith("Архив"))return 88;
        if(s.startsWith("Подпись"))return 94;
        return 8;
    }
    private void stage(final String s){
        DragonQueueService.update(s);
        a.runOnUiThread(new Runnable(){public void run(){
            if(!dialog.isShowing()||!busy)return;
            {
                stages.event(s,android.os.SystemClock.elapsedRealtime());
                if(s.startsWith("Проект ")||s.startsWith("Повтор с одним"))bar.setProgress(3);
            }
            phase=s;log=new DragonLog(log.text+s+"\n",false);
            update(Math.max(bar.getProgress(),progress(s)));
            if(viewer!=null&&viewer.isShowing())render();
        }});
    }
    private void audit(){
        if(busy||!DragonStudio.running.compareAndSet(false,true)){toast("Дождитесь окончания операции");return;}
        busy=true;dialog.setCancelable(false);enable(actions,false);
        stages.clear();phase="Проверка файла APK";update(5);
        final File apk=signed("apk");
        final String prior=log.text;
        new Thread(new Runnable(){public void run(){
            StringBuilder b=new StringBuilder("=== ПРОВЕРКА ФАЙЛА APK ===\n");
            boolean success=false;
            try{
                if(!apk.isFile()||java.nio.file.Files.isSymbolicLink(apk.toPath()))throw new IOException("Сначала соберите APK");
                DragonApkV2Signer.verifySigned(apk);
                PackageInfo info=a.getPackageManager().getPackageArchiveInfo(apk.getPath(),signatureFlags());
                if(info==null)throw new IOException("Не удалось прочитать манифест APK");
                b.append(apk.getName()).append(" • ").append(apk.length()).append(" байт\n")
                 .append(info.packageName).append(" • ").append(info.versionName)
                 .append("\nПодпись APK v2 и целостность файла проверены.\n");
                try {
                    PackageInfo installed=a.getPackageManager().getPackageInfo(info.packageName,signatureFlags());
                    if(!sameSigner(info,installed))
                        b.append("Внимание: подписи установленного приложения и APK различаются. Проверьте ключ обновления.\n");
                    else b.append("Подпись установленного приложения совпадает.\n");
                    long current=android.os.Build.VERSION.SDK_INT>=28?installed.getLongVersionCode():installed.versionCode;
                    long next=android.os.Build.VERSION.SDK_INT>=28?info.getLongVersionCode():info.versionCode;
                    if(next<current) b.append("Версия APK ниже установленной.\n");
                } catch(PackageManager.NameNotFoundException ignored) {
                    b.append("Установленный пакет не найден или недоступен.\n");
                }
                success=true;
            }catch(Exception|LinkageError ex){b.append("Ошибка: ").append(ex.getMessage()).append("\n");}
            finally{DragonStudio.running.set(false);}
            final boolean ok=success;
            int last=prior.indexOf("=== ИСХОДНЫЙ ЖУРНАЛ ===\n");
            final DragonLog checked=new DragonLog(b+"\n"+(last<0?"=== ИСХОДНЫЙ ЖУРНАЛ ===\n"+prior:prior.substring(last)),!ok);
            a.runOnUiThread(new Runnable(){public void run(){
                if(a.isDestroyed()||a.isFinishing())return;
                busy=false;enable(actions,true);dialog.setCancelable(true);
                phase=ok?"APK проверен":"Проверка не пройдена";
                status.setTextColor(tablet==null?(ok?GREEN:DragonLog.RED):tablet.ink(ok?0:2));log=checked;update(100);
                if(viewer!=null&&viewer.isShowing())render();else if(dialog.isShowing())openLog();
            }});
        }},"DragonApkAudit").start();
    }
    private void approveLibraries(java.util.List<String> missing) throws Exception {

        if(missing.isEmpty()) return;
        stage("Зависимости проекта…");
        java.util.concurrent.CountDownLatch latch=new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicBoolean ok=new java.util.concurrent.atomic.AtomicBoolean();
        a.runOnUiThread(()->{
            if(a.isFinishing() || a.isDestroyed()) {latch.countDown();return;}
            new AlertDialog.Builder(a).setTitle("Загрузить библиотеки?")
              .setMessage("Скачивание до 250 МиБ. Исходники остаются на устройстве.\n\n"+String.join("\n\n",missing))
              .setPositiveButton("Загрузить",(v,w)->ok.set(true))
              .setNegativeButton("Отмена",null).setOnDismissListener(v->latch.countDown()).show();
        });
        if(!latch.await(5,java.util.concurrent.TimeUnit.MINUTES) || !ok.get())
            throw new IOException("Загрузка зависимостей отменена");
    }

    private void dependencies(File project) throws Exception {
        DragonMaven maven=new DragonMaven(project,a.getFilesDir());
        DragonDependencies.Source source=url->{
            stage("Загрузка "+url.getPath().substring(url.getPath().lastIndexOf('/')+1));
            return DragonDependencies.connect(url);
        };
        if(maven.pending()) {
            java.util.List<String> modules=new java.util.ArrayList<>(maven.roots);
            modules.add("Включая связанные библиотеки из Google Maven и Maven Central");
            approveLibraries(modules);
            maven.resolve(source);
        }
        DragonDependencies deps=new DragonDependencies(project,a.getFilesDir());
        java.util.List<String> missing=deps.missing();
        if(!missing.isEmpty()) {
            approveLibraries(missing);
            deps.download(source,missing);
        }
    }

    private void diagnostics(){
        final DragonLog snapshot=log;
        new Thread(()->{
            try {
                File file=File.createTempFile("Dragon-Diagnostics-",".zip",a.getCacheDir());
                Runtime rt=Runtime.getRuntime();
                DragonHealth.export(file,new File(a.getFilesDir(),"build-tools"),android.os.Build.VERSION.SDK_INT,
                    rt.availableProcessors(),rt.maxMemory()>>20,a.getFilesDir().getUsableSpace()>>20,
                    snapshot.text,snapshot.errors,snapshot.warnings);
                a.runOnUiThread(()->{if(!a.isFinishing()&&!a.isDestroyed())a.studio.save(file);});
            }catch(IOException ex){a.runOnUiThread(()->toast(ex.toString()));}
        },"DragonDiagnostics").start();
    }
    private volatile boolean stopQueue;
    private void forgetQueue(boolean bundle,java.util.List<String> expected){
        if(!DragonStudio.running.compareAndSet(false,true)){toast("Сборка уже выполняется");return;}
        try {
            DragonResume queue=new DragonResume(a.getFilesDir());
            try {
                if(!queue.pending(bundle).equals(expected)){
                    toast("Список изменился. Откройте очередь заново.");return;
                }
            } catch(DragonResume.InvalidQueue e){if(expected!=null)throw e;}
            queue.save(java.util.Collections.emptyList(),bundle);
            toast("Список заданий очищен");
        } catch(IOException e){toast(e.toString());}
        finally {DragonStudio.running.set(false);}
    }
    private void invalidQueue(boolean bundle){
        new AlertDialog.Builder(a).setTitle("Повреждена очередь "+(bundle?"AAB":"APK"))
            .setMessage("Удалить только список заданий? Проекты и результаты сборки сохранятся.")
            .setPositiveButton("Удалить список",(v,w)->forgetQueue(bundle,null))
            .setNegativeButton("Отмена",null).show();
    }
    static void offerResume(MainActivity host){
        if(host.isDestroyed()||host.isFinishing()||DragonStudio.running.get())return;
        DragonResume queue=new DragonResume(host.getFilesDir());
        for(boolean bundle:new boolean[]{false,true}){
            try{
                java.util.List<String> jobs=queue.pending(bundle);
                if(jobs.isEmpty())continue;
                File folder=new ProjectManager(host).findProject(jobs.get(0));
                new AlertDialog.Builder(host).setTitle("Незавершённая очередь "+(bundle?"AAB":"APK"))
                    .setMessage(String.join("\n",jobs)+"\nВыберите задания для повторной сборки.")
                    .setNegativeButton("Позже",null).setPositiveButton("Открыть",(d,i)->{
                        DragonBuildWindow window=new DragonBuildWindow(host,folder,true);
                        window.show(null);window.chooseQueue(bundle);
                    }).show();
                return;
            }catch(Exception e){Toast.makeText(host,"Проверьте очередь "+(bundle?"AAB":"APK")+" в сборках",Toast.LENGTH_LONG).show();}
        }
    }
    private void chooseQueue(boolean bundle){
        if(busy)return;
        try {
            java.util.List<String> pending=new DragonResume(a.getFilesDir()).pending(bundle);
            if(!pending.isEmpty()&&!DragonStudio.running.get()) {
                boolean[] checked=new boolean[pending.size()];
                java.util.Arrays.fill(checked,true);
                AlertDialog picker=new AlertDialog.Builder(a)
                  .setTitle((bundle?"AAB":"APK")+" · Выберите проекты")
                  .setMultiChoiceItems(pending.toArray(new String[0]),checked,
                      (v,i,on)->checked[i]=on)
                  .setPositiveButton("Продолжить",null)
                  .setNegativeButton("Отмена",null)
                  .setNeutralButton("Очистить",(v,w)->new AlertDialog.Builder(a)
                      .setMessage("Очистить весь список заданий? Проекты и файлы останутся.")
                      .setPositiveButton("Очистить",(x,y)->forgetQueue(bundle,pending))
                      .setNegativeButton("Отмена",null).show()).create();
                picker.show();
                picker.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view->{
                    java.util.List<String> selected=new java.util.ArrayList<>();
                    for(int i=0;i<checked.length;i++)if(checked[i])selected.add(pending.get(i));
                    if(selected.isEmpty()){toast("Выберите хотя бы один проект");return;}
                    picker.dismiss();
                    start(bundle,selected,pending);
                });
                return;
            }
            java.util.List<String> others=new java.util.ArrayList<>();
            for(File f:new ProjectManager(a).listProjects())
                if(!f.getName().equals(project.getName())) others.add(f.getName());
            java.util.Collections.sort(others);
            if(others.isEmpty()){toast("Нет других проектов");return;}
            java.util.List<String> selected=new java.util.ArrayList<>();
            new AlertDialog.Builder(a).setTitle("После "+project.getName()+" собрать по порядку выбора")
                .setMultiChoiceItems(others.toArray(new String[0]),null,(dlg,i,on)->{
                    if(on)selected.add(others.get(i));else selected.remove(others.get(i));
                }).setNegativeButton("Отмена",null)
                .setPositiveButton("Собрать",(dlg,i)->{
                    try {start(bundle,DragonWorkPolicy.plan(project.getName(),selected));}
                    catch(IllegalArgumentException ex){toast(ex.getMessage());}
                }).show();
        } catch(DragonResume.InvalidQueue ex){invalidQueue(bundle);}
        catch(Exception e){toast(e.toString());}
    }
    static boolean usesKotlin(File project){
        if(new File(project,".dragon-kotlin").isFile()||new File(project,"app/src/main/kotlin").isDirectory())return true;
        for(String suffix:new String[]{"gradle","gradle.kts"}){
            File f=new File(project,"app/build."+suffix);
            try{if(f.isFile()&&f.length()<131072&&f.equals(f.getCanonicalFile())&&new String(java.nio.file.Files.readAllBytes(f.toPath()),"UTF-8").matches("(?s).*(org[.]jetbrains[.]kotlin[.]android|kotlin-android|libs[.]plugins[.]kotlin[.]android).*"))return true;}catch(Exception ignored){}
        }
        return false;
    }
    private void start(boolean bundle){
        if(usesKotlin(project)){
            new AlertDialog.Builder(a).setTitle("Kotlin · Gradle")
                .setMessage("Локальный компилятор поддерживает Java. Для Kotlin экспортируйте ZIP и откройте его в Android Studio или загрузите содержимое в GitHub. Сборка в Actions использует только файлы на сервере.")
                .setNegativeButton("Отмена",null)
                .setNeutralButton("Экспорт ZIP",(d,i)->a.studio.save(project))
                .setPositiveButton("GitHub",(d,i)->new DragonRemotePanel(a.studio).open(project.getName(),bundle)).show();
            return;
        }
        try {
            if(!new DragonResume(a.getFilesDir()).pending(bundle).isEmpty()) {chooseQueue(bundle);return;}
        } catch(DragonResume.InvalidQueue ex){invalidQueue(bundle);return;}
        catch(Exception ex){toast(ex.toString());return;}
        start(bundle,java.util.Collections.singletonList(project.getName()));
    }
    private void start(final boolean bundle,final java.util.List<String> plan){
        start(bundle,plan,java.util.Collections.emptyList());
    }
    private void start(final boolean bundle,final java.util.List<String> plan,
                       final java.util.List<String> expected){
        if(!DragonStudio.running.compareAndSet(false,true)){once=null;toast("Сборка уже выполняется");return;}
        aab=bundle;stages.clear();stopQueue=false;startedAt=android.os.SystemClock.elapsedRealtime();summary="";
        busy=true;dialog.setCancelable(false);enable(actions,false);actions.setAlpha(.60f);
        priorOrientation=a.getRequestedOrientation();
        try{a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LOCKED);}catch(RuntimeException ignored){}
        phase="Подготовка "+(bundle?"AAB":"APK");
        status.setTextColor(tablet==null?-1:tablet.fg);
        log=new DragonLog("Проект: "+project.getName()+"\n"+phase+"\n",false);update(3);tick();
        dialog.setOnKeyListener((v,key,event)->{
            if(key!=KeyEvent.KEYCODE_BACK || !busy) return false;
            if(event.getAction()==KeyEvent.ACTION_UP)
                new AlertDialog.Builder(a).setMessage("Остановить очередь? Начатая подпись завершится. Остальные задания можно будет продолжить.")
                    .setPositiveButton("Остановить",(x,y)->{stopQueue=true;DragonCompilerService.Job current=compiler;if(current!=null)current.cancel();})
                    .setNegativeButton("Продолжить",null).show();
            return true;
        });
        try { DragonQueueService.submit(a,()->runPlan(bundle,plan,expected)); }
        catch(RuntimeException launch){
            toast("Фоновая служба недоступна. Оставьте приложение открытым.");
            new Thread(()->runPlan(bundle,plan,expected),"DragonLocal").start();
        }
    }

    private File buildOne(File project,boolean bundle,StringBuilder combined,boolean single){
        long began=android.os.SystemClock.elapsedRealtime();
            StringBuilder report=single && project.equals(this.project)?combined:new StringBuilder();File result=null;
            try{
                for(int i=0;i<300&&DragonApplication.STATUS_RUNNING.equals(DragonApplication.getToolchainStatus(a));i++){
                    if(stopQueue)throw new IOException("Очередь остановлена");
                    if(i==0)stage("Подготовка инструментов…");
                    Thread.sleep(200);
                }
                if(DragonApplication.STATUS_RUNNING.equals(DragonApplication.getToolchainStatus(a)))
                    throw new IOException("Инструменты ещё не готовы. Повторите сборку.");
                if(!DragonHealth.ready(new File(a.getFilesDir(),"build-tools"))) {
                    stage("Восстановление инструментов…");
                    DragonToolchainInitializer.Result recovery=DragonToolchainInitializer.install(a.getApplicationContext());
                    report.append("Восстановлено инструментов: ").append(recovery.installedCount).append('\n');
                    if(!recovery.readyForJavaDex) throw new IOException("Не удалось восстановить инструменты");
                }
                dependencies(project);
                if(stopQueue)throw new IOException("Очередь остановлена");
                DragonVersion version=DragonVersion.prepare(project,a.getFilesDir());
                File compiled=null;
                for(int attempt=0;attempt<2;attempt++){
                    if(stopQueue)throw new IOException("Очередь остановлена");
                    DragonCompilerService.Job job=new DragonCompilerService.Job(this::stage);
                    compiler=job;
                    try {
                        if(stopQueue)throw new IOException("Очередь остановлена");
                        compiled=job.compile(a,project,bundle,attempt>0,version.code,report);
                        break;
                    } catch(IOException ex) {
                        if(stopQueue || attempt>0 || (!ex.toString().contains("OutOfMemoryError") && report.indexOf("OutOfMemoryError")<0)) throw ex;
                        report.append("\nПовтор с одним потоком DEX после нехватки памяти\n");
                        stage("Повтор с одним потоком…");
                    } finally {compiler=null;}
                }
                if(stopQueue)throw new IOException("Очередь остановлена");
                long signStart=android.os.SystemClock.elapsedRealtime();
                if(bundle){
                    stage("Архив AAB…");
                    DragonAabArchiveBuilder.Result archive=DragonAabArchiveBuilder.assemble(a,compiled);
                    report.append(archive.details).append('\n');
                    if(archive.success){
                        stage("Подпись AAB и Bundletool validate…");
                        DragonAabJarSigner.Result signed=DragonAabJarSigner.sign(a,archive.unsignedBundle);
                        report.append(signed.details);if(signed.success)result=signed.signedBundle;
                    }
                }else{
                    stage("Подпись APK…");
                    DragonApkV2Signer.Result signed=DragonApkV2Signer.sign(a,compiled);
                    report.append(signed.details);if(signed.success)result=signed.signedApk;
                }
                if(result!=null && version.code>0) {
                    try {
                        version.commit();
                        report.append("\nversionCode: ").append(version.code);
                    } catch(IOException e) {
                        result=null;
                        throw new IOException("Подпись готова, но счётчик версий не сохранён",e);
                    }
                }
                report.append("\nУпаковка/подпись после компиляции, мс: ")
                    .append(android.os.SystemClock.elapsedRealtime()-signStart);
            }catch(Exception|LinkageError e){report.append("\nОШИБКА: ").append(e);}
            finally{compiler=null;}
            final boolean ok=result!=null&&result.isFile()&&result.length()>0;
            if(ok) {
                if(!bundle)try{
                    PackageInfo apk=a.getPackageManager().getPackageArchiveInfo(result.getAbsolutePath(),0);
                    if(apk!=null&&apk.applicationInfo!=null)report.append(DragonWorkPolicy.compatibility(apk.applicationInfo.minSdkVersion,apk.applicationInfo.targetSdkVersion));
                }catch(RuntimeException ignored){report.append("\nНе удалось прочитать SDK готового APK");}
                try {
                    File checkpoint=DragonCheckpoint.create(a.getFilesDir(),project);
                    report.append("\nКонтрольная точка: ").append(checkpoint.getName());
                } catch(Exception e) { report.append("\nКопия не создана: ").append(e); }
            }
            if(!ok)report.append("\nСтатус: FAILED\n").append(DragonHealth.hint(report.toString())).append('\n');
            report.insert(0,"Проект: "+project.getName()+" • "+new java.util.Date()+"\n");
            report.append("\nВремя, мс: ").append(android.os.SystemClock.elapsedRealtime()-began).append('\n');
            if(ok)report.append("УСПЕХ: ").append(result.length()).append(" байт\n");
            try {
                DragonStore.record(a.getFilesDir(),project.getName(),bundle,ok,android.os.SystemClock.elapsedRealtime()-began,ok?result.length():0,report.toString());
            }catch(IOException e){report.append("История недоступна: ").append(e).append((char)10);}
            persist(project,report.toString());
            if(report!=combined)
                combined.append(project.getName()).append(ok?" — готово":" — ошибка, см. журнал проекта").append('\n');
            return ok?result:null;
    }

    private void runPlan(boolean bundle,java.util.List<String> plan,java.util.List<String> expected){
        StringBuilder report=new StringBuilder();
        File result=null;
        int completed=0;
        DragonResume resume=new DragonResume(a.getFilesDir());
        boolean storageError=false;
        try {
            resume.begin(plan,bundle,expected);
            for(int index=0;index<plan.size() && !stopQueue;index++) {
                String name=plan.get(index);
                File built=null;
                try {
                    stage("Проект "+(index+1)+"/"+plan.size()+" · "+name);
                    File folder=new ProjectManager(a).findProject(name);
                    built=buildOne(folder,bundle,report,plan.size()==1);
                    if(built!=null){completed++;result=built;}
                } catch(Exception | LinkageError e) {report.append(name).append(" — ").append(e).append('\n');}
                resume.advance(plan,index,bundle,built!=null,stopQueue);
            }
        } catch(IOException | RuntimeException e) {
            storageError=true;
            report.append("Ошибка сохранения очереди. Проверьте список перед повтором. ").append(e).append('\n');
        } finally { DragonStudio.running.set(false); }
        final boolean ok=!storageError && completed==plan.size();
        final boolean interrupted=storageError||stopQueue;
        final boolean paused=stopQueue && !storageError && !ok;
        if(paused)report.append("Очередь остановлена. Проверьте оставшиеся задания в очереди.\n");
        if(!paused && !ok && !storageError && (plan.size()>1 || !expected.isEmpty()))
            report.append("Проекты с ошибками остались в очереди. Исправьте ошибки и нажмите «Продолжить».\n");
        if(!storageError && expected.size()>plan.size())
            report.append("Оставлено на потом: ").append(expected.size()-plan.size()).append('\n');
        final String stats=String.format(Locale.US,"\n%.1f с",(android.os.SystemClock.elapsedRealtime()-startedAt)/1000.0)
                +(plan.size()>1?" · "+completed+"/"+plan.size():(result==null?"":String.format(Locale.US," · %.2f МиБ",result.length()/1048576d)));
        final DragonLog finished=new DragonLog(report.append(stats).toString(),!ok);
            a.runOnUiThread(new Runnable(){public void run(){
                if(a.isDestroyed()||a.isFinishing())return;
                stages.finish(ok,android.os.SystemClock.elapsedRealtime());startedAt=0;summary=stats;busy=false;enable(actions,true);actions.setAlpha(1f);dialog.setCancelable(true);
                phase=ok?"SUCCEEDED":paused?"ОСТАНОВЛЕНО":"FAILED";log=finished;
                status.setTextColor(ok?(tablet==null?-1:tablet.fg):DragonLog.RED);update(ok?100:bar.getProgress());refresh();
                if(viewer!=null&&viewer.isShowing())render();
                try{a.setRequestedOrientation(priorOrientation);}catch(RuntimeException ignored){}
                Completion listener=once;
                once=null;
                if(listener!=null&&dialog.isShowing()){
                    if(!ok&&!interrupted){
                        if(viewer!=null)viewer.dismiss();
                        dialog.dismiss();
                    }
                    listener.done(ok,interrupted,report.toString());
                }
            }});
    }
}
