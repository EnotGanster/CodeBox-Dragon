package com.example.codeboxtest;
import android.app.*;
import android.widget.*;
import java.io.*;
import java.util.regex.*;

final class DragonWatch {
    static String name(String file)throws IOException{
        if(!file.matches("[A-Za-z_$][a-zA-Z0-9_$]*[.]java"))throw new IOException("Нужен файл Java Activity");
        return file.substring(0,file.length()-5);
    }
    static String point(String file,String fields)throws IOException{
        String owner=name(file);
        StringBuilder line=new StringBuilder("DragonWatch_"+owner+".hit("+owner+".this, \""+owner+"\"");
        if(!fields.trim().isEmpty()){
            String[] values=fields.split(",",-1);
            if(values.length>8)throw new IOException("Не более 8 переменных");
            for(String raw:values){
                String id=raw.trim();
                if(!id.matches("[a-zA-Z_$][a-zA-Z0-9_$]{0,63}"))throw new IOException("Введите имена переменных через запятую");
                line.append(" + \"\\n").append(id).append(" = \" + java.lang.String.valueOf(").append(id).append(")");
            }
        }
        return line.append("); // Dragon:watch\n").toString();
    }
    static String change(String source,String file,int cursor,String fields,String template,boolean clear)throws IOException{
        String owner=name(file),type="DragonWatch_"+owner;
        String helper="\n"+template.replace("DragonWatch_TEMPLATE",type);
        String body=source;
        if(source.endsWith(helper))body=source.substring(0,source.length()-helper.length());
        else if(source.contains("class "+type)||source.contains("// Dragon:watch"))
            throw new IOException("Служебный блок изменён. Проверьте исходник перед правкой.");
        if(clear)return body.replaceAll("(?m)^[ \\t]*"+Pattern.quote(type)+"[.]hit\\([^\\r\\n]*?\\); // Dragon:watch\\n","");
        if(cursor<0||cursor>body.length())throw new IOException("Установите курсор внутри метода Activity");
        int pos=body.lastIndexOf('\n',cursor-1)+1;
        int end=pos;
        while(end<body.length()&&(body.charAt(end)==' '||body.charAt(end)=='\t'))end++;
        if(body.startsWith(type+".hit(",end))throw new IOException("На строке уже есть точка");
        return body.substring(0,end)+point(file,fields)+body.substring(pos)+helper;
    }
    static void show(Activity a,EditText editor,File file){
        final int cursor=editor.getSelectionStart();
        EditText vars=new EditText(a);vars.setHint("Например, count, title");vars.setSingleLine();
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle("Точка перед строкой")
            .setMessage("Курсор должен быть перед командой в нестатическом методе Java Activity. Введите доступные переменные или оставьте поле пустым. После пересборки фоновый поток остановится до 60 с, на главном появится снимок. Перед выпуском удалите точки из файла.")
            .setView(vars).setPositiveButton("Вставить",null).setNeutralButton("Убрать все",null).setNegativeButton("Отмена",null).show();
        for(int id:new int[]{-1,-3})dialog.getButton(id).setOnClickListener(v->{
            try(InputStream stream=a.getAssets().open("dragon-watch.txt")){
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                byte[] buf=new byte[4096];int n;while((n=stream.read(buf))!=-1)bytes.write(buf,0,n);
                String result=change(editor.getText().toString(),file.getName(),cursor,vars.getText().toString(),bytes.toString("UTF-8"),id==-3);
                editor.getText().replace(0,editor.length(),result);
                editor.setSelection(Math.max(0,Math.min(cursor,editor.length())));dialog.dismiss();
            }catch(Exception e){vars.setError(e.getMessage());}
        });
    }
}
