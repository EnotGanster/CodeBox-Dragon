package com.example.codeboxtest;
import android.app.*;
import android.graphics.*;
import android.media.MediaPlayer;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.nio.file.*;
import java.util.stream.Stream;

final class GameStudio {
    final MainActivity a;
    final File root;
    final ArrayList<GameScene.Actor> rows=new ArrayList<>();
    final Map<String,Integer> widths=new HashMap<>();
    final Map<String,Bitmap> images=new HashMap<>();
    final ArrayList<String> photos=new ArrayList<>(),sounds=new ArrayList<>();
    int selected=-1;
    boolean playing;
    Stage stage;
    TextView status;
    MediaPlayer audio;
    GameStudio(MainActivity a,File f){this.a=a;root=f;}
    void open(){
        DragonProgress busy=DragonProgress.open(a,"Ищем графику и звук…");
        new Thread(()->{
            try(Stream<java.nio.file.Path> paths=Files.walk(root.toPath(),30)){
                paths.filter(p->Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)).map(p->root.toPath().relativize(p).toString())
                .filter(p->p.matches("(?i).+[.](png|jpg|jpeg|webp|mp3|ogg|wav|m4a|aac)")).limit(2000).sorted()
                .forEach(p->{if(p.matches("(?i).+[.](png|jpg|jpeg|webp)"))photos.add(p);else sounds.add(p);});
                String data=a.getSharedPreferences("game-scenes",0).getString(root.getName(),"");
                int skipped=0;
                if(!data.isEmpty())for(String line:data.split("\n")){
                    try{
                        GameScene.Actor item=GameScene.Actor.parse(line);
                        Bitmap b=load(item.image);
                        if(widths.get(item.image)%item.frames!=0||b.getWidth()<item.frames)item.frames=1;
                        if(!sounds.contains(item.sound))item.sound="";
                        rows.add(item);
                    }catch(Exception e){skipped++;}
                }
                int missing=skipped;
                a.runOnUiThread(()->{if(a.isDestroyed())return;busy.dismiss();show();if(missing>0)info("Недоступных объектов: "+missing+". Проверьте ресурсы перед сохранением.");});
            }catch(Exception e){a.runOnUiThread(()->{if(!a.isDestroyed()){busy.dismiss();a.studio.error(e);}});}
        },"GameAssets").start();
    }
    Bitmap load(String path)throws IOException{
        Bitmap b=images.get(path);if(b!=null)return b;
        File f=GameScene.media(root,path,false);
        BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeFile(f.getPath(),o);
        if(o.outWidth<1||o.outHeight<1||o.outWidth>16384||o.outHeight>16384)throw new IOException("Размер изображения");
        widths.put(path,o.outWidth);o.inSampleSize=1;while(Math.max(o.outWidth,o.outHeight)/o.inSampleSize>640)o.inSampleSize*=2;
        o.inJustDecodeBounds=false;b=BitmapFactory.decodeFile(f.getPath(),o);
        if(b==null)throw new IOException("Формат изображения");
        images.put(path,b);return b;
    }
    void info(String value){Toast.makeText(a,value,Toast.LENGTH_LONG).show();}
    void stop(){if(audio!=null){audio.release();audio=null;}}
    void play(String path){
        stop();if(path.isEmpty())return;
        try{
            audio=new MediaPlayer();audio.setDataSource(GameScene.media(root,path,true).getPath());
            audio.setOnPreparedListener(p->{if(audio==p)p.start();});
            audio.setOnCompletionListener(p->{if(audio==p)stop();});
            audio.setOnErrorListener((p,x,y)->{if(audio==p)stop();return true;});audio.prepareAsync();
        }catch(Exception e){stop();info(e.getMessage());}
    }
    class Stage extends View {
        Paint paint=new Paint(3);
        long last;int count,rate;
        Stage(){super(a);setBackgroundColor(0xff101928);}
        RectF bounds(GameScene.Actor r,long t){
            Bitmap b=images.get(r.image);
            float w=getWidth()*r.size/1000f,h=w*r.frames*b.getHeight()/b.getWidth();
            float wave=playing?(float)Math.sin(t*.003)*.08f:0;
            float x=getWidth()*(r.x/1000f+(r.motion==1?wave:0)),y=getHeight()*(r.y/1000f+(r.motion==2?wave:0));
            return new RectF(x-w/2,y-h/2,x+w/2,y+h/2);
        }
        protected void onDraw(Canvas c){
            long t=android.os.SystemClock.uptimeMillis();
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1);paint.setColor(0xff283951);
            if(!playing)for(int i=1;i<16;i++){float x=getWidth()*i/16f;c.drawLine(x,0,x,getHeight(),paint);if(i<9)c.drawLine(0,getHeight()*i/9f,getWidth(),getHeight()*i/9f,paint);}
            for(GameScene.Actor r:rows){
                Bitmap b=images.get(r.image);int w=b.getWidth()/r.frames,k=playing?(int)(t*r.fps/1000%r.frames):0;
                RectF box=bounds(r,t);
                c.drawBitmap(b,new Rect(k*b.getWidth()/r.frames,0,(k+1)*b.getWidth()/r.frames,b.getHeight()),box,null);
                if(!playing&&selected==rows.indexOf(r)){paint.setColor(0xff70deff);paint.setStrokeWidth(3);c.drawRect(box,paint);}
            }
            count++;
            if(!playing||t-last>=1000){
                rate=(int)(count*1000L/Math.max(1,t-last));last=t;count=0;
                Runtime vm=Runtime.getRuntime();
                String label=playing?rate+" FPS · Java "+((vm.totalMemory()-vm.freeMemory())>>20)+" МиБ":selected<0?"Добавьте изображение из проекта":"Слой "+(selected+1)+"/"+rows.size()+" · "+new File(rows.get(selected).image).getName();
                if(!status.getText().toString().equals(label))status.setText(label);
            }
            if(playing)postInvalidateOnAnimation();
        }
        float dx,dy;boolean dragging;
        public boolean onTouchEvent(MotionEvent e){
            if(e.getAction()==0){
                dragging=false;
                for(int i=rows.size()-1;i>=0;i--){
                    GameScene.Actor r=rows.get(i);
                    if(bounds(r,android.os.SystemClock.uptimeMillis()).contains(e.getX(),e.getY())){
                        if(playing)play(r.sound);else{selected=i;dragging=true;dx=r.x-e.getX()*1000/getWidth();dy=r.y-e.getY()*1000/getHeight();invalidate();}
                        break;
                    }
                }
            }else if(e.getAction()==2&&dragging&&!playing&&selected>=0){
                GameScene.Actor r=rows.get(selected);
                r.x=Math.max(0,Math.min(1000,Math.round(dx+e.getX()*1000/getWidth())));
                r.y=Math.max(0,Math.min(1000,Math.round(dy+e.getY()*1000/getHeight())));invalidate();
            }
            return true;
        }
    }
    void add(){
        if(rows.size()>=16||photos.isEmpty()){info(photos.isEmpty()?"В проекте нужны PNG, JPG или WebP":"До 16 объектов");return;}
        new AlertDialog.Builder(a).setTitle("Спрайт").setItems(photos.toArray(new String[0]),(d,i)->{
            try{String p=photos.get(i);load(p);rows.add(new GameScene.Actor(p));selected=rows.size()-1;stage.invalidate();}
            catch(Exception e){a.studio.error(e);}
        }).show();
    }
    void properties(){
        if(selected<0){info("Выберите объект");return;}
        GameScene.Actor r=rows.get(selected);
        LinearLayout form=a.studio.box(true);ScrollView wrap=new ScrollView(a);wrap.addView(form);
        AssetStudio sliders=new AssetStudio(a,root);
        SeekBar size=sliders.slider(form,"Ширина, ‰  ",600,r.size,()->{});size.setMin(30);
        SeekBar frames=sliders.slider(form,"Кадров в строке  ",32,r.frames,()->{});frames.setMin(1);
        SeekBar fps=sliders.slider(form,"Кадров/с  ",30,r.fps,()->{});fps.setMin(1);
        Spinner move=new Spinner(a),sound=new Spinner(a);
        move.setAdapter(new ArrayAdapter<>(a,android.R.layout.simple_spinner_dropdown_item,new String[]{"На месте","Влево и вправо","Вверх и вниз"}));move.setSelection(r.motion);form.addView(move);
        ArrayList<String> options=new ArrayList<>(sounds);options.add(0,"Без звука");
        sound.setAdapter(new ArrayAdapter<>(a,android.R.layout.simple_spinner_dropdown_item,options));sound.setSelection(Math.max(0,options.indexOf(r.sound)));form.addView(sound);
        Button listen=new Button(a);listen.setText("Прослушать");listen.setOnClickListener(v->play(sound.getSelectedItemPosition()==0?"":sound.getSelectedItem().toString()));form.addView(listen);
        AlertDialog panel=new AlertDialog.Builder(a).setTitle("Слой "+(selected+1)).setView(wrap).setNegativeButton("Отмена",null)
            .setNeutralButton("Убрать",(d,i)->{rows.remove(selected);selected=rows.size()-1;prune();stage.invalidate();}).setPositiveButton("Готово",null).setOnDismissListener(d->stop()).show();
        panel.getButton(-1).setOnClickListener(v->{
            if(widths.get(r.image)%frames.getProgress()!=0||images.get(r.image).getWidth()<frames.getProgress()){info("Ширина спрайта должна делиться на число кадров");return;}
            r.size=size.getProgress();r.frames=frames.getProgress();r.fps=fps.getProgress();r.motion=move.getSelectedItemPosition();
            r.sound=sound.getSelectedItemPosition()==0?"":sound.getSelectedItem().toString();panel.dismiss();stage.invalidate();
        });
    }
    void prune(){HashSet<String> keep=new HashSet<>();for(GameScene.Actor r:rows)keep.add(r.image);images.keySet().retainAll(keep);}
    void save(){
        StringBuilder data=new StringBuilder();for(GameScene.Actor r:rows)data.append(r.encode()).append('\n');
        a.getSharedPreferences("game-scenes",0).edit().putString(root.getName(),data.toString()).apply();info("Сцена сохранена на устройстве");
    }
    void export(){
        if(rows.isEmpty()){info("Добавьте объект");return;}
        EditText name=new EditText(a);name.setHint("SceneDemo");name.setSingleLine();
        new AlertDialog.Builder(a).setTitle("Новый Web-проект для APK").setView(name).setNegativeButton("Отмена",null)
        .setPositiveButton("Создать",(d,i)->{
            String id=name.getText().toString().trim();
            DragonCenter.work(a,"Экспорт сцены",()->{
                File dest=new ProjectManager(a).createEmpty(id);
                try{GameScene.export(root,dest,rows);}
                catch(Exception e){SharedUpdate.clean(dest);throw e;}
                return "Откройте «Мои проекты» → "+id+" → «Собрать APK».";
            });
        }).show();
    }
    void show(){
        LinearLayout page=a.studio.box(true),tools=a.studio.box(false);
        status=new TextView(a);status.setSingleLine();a.studio.pad(status,10,5);page.addView(status);
        stage=new Stage();selected=rows.size()-1;
        FrameLayout area=new FrameLayout(a);page.addView(area,new LinearLayout.LayoutParams(-1,0,1));area.addView(stage,new FrameLayout.LayoutParams(1,1,Gravity.CENTER));
        area.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{int w=Math.min(r-l,(b-t)*16/9);if(w>0&&w!=stage.getLayoutParams().width)stage.setLayoutParams(new FrameLayout.LayoutParams(w,w*9/16,Gravity.CENTER));});
        HorizontalScrollView strip=new HorizontalScrollView(a);strip.addView(tools);page.addView(strip);
        String[] titles={"+ Спрайт","Слой","Свойства","▶ Пуск","Сохранить","Экспорт"};
        for(int i=0;i<titles.length;i++){
            int k=i;Button b=new Button(a);b.setText(titles[i]);b.setAllCaps(false);tools.addView(b);
            b.setOnClickListener(v->{
                if(k==3){playing=!playing;b.setText(playing?"Стоп":"▶ Пуск");stage.last=android.os.SystemClock.uptimeMillis();stage.count=0;stop();stage.invalidate();return;}
                if(playing){info("Сначала остановите просмотр");return;}
                if(k==0)add();
                if(k==1&&!rows.isEmpty()){
                    String[] names=new String[rows.size()];for(int n=0;n<names.length;n++)names[n]=(n+1)+" · "+rows.get(n).image;
                    new AlertDialog.Builder(a).setTitle("Выбрать слой").setItems(names,(d,n)->{selected=n;stage.invalidate();}).show();
                }
                if(k==2)properties();if(k==4)save();if(k==5)export();
            });
        }
        Dialog d=new Dialog(a);d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Button close=new Button(a);close.setText("Закрыть");close.setOnClickListener(v->d.dismiss());tools.addView(close);
        d.setContentView(page);d.setOnDismissListener(x->{playing=false;stop();});d.show();
        d.getWindow().setLayout(-1,-1);
    }
}
