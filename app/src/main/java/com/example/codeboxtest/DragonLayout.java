package com.example.codeboxtest;

import java.util.*;
import java.io.*;
import java.util.regex.*;

/** A deliberately small lossless XML dialect. Never rewrite foreign markup. */
final class DragonLayout {
    static final String[] TYPES={"TextView","Button","EditText","CheckBox","Switch"};
    static final String[] LABELS={"Текст","Кнопка","Поле ввода","Флажок","Переключатель"};
    static final class Item {
        int kind,size,width,height,radius;
        String ink="",fill="",gravity="";
        int padding,margin,opacity=100;
        String id,text;
        Item(int kind,String id,String text,int size){this.kind=kind;this.id=id;this.text=text;this.size=size;}
    }
    final List<Item> rows=new ArrayList<>();
    static DragonLayout starter(){
        DragonLayout l=new DragonLayout();
        l.rows.add(new Item(0,"headline","Привет, Dragon!",24));
        l.rows.add(new Item(1,"action_button","Нажми меня",16));
        return l;
    }
    void check(Item item,Item previous) throws IOException {
        if(!item.id.matches("[a-z][a-z0-9_]{0,48}") || item.id.matches("class|switch|public|private|if|else|for|new|return|void|static|default|int|boolean|true|false|null|this|super|package|import|do|while|try|catch|final|break|case|continue|throw|throws|extends|synchronized|interface|enum|long|char|byte|short|float|double|instanceof|protected|abstract|assert|const|finally|goto|implements|native|strictfp|transient|volatile"))
            throw new IOException("ID — строчные латинские буквы, цифры и _. Начните с буквы.");
        for(Item i:rows)if(i!=previous&&i.id.equals(item.id))throw new IOException("Такой ID уже есть");
        if(item.kind<0||item.kind>=TYPES.length||item.size<10||item.size>48||item.text.length()>160||item.text.matches("(?s).*\\p{Cntrl}.*"))
            throw new IOException("Текст до 160 символов, размер от 10 до 48 sp");
        if(item.radius<0||item.radius>128||item.radius>0&&item.fill.isEmpty())throw new IOException("Скругление 0–128 dp. Для скругления задайте цвет фона.");
        if(item.width<0||item.height<0||item.width>2048||item.height>2048||
           !item.ink.matches("(?:#[a-fA-F0-9]{6})?")||!item.fill.matches("(?:#[a-fA-F0-9]{6})?"))
            throw new IOException("Размеры до 2048 dp, цвета в формате #RRGGBB");
        if(!item.gravity.matches("|start|center|end")||item.padding<0||item.padding>128||item.margin<0||item.margin>128||item.opacity<10||item.opacity>100)
            throw new IOException("Отступы 0–128 dp, непрозрачность 10–100%");
        if(previous==null&&rows.size()>=60)throw new IOException("Максимум 60 элементов");
    }
    static String escape(String v){
        return v.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\\","\\\\").replace("'","\\'").replace("\"","\\&quot;").replace("@","\\@").replace("?","\\?");
    }
    String xml(){
        StringBuilder b=new StringBuilder("<LinearLayout xmlns:android=\"http://schemas.android.com/apk/res/android\"\n    android:layout_width=\"match_parent\" android:layout_height=\"match_parent\"\n    android:orientation=\"vertical\" android:padding=\"16dp\">\n");
        for(Item i:rows)b.append("    <").append(TYPES[i.kind]).append(" android:id=\"@+id/").append(i.id)
            .append("\" android:layout_width=").append(i.width==0?"\"match_parent":"\""+i.width+"dp")
            .append("\" android:layout_height=\"").append(i.height==0?"wrap_content":i.height+"dp")
            .append(i.gravity.isEmpty()?"":"\" android:layout_gravity=\""+i.gravity)
            .append(i.padding==0?"":"\" android:padding=\""+i.padding+"dp")
            .append(i.margin==0?"":"\" android:layout_margin=\""+i.margin+"dp")
            .append(i.opacity==100?"":"\" android:alpha=\"0."+i.opacity)
            .append(i.ink.isEmpty()?"":"\" android:"+(i.kind==2?"textColorHint":"textColor")+"=\""+i.ink)
            .append(i.fill.isEmpty()?"":"\" android:background=\""+(i.radius>0?"@drawable/"+ScreenKit.name(i):i.fill))
            .append("\" android:textSize=\"").append(i.size)
            .append("sp\" android:").append(i.kind==2?"hint":"text").append("=\"").append(escape(i.text)).append("\" />\n");
        return b.append("</LinearLayout>\n").toString();
    }
    static DragonLayout read(String xml)throws IOException{
        DragonLayout l=new DragonLayout();
        if(xml.trim().isEmpty())return l;
        if(xml.length()>131072)throw new IOException("Слишком большой макет");
        Matcher m=Pattern.compile("    <(\\w+) android:id=\"@\\+id/(\\w+)\" [^\\n]*?android:textSize=\"([0-9]{1,2})sp\" android:(?:hint|text)=\"([^\"]*)\" />").matcher(xml);
        while(m.find()){
            String text=m.group(4).replace("&quot;","\"").replace("&gt;",">").replace("&lt;","<").replace("&amp;","&").replaceAll("\\\\(.)","$1");
            Item i=new Item(Arrays.asList(TYPES).indexOf(m.group(1)),m.group(2),text,Integer.parseInt(m.group(3)));
            Matcher attr=Pattern.compile("android:(layout_width|layout_height|textColorHint|textColor|background)=\"([0-9]{1,4}dp|#[0-9a-fA-F]{6})\"").matcher(m.group());
            while(attr.find()){
                String k=attr.group(1),v=attr.group(2);
                if(k.startsWith("layout_")&&v.endsWith("dp")){
                    int n=Integer.parseInt(v.substring(0,v.length()-2));
                    if(k.endsWith("width"))i.width=n;else i.height=n;
                }else if(k.startsWith("text"))i.ink=v;
                else if(k.equals("background"))i.fill=v;
            }
            Matcher rounded=Pattern.compile("@drawable/dragon_round_([a-f0-9]{6})_([0-9]{1,3})").matcher(m.group());
            if(rounded.find()){i.fill="#"+rounded.group(1).toUpperCase(Locale.ROOT);i.radius=Integer.parseInt(rounded.group(2));}
            Matcher style=Pattern.compile("android:(layout_gravity|padding|layout_margin|alpha)=\"(start|center|end|[0-9]{1,3}dp|0[.][0-9]{2})\"").matcher(m.group());
            while(style.find()){
                String k=style.group(1),v=style.group(2);
                if(k.equals("layout_gravity"))i.gravity=v;
                if(k.equals("alpha")&&v.startsWith("0."))i.opacity=Integer.parseInt(v.substring(2));
                if(k.equals("padding")&&v.endsWith("dp"))i.padding=Integer.parseInt(v.replace("dp",""));
                if(k.equals("layout_margin")&&v.endsWith("dp"))i.margin=Integer.parseInt(v.replace("dp",""));
            }
            l.check(i,null);l.rows.add(i);
        }
        if(!l.xml().trim().equals(xml.trim()))throw new IOException("Здесь можно открыть макет конструктора Dragon или пустой XML. Исходный текст сохранён.");
        return l;
    }
}
