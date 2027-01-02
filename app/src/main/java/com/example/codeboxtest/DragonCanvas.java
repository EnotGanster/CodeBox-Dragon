package com.example.codeboxtest;
import android.app.*;
import android.widget.*;
import android.view.*;
import java.io.*;

final class DragonCanvas {
    private final Activity a;
    private final DragonLayout model;
    private final LinearLayout preview;
    private boolean dark;
    private int selected=-1;
    private LinearLayout box(int orientation){
        LinearLayout l=new LinearLayout(a);l.setOrientation(orientation);return l;
    }
    private void button(LinearLayout l,String name,Runnable click){
        Button b=new Button(a);b.setText(name);b.setAllCaps(false);b.setTextSize(14);
        b.setOnClickListener(v->click.run());l.addView(b,new LinearLayout.LayoutParams(0,-2,1));
    }
    static void open(Activity a,EditText editor,File project){
        try{new DragonCanvas(a,editor,DragonLayout.read(editor.getText().toString()),project);}
        catch(IOException e){Toast.makeText(a,e.getMessage(),Toast.LENGTH_LONG).show();}
    }
    private DragonCanvas(Activity host,EditText editor,DragonLayout layout,File project){
        a=host;model=layout;
        LinearLayout page=box(1),tools=box(0);
        preview=box(1);int p=(int)(16*a.getResources().getDisplayMetrics().density);
        preview.setPadding(p,p,p,p);
        button(tools,"+ Виджет",()->new AlertDialog.Builder(a).setTitle("Добавить").setItems(DragonLayout.LABELS,(d,i)->edit(i,null)).show());
        button(tools,"↑",()->move(-1));button(tools,"↓",()->move(1));
        page.addView(tools);
        LinearLayout modes=box(0);
        ScrollView scroll=new ScrollView(a);
        HorizontalScrollView wide=new HorizontalScrollView(a);wide.setFillViewport(true);
        wide.addView(preview);scroll.addView(wide);
        button(modes,"Свет / тьма",()->{dark=!dark;draw();});
        button(modes,"Ширина",()->new AlertDialog.Builder(a).setTitle("Ширина макета, dp")
            .setItems(new String[]{"По окну","320","412","600","840"},(dialog,i)->{
                wide.setFillViewport(i==0);
                ViewGroup.LayoutParams lp=preview.getLayoutParams();
                lp.width=i==0?-1:Math.round(new int[]{0,320,412,600,840}[i]*a.getResources().getDisplayMetrics().density);
                preview.setLayoutParams(lp);draw();
            }).show());
        button(modes,"Копия",()->{
            if(selected<0){Toast.makeText(a,"Выберите элемент",0).show();return;}
            DragonLayout.Item old=model.rows.get(selected);
            DragonLayout.Item copy=new DragonLayout.Item(old.kind,"copy_"+model.rows.size(),old.text,old.size);
            copy.radius=old.radius;copy.width=old.width;copy.height=old.height;copy.ink=old.ink;copy.fill=old.fill;
            copy.margin=old.margin;copy.padding=old.padding;copy.opacity=old.opacity;copy.gravity=old.gravity;
            for(int j=1;j<=61;j++){
                copy.id="copy_"+j;
                try{model.check(copy,null);model.rows.add(++selected,copy);draw();return;}catch(IOException ignore){}
            }
            Toast.makeText(a,"Нет места для копии",0).show();
        });
        page.addView(modes);
        page.addView(scroll,new LinearLayout.LayoutParams(-1,(int)(a.getResources().getDisplayMetrics().heightPixels*.43)));
        AlertDialog panel=new AlertDialog.Builder(a).setTitle("Удерживайте для переноса").setView(page)
            .setNegativeButton("Отмена",null).setNeutralButton("Шаблоны",null).setPositiveButton("Применить XML",null).show();
        panel.getButton(-3).setOnClickListener(v->new AlertDialog.Builder(a).setTitle("Заменить макет шаблоном")
            .setItems(ScreenKit.names,(d,i)->new AlertDialog.Builder(a).setTitle(ScreenKit.names[i])
                .setMessage("Текущий макет в конструкторе будет заменён. Обработчики кнопок в шаблон не входят.")
                .setNegativeButton("Отмена",null).setPositiveButton("Заменить",(x,y)->{
                    model.rows.clear();model.rows.addAll(ScreenKit.template(i).rows);selected=-1;draw();
                }).show()).show());
        panel.getButton(-1).setOnClickListener(v->{
            try{
                ScreenKit.drawables(project,model);
                editor.getText().replace(0,editor.length(),model.xml());panel.dismiss();
                Toast.makeText(a,"Сохраните XML в редакторе",Toast.LENGTH_SHORT).show();
            }catch(Exception ex){Toast.makeText(a,ex.getMessage(),Toast.LENGTH_LONG).show();}
        });
        draw();
    }
    void move(int delta){
        int next=selected+delta;
        if(selected<0||next<0||next>=model.rows.size())return;
        java.util.Collections.swap(model.rows,selected,next);selected=next;draw();
    }
    void draw(){
        preview.removeAllViews();
        preview.setBackgroundColor(dark?0xff171929:0xffffffff);
        for(DragonLayout.Item row:model.rows){
            TextView v;
            switch(row.kind){
                case 1:v=new Button(a);break;
                case 2:v=new EditText(a);v.setFocusable(false);break;
                case 3:v=new CheckBox(a);break;
                case 4:v=new Switch(a);break;
                default:v=new TextView(a);
            }
            if(dark){v.setTextColor(0xfffafaff);v.setHintTextColor(0xffc1bfd0);if(row.kind==1&&row.fill.isEmpty())v.setBackgroundColor(0xff514681);}
            if(row.kind==2)v.setHint(row.text);else v.setText(row.text);
            v.setTextSize(row.size);v.setMinHeight((int)(44*a.getResources().getDisplayMetrics().density));
            if(preview.getChildCount()==selected)v.setBackgroundColor(0x33680dcc);
            v.setOnClickListener(x->{selected=model.rows.indexOf(row);draw();edit(row.kind,row);});
            if(!row.ink.isEmpty()){
                int color=android.graphics.Color.parseColor(row.ink);
                if(dark){v.setTextColor(0xfffafaff);v.setHintTextColor(0xffc1bfd0);if(row.kind==1&&row.fill.isEmpty())v.setBackgroundColor(0xff514681);}
            if(row.kind==2)v.setHintTextColor(color);else v.setTextColor(color);
            }
            if(!row.fill.isEmpty()){
                android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
                bg.setColor(android.graphics.Color.parseColor(row.fill));
                bg.setCornerRadius(row.radius*a.getResources().getDisplayMetrics().density);
                v.setBackgroundTintList(null);v.setBackground(bg);
            }
            v.setOnLongClickListener(x->x.startDragAndDrop(android.content.ClipData.newPlainText("Dragon",row.id),new View.DragShadowBuilder(x),row,0));
            v.setOnDragListener((x,event)->{
                if(!model.rows.contains(event.getLocalState()))return false;
                if(event.getAction()==DragEvent.ACTION_DRAG_ENTERED)x.setAlpha(.5f);
                if(event.getAction()==DragEvent.ACTION_DRAG_EXITED||event.getAction()==DragEvent.ACTION_DRAG_ENDED)x.setAlpha(row.opacity/100f);
                if(event.getAction()==DragEvent.ACTION_DROP){
                    int at=model.rows.indexOf(row);
                    DragonLayout.Item dragged=(DragonLayout.Item)event.getLocalState();
                    model.rows.remove(dragged);model.rows.add(at,dragged);selected=at;preview.post(this::draw);
                }
                return true;
            });
            float dp=a.getResources().getDisplayMetrics().density;
            v.setAlpha(row.opacity/100f);
            int pad=Math.round(row.padding*dp),margin=Math.round(row.margin*dp);
            if(pad>0)v.setPadding(pad,pad,pad,pad);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(row.width==0?-1:Math.round(row.width*dp),row.height==0?-2:Math.round(row.height*dp));
            lp.setMargins(margin,margin,margin,margin);
            lp.gravity=row.gravity.equals("end")?Gravity.END:row.gravity.equals("center")?Gravity.CENTER_HORIZONTAL:Gravity.START;
            preview.addView(v,lp);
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
        EditText radius=new EditText(a);radius.setHint("Скругление фона, dp · 0–128");radius.setInputType(2);form.addView(radius);
        if(old!=null&&old.radius>0)radius.setText(""+old.radius);
        EditText pad=new EditText(a),margin=new EditText(a),alpha=new EditText(a);
        pad.setHint("Внутренний отступ, dp");margin.setHint("Внешний отступ, dp");alpha.setHint("Непрозрачность, %");
        for(EditText e:new EditText[]{pad,margin,alpha}){e.setInputType(2);form.addView(e);}
        String[] values={"","start","center","end"};
        Spinner align=new Spinner(a);align.setAdapter(new ArrayAdapter<String>(a,android.R.layout.simple_spinner_dropdown_item,new String[]{"По умолчанию","Слева","По центру","Справа"}));form.addView(align);
        if(old!=null){
            align.setSelection(java.util.Arrays.asList(values).indexOf(old.gravity));
            if(old.padding>0)pad.setText(""+old.padding);
            if(old.margin>0)margin.setText(""+old.margin);
            if(old.opacity!=100)alpha.setText(""+old.opacity);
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
                item.radius=Integer.parseInt("0"+radius.getText());
                item.gravity=values[align.getSelectedItemPosition()];
                item.padding=Integer.parseInt("0"+pad.getText());item.margin=Integer.parseInt("0"+margin.getText());
                if(alpha.length()>0)item.opacity=Integer.parseInt(alpha.getText().toString());
                model.check(item,old);
                if(old==null)model.rows.add(item);else model.rows.set(model.rows.indexOf(old),item);
                selected=model.rows.indexOf(item);draw();dialog.dismiss();
            }catch(Exception e){Toast.makeText(a,e instanceof IOException?e.getMessage():"Проверьте размер",Toast.LENGTH_LONG).show();}
        });
    }
}
