package com.example.codeboxtest;
import android.widget.*;
import android.view.*;
import android.graphics.Typeface;
import java.io.*;

final class TabletConsole extends LinearLayout {
    final TabletStudio ui;
    final File log;
    final ScrollView scroll;
    final TextView output;
    float dx,dy;
    long stamp=-1;
    boolean reading;
    final Runnable poll=new Runnable(){
        public void run(){
            if(!isShown())return;
            long current=log.lastModified()+log.length();
            if(!reading&&current!=stamp){
                stamp=current;reading=true;
                new Thread(()->{
                    String content="Журнал появится после сборки.";
                    try(RandomAccessFile in=new RandomAccessFile(log,"r")){
                        int n=(int)Math.min(65536,in.length());in.seek(in.length()-n);
                        byte[] data=new byte[n];in.readFully(data);content=new String(data,"UTF-8");
                    }catch(IOException ignored){}
                    String text=content;
                    ui.a.runOnUiThread(()->{reading=false;if(!isAttachedToWindow())return;output.setText(text);scroll.post(()->scroll.fullScroll(FOCUS_DOWN));});
                },"LogReader").start();
            }
            postDelayed(this,1800);
        }
    };
    TabletConsole(TabletStudio u,File project){
        super(u.a);ui=u;log=new File(u.a.getFilesDir(),"last-build-"+project.getName()+".txt");
        setOrientation(VERTICAL);setBackground(u.s.bg(u.panel,u.d(10)));setElevation(u.d(12));setClickable(true);
        LinearLayout bar=u.box(false,u.tint,3);
        TextView grip=u.text("⠿   Журнал · "+project.getName(),14,u.fg,true);grip.setGravity(Gravity.CENTER_VERTICAL);
        grip.setOnTouchListener((v,e)->{
            if(e.getAction()==MotionEvent.ACTION_DOWN){dx=e.getRawX()-getX();dy=e.getRawY()-getY();}
            if(e.getAction()==MotionEvent.ACTION_MOVE)place(e.getRawX()-dx,e.getRawY()-dy);
            return true;
        });
        bar.addView(grip,new LayoutParams(0,u.d(44),1));
        bar.addView(u.button("↻",false,()->{stamp=-1;removeCallbacks(poll);post(poll);}),u.d(46),u.d(44));
        bar.addView(u.button("×",false,this::hidePanel),u.d(46),u.d(44));addView(bar);
        output=u.text("",13,u.fg,false);output.setSingleLine(false);output.setEllipsize(null);
        output.setTextIsSelectable(true);output.setTypeface(Typeface.MONOSPACE);u.s.pad(output,10,5);
        scroll=new ScrollView(u.a);scroll.addView(output);addView(scroll,new LayoutParams(-1,0,1));
        setVisibility(GONE);
    }
    void place(float x,float y){
        View parent=(View)getParent();if(parent==null)return;
        setX(Math.max(0,Math.min(x,parent.getWidth()-getWidth())));
        setY(Math.max(0,Math.min(y,parent.getHeight()-getHeight())));
    }
    void hidePanel(){removeCallbacks(poll);setVisibility(GONE);}
    void toggle(){
        if(getVisibility()==VISIBLE){hidePanel();return;}
        View parent=(View)getParent();
        ViewGroup.LayoutParams lp=getLayoutParams();
        lp.width=Math.min(ui.d(540),parent.getWidth());lp.height=Math.min(ui.d(290),parent.getHeight());
        setLayoutParams(lp);setVisibility(VISIBLE);
        post(()->{place(parent.getWidth()-getWidth()-ui.d(20),parent.getHeight()-getHeight()-ui.d(16));poll.run();});
    }
    protected void onDetachedFromWindow(){removeCallbacks(poll);super.onDetachedFromWindow();}
}
