package com.example.codeboxtest;
import android.view.*;
import android.widget.*;
import android.text.*;
import android.app.*;
import java.util.List;

final class DragonSuggest implements TextWatcher,Runnable {
    final EditText editor;
    final boolean kotlin;
    final HorizontalScrollView strip;
    final LinearLayout row;
    DragonSuggest(EditText editor,boolean kotlin,LinearLayout root){
        this.editor=editor;this.kotlin=kotlin;
        strip=new HorizontalScrollView(editor.getContext());
        row=new LinearLayout(editor.getContext());strip.addView(row);
        strip.setVisibility(View.GONE);strip.setBackgroundColor(0xfff3eaff);
        root.addView(strip,-1,-2);
        editor.addTextChangedListener(this);
    }
    public void beforeTextChanged(CharSequence s,int i,int n,int c){}
    public void onTextChanged(CharSequence s,int i,int n,int c){}
    public void afterTextChanged(Editable s){
        editor.removeCallbacks(this);strip.setVisibility(View.GONE);
        if(editor.hasFocus())editor.postDelayed(this,145);
    }
    static void apply(EditText e,int pos,String original,String word){
        Editable text=e.getText();
        if(pos<0||e.getSelectionStart()!=pos||e.getSelectionEnd()!=pos||pos>text.length())return;
        int start=DragonHints.start(text,pos);
        if(!text.subSequence(start,pos).toString().equals(original))return;
        int end=pos;
        while(end<text.length()&&Character.isJavaIdentifierPart(text.charAt(end)))end++;
        text.replace(start,end,word);
        e.setSelection(start+word.length());
    }
    public void run(){
        if(!editor.hasFocus()||!editor.isShown())return;
        int pos=editor.getSelectionStart();
        if(pos<0||editor.getSelectionEnd()!=pos)return;
        Editable text=editor.getText();
        String prefix=text.subSequence(DragonHints.start(text,pos),pos).toString();
        row.removeAllViews();
        for(String word:DragonHints.matches(text,pos,kotlin,false)){
            TextView b=new TextView(editor.getContext());b.setText(word);b.setTextColor(0xff5211a4);
            b.setTextSize(15);int unit=(int)(editor.getResources().getDisplayMetrics().density*10);
            b.setPadding(unit,unit,unit,unit);
            b.setOnClickListener(v->{apply(editor,pos,prefix,word);editor.removeCallbacks(this);strip.setVisibility(View.GONE);});
            row.addView(b);
        }
        strip.scrollTo(0,0);strip.setVisibility(row.getChildCount()==0?View.GONE:View.VISIBLE);
    }
    static void show(EditText editor,boolean kotlin){
        int pos=editor.getSelectionStart();if(pos<0)return;
        Editable text=editor.getText();
        String prefix=text.subSequence(DragonHints.start(text,pos),pos).toString();
        List<String> options=DragonHints.matches(text,pos,kotlin,true);
        if(options.isEmpty()){Toast.makeText(editor.getContext(),"Нет совпадений",Toast.LENGTH_SHORT).show();return;}
        new AlertDialog.Builder(editor.getContext()).setTitle("Дополнить код").setItems(options.toArray(new String[0]),(d,i)->apply(editor,pos,prefix,options.get(i))).show();
    }
}
