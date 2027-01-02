package com.example.codeboxtest;

import android.app.*;
import android.graphics.*;
import android.media.MediaPlayer;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.*;
import static android.widget.LinearLayout.VERTICAL;

final class AssetStudio {
    final MainActivity a;
    final File root;
    AssetStudio(MainActivity activity,File project){a=activity;root=project;}
    void open(){
        DragonProgress wait=DragonProgress.open(a,"Поиск ресурсов…");
        new Thread(()->{
            try(Stream<java.nio.file.Path> files=Files.walk(root.toPath(),32)){
                String[] paths=files.filter(p->Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS))
                  .map(p->root.toPath().relativize(p).toString())
                  .filter(n->n.matches("(?i).+[.](png|jpg|jpeg|webp|mp3|ogg|wav|aac|m4a)"))
                  .sorted().limit(2000).toArray(String[]::new);
                a.runOnUiThread(()->{
                    wait.dismiss();if(a.isDestroyed())return;
                    new AlertDialog.Builder(a).setTitle(paths.length==0?"Нет изображений и звуков":"Ресурсы · "+paths.length)
                        .setItems(paths,(d,i)->load(new File(root,paths[i]))).setNegativeButton("Закрыть",null).show();
                });
            }catch(Exception e){a.runOnUiThread(()->{wait.dismiss();a.studio.error(e);});}
        }).start();
    }
    void load(File file){
        if(!file.getName().matches("(?i).+[.](png|jpg|jpeg|webp)")){
            MediaPlayer player=new MediaPlayer();
            try{
                player.setDataSource(file.getPath());
                Button b=new Button(a);b.setText("Загрузка…");b.setEnabled(false);
                b.setOnClickListener(v->{if(player.isPlaying()){player.pause();b.setText("Продолжить");}
                    else{player.start();b.setText("Пауза");}});
                player.setOnPreparedListener(m->{b.setEnabled(true);b.setText("Слушать · "+m.getDuration()/1000+" с");});
                player.setOnCompletionListener(m->b.setText("Повторить"));
                player.setOnErrorListener((m,x,y)->{b.setEnabled(false);b.setText("Ошибка декодирования");return true;});
                player.prepareAsync();
                new AlertDialog.Builder(a).setTitle(file.getName()).setView(b).setPositiveButton("Закрыть",null)
                   .setOnDismissListener(d->player.release()).show();
            }catch(Exception e){player.release();a.studio.error(e);}
            return;
        }
        new Thread(()->{
            BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
            BitmapFactory.decodeFile(file.getPath(),o);
            int w=o.outWidth,h=o.outHeight;
            o.inJustDecodeBounds=false;o.inSampleSize=1;
            while(Math.max(w,h)/o.inSampleSize>2048)o.inSampleSize*=2;
            Bitmap bitmap=BitmapFactory.decodeFile(file.getPath(),o);
            a.runOnUiThread(()->{
                if(a.isDestroyed())return;
                if(bitmap==null){a.studio.error(new IOException("Ошибка PNG/JPEG/WebP"));return;}
                edit(bitmap,w+" × "+h+" · просмотр 1:"+o.inSampleSize);
            });
        }).start();
    }
    SeekBar slider(LinearLayout box,String title,int max,int initial,Runnable refresh){
        TextView t=new TextView(a);box.addView(t);
        SeekBar bar=new SeekBar(a);bar.setMax(max);bar.setProgress(initial);
        t.setText(title+initial);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar b){}
            public void onStopTrackingTouch(SeekBar b){}
            public void onProgressChanged(SeekBar b,int n,boolean user){t.setText(title+n);refresh.run();}
        });
        box.addView(bar);return bar;
    }
    class Strip extends View {
        final Bitmap sheet;
        int cols=1,fps=8,index,radius;
        boolean play;
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        final Runnable next=()->{index=(index+1)%cols;invalidate();};
        Strip(Bitmap b){super(a);sheet=b;}
        void render(Canvas c,int w,int h){
            int cell=sheet.getWidth()/cols;
            float scale=Math.min((float)w/cell,(float)h/sheet.getHeight());
            float dx=(w-cell*scale)/2,dy=(h-sheet.getHeight()*scale)/2;
            RectF area=new RectF(dx,dy,w-dx,h-dy);
            PathMask.clip(c,area,radius);
            c.drawBitmap(sheet,new Rect(index*cell,0,(index+1)*cell,sheet.getHeight()),area,paint);
        }
        protected void onDraw(Canvas c){
            c.save();render(c,getWidth(),getHeight());c.restore();
            removeCallbacks(next);if(play)postDelayed(next,1000/fps);
        }
        protected void onDetachedFromWindow(){removeCallbacks(next);super.onDetachedFromWindow();}
    }
    static class PathMask {
        static void clip(Canvas canvas,RectF box,int radius){
            android.graphics.Path clip=new android.graphics.Path();
            float r=radius*Math.min(box.width(),box.height())/100f;
            clip.addRoundRect(box,r,r,android.graphics.Path.Direction.CW);canvas.clipPath(clip);
        }
    }
    void edit(Bitmap image,String title){
        LinearLayout box=new LinearLayout(a);box.setOrientation(VERTICAL);a.studio.pad(box,16,8);
        Strip strip=new Strip(image);strip.setBackgroundColor(0xffdae3f0);box.addView(strip,-1,a.studio.d(164));
        EditText cells=new EditText(a);cells.setHint("Кадров в одном ряду · 1–128");cells.setInputType(2);box.addView(cells);
        Button apply=new Button(a);apply.setText("Разделить на кадры");box.addView(apply);
        apply.setOnClickListener(v->{
            try{
                int n=Integer.parseInt(cells.getText().toString());
                if(n<1||n>128||image.getWidth()%n!=0)throw new IllegalArgumentException();
                strip.cols=n;strip.index=0;strip.invalidate();
            }catch(Exception e){cells.setError("Ширина просмотра "+image.getWidth()+" должна делиться на число кадров");}
        });
        Button play=new Button(a);play.setText("Анимация");box.addView(play);
        play.setOnClickListener(v->{strip.play=!strip.play;play.setText(strip.play?"Пауза":"Анимация");strip.invalidate();});
        Button step=new Button(a);step.setText("Следующий кадр");box.addView(step);
        step.setOnClickListener(v->{strip.play=false;play.setText("Анимация");strip.next.run();});
        SeekBar[] bars=new SeekBar[2];
        bars[0]=slider(box,"Кадров/с · минимум 1 · ",30,8,()->strip.fps=Math.max(1,bars[0].getProgress()));
        bars[1]=slider(box,"Скругление, % · ",50,0,()->{strip.radius=bars[1].getProgress();strip.invalidate();});
        Spinner size=new Spinner(a);size.setAdapter(new ArrayAdapter<String>(a,android.R.layout.simple_spinner_dropdown_item,new String[]{"96 px","192 px","512 px","1024 px"}));size.setSelection(2);box.addView(size);
        ScrollView scroll=new ScrollView(a);scroll.addView(box);
        new AlertDialog.Builder(a).setTitle(title).setView(scroll).setNegativeButton("Закрыть",null)
          .setPositiveButton("PNG в проект",(d,i)->{
            int edge=new int[]{96,192,512,1024}[size.getSelectedItemPosition()];
            Bitmap out=Bitmap.createBitmap(edge,edge,Bitmap.Config.ARGB_8888);
            strip.render(new Canvas(out),edge,edge);
            new Thread(()->{
                try{
                    File folder=new File(root,"app/src/main/res/drawable-nodpi");
                    if(!folder.getCanonicalFile().equals(folder))throw new IOException("Недопустимый путь");
                    Files.createDirectories(folder.toPath());
                    File target=new File(folder,"dragon_"+System.currentTimeMillis()+".png");
                    try(OutputStream stream=Files.newOutputStream(target.toPath(),StandardOpenOption.CREATE_NEW)){
                        if(!out.compress(Bitmap.CompressFormat.PNG,100,stream))throw new IOException("Запись PNG");
                    }
                    a.runOnUiThread(()->Toast.makeText(a,"drawable-nodpi/"+target.getName(),Toast.LENGTH_LONG).show());
                }catch(Exception e){a.runOnUiThread(()->a.studio.error(e));}
            }).start();
          }).show();
    }
}
