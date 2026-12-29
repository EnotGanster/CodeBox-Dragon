package com.example.codeboxtest;
import android.app.*;
import android.widget.*;
import android.view.*;
import java.io.*;

final class DragonCanvas {
    private final Activity a;
    private final DragonLayout model;
    private final LinearLayout preview;
    private int selected=-1;
    private LinearLayout box(int orientation){
        LinearLayout l=new LinearLayout(a);l.setOrientation(orientation);return l;
    }
    private void button(LinearLayout l,String name,Runnable click){
        Button b=new Button(a);b.setText(name);b.setAllCaps(false);b.setTextSize(14);
        b.setOnClickListener(v->click.run());l.addView(b,new LinearLayout.LayoutParams(0,-2,1));
    }
    static void open(Activity a,EditText editor){
        try{new DragonCanvas(a,editor,DragonLayout.read(editor.getText().toString()));}
        catch(IOException e){Toast.makeText(a,e.getMessage(),Toast.LENGTH_LONG).show();}
    }
    private DragonCanvas(Activity host,EditText editor,DragonLayout layout){
        a=host;model=layout;
        LinearLayout page=box(1),tools=box(0);
        preview=box(1);int p=(int)(16*a.getResources().getDisplayMetrics().density);
        preview.setPadding(p,p,p,p);
        button(tools,"+ Виджет",()->new AlertDialog.Builder(a).setTitle("Добавить").setItems(DragonLayout.LABELS,(d,i)->edit(i,null)).show());
        button(tools,"↑",()->move(-1));button(tools,"↓",()->move(1));
        page.addView(tools);ScrollView scroll=new ScrollView(a);scroll.addView(preview);
        page.addView(scroll,new LinearLayout.LayoutParams(-1,(int)(a.getResources().getDisplayMetrics().heightPixels*.43)));
        new AlertDialog.Builder(a).setTitle("Удерживайте для переноса").setView(page)
            .setNegativeButton("Отмена",null).setPositiveButton("Применить XML",(d,i)->editor.getText().replace(0,editor.length(),model.xml())).show();
        draw();
    }
    void move(int delta){
        int next=selected+delta;
        if(selected<0||next<0||next>=model.rows.size())return;
        java.util.Collections.swap(model.rows,selected,next);selected=next;draw();
    }
    void draw(){
        preview.removeAllViews();
        for(DragonLayout.Item row:model.rows){
            TextView v;
            switch(row.kind){
                case 1:v=new Button(a);break;
                case 2:v=new EditText(a);v.setFocusable(false);break;
                case 3:v=new CheckBox(a);break;
                case 4:v=new Switch(a);break;
                default:v=new TextView(a);
            }
            if(row.kind==2)v.setHint(row.text);else v.setText(row.text);
            v.setTextSize(row.size);v.setMinHeight((int)(44*a.getResources().getDisplayMetrics().density));
            if(preview.getChildCount()==selected)v.setBackgroundColor(0x33680dcc);
            v.setOnClickListener(x->{selected=model.rows.indexOf(row);draw();edit(row.kind,row);});
            if(!row.ink.isEmpty()){
                int color=android.graphics.Color.parseColor(row.ink);
                if(row.kind==2)v.setHintTextColor(color);else v.setTextColor(color);
            }
            if(!row.fill.isEmpty())v.setBackgroundColor(android.graphics.Color.parseColor(row.fill));
            v.setOnLongClickListener(x->x.startDragAndDrop(android.content.ClipData.newPlainText("Dragon",row.id),new View.DragShadowBuilder(x),row,0));
            v.setOnDragListener((x,event)->{
                if(!model.rows.contains(event.getLocalState()))return false;
                if(event.getAction()==DragEvent.ACTION_DRAG_ENTERED)x.setAlpha(.5f);
                if(event.getAction()==DragEvent.ACTION_DRAG_EXITED||event.getAction()==DragEvent.ACTION_DRAG_ENDED)x.setAlpha(1f);
                if(event.getAction()==DragEvent.ACTION_DROP){
                    int at=model.rows.indexOf(row);
                    DragonLayout.Item dragged=(DragonLayout.Item)event.getLocalState();
                    model.rows.remove(dragged);model.rows.add(at,dragged);selected=at;preview.post(this::draw);
                }
                return true;
            });
            float dp=a.getResources().getDisplayMetrics().density;
            preview.addView(v,row.width==0?-1:Math.round(row.width*dp),row.height==0?-2:Math.round(row.height*dp));
        }
    }
    void edit(int kind,DragonLayout.Item old){
        LinearLayout form=box(1);
        EditText id=new EditText(a),text=new EditText(a),size=new EditText(a);
        for(EditText field:new EditText[]{id,text,size}){field.setSingleLine();form.addView(field);}
        id.setHint("ID");text.setHint("Подпись");size.setHint("Размер текста, sp");size.setInputType(2);
        int n=1;for(DragonLayout.Item r:model.rows)if(r.id.startsWith("view_"))try{n=Math.max(n,Integer.parseInt(r.id.substring(5))+1);}catch(Exception ignored){}
        id.setText(old==null?"view_"+n:old.id);text.setText(old==null?DragonLayout.LABELS[kind]:old.text);size.setText(""+(old==null?16:old.size));
        EditText width=new EditText(a),height=new EditText(a),ink=new EditText(a),fill=new EditText(a);
        width.setHint("Ширина, dp · пусто = вся строка");height.setHint("Высота, dp · пусто = по содержимому");
        width.setInputType(2);height.setInputType(2);ink.setHint("Текст #RRGGBB");fill.setHint("Фон #RRGGBB");
        for(EditText f:new EditText[]{width,height,ink,fill}){f.setSingleLine();form.addView(f);}
        if(old!=null){
            if(old.width>0)width.setText(""+old.width);
            if(old.height>0)height.setText(""+old.height);
            ink.setText(old.ink);fill.setText(old.fill);
        }
        ScrollView scroll=new ScrollView(a);scroll.addView(form);
        AlertDialog.Builder b=new AlertDialog.Builder(a).setTitle(DragonLayout.LABELS[kind]).setView(scroll).setNegativeButton("Отмена",null).setPositiveButton("Готово",null);
        if(old!=null)b.setNeutralButton("Удалить",(d,i)->{model.rows.remove(old);selected=-1;draw();});
        AlertDialog dialog=b.show();
        dialog.getButton(-1).setOnClickListener(v->{
            try{
                DragonLayout.Item item=new DragonLayout.Item(kind,id.getText().toString(),text.getText().toString(),Integer.parseInt(size.getText().toString()));
                item.width=Integer.parseInt("0"+width.getText());item.height=Integer.parseInt("0"+height.getText());
                item.ink=ink.getText().toString().trim();item.fill=fill.getText().toString().trim();
                model.check(item,old);
                if(old==null)model.rows.add(item);else model.rows.set(model.rows.indexOf(old),item);
                selected=model.rows.indexOf(item);draw();dialog.dismiss();
            }catch(Exception e){Toast.makeText(a,e instanceof IOException?e.getMessage():"Проверьте размер",Toast.LENGTH_LONG).show();}
        });
    }
}
