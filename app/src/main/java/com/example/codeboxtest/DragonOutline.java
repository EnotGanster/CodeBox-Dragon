package com.example.codeboxtest;
import java.util.*;
import java.util.regex.*;

final class DragonOutline {
    private static final String COMMON="android.app.Activity android.app.AlertDialog android.os.Bundle android.os.Handler android.os.Looper android.content.Context android.content.Intent android.graphics.Color android.view.View android.view.ViewGroup android.view.LayoutInflater android.widget.Button android.widget.EditText android.widget.TextView android.widget.ImageView android.widget.Toast android.widget.ScrollView android.widget.LinearLayout android.widget.FrameLayout android.widget.CheckBox android.util.Log android.net.Uri java.io.File java.io.IOException java.util.ArrayList java.util.HashMap java.util.List java.util.Map java.util.Set java.util.HashSet java.util.Collections";
    private static final Pattern DECLARATION=Pattern.compile("^(?:(?:public|private|internal|protected|static|abstract|final|open|override|suspend|data|synchronized|native|default)\\s+)*(?:(?:class|interface|enum|object|record|fun)\\s+([\\p{L}_$][\\p{L}\\d_$]*)|(?:[\\w.$<>?,\\[\\]]+)\\s+([\\p{L}_$][\\p{L}\\d_$]*)\\s*\\()");
    static Map<String,Integer> lines(String code){
        Map<String,Integer> result=new LinkedHashMap<>();
        int n=0;
        for(String raw:code.split("\n")){
            n++;String s=raw.trim();
            if(s.isEmpty()||s.startsWith("return ")||s.startsWith("new ")||s.startsWith("throw "))continue;
            Matcher m=DECLARATION.matcher(s);
            if(m.find())result.put(n+"   "+(m.group(1)==null?m.group(2)+"()":m.group(1)),n);
            if(result.size()==500)break;
        }
        return result;
    }
    static List<String> candidates(String code,boolean kt){
        Set<String> words=new HashSet<>();
        Matcher token=Pattern.compile("\\b[A-Z][a-zA-Z0-9_]*\\b").matcher(code);
        while(token.find())words.add(token.group());
        List<String> imports=new ArrayList<>();
        for(String full:COMMON.split(" ")){
            int dot=full.lastIndexOf('.');
            String name=full.substring(dot+1);
            if(!words.contains(name)||kt&&full.startsWith("java.util.")&&!name.equals("Collections"))continue;
            if(code.contains(full)||code.contains("import "+full.substring(0,dot)+".*")||
                Pattern.compile("(?m)^\\h*import\\h+[\\w.]+\\."+name+"\\b").matcher(code).find())continue;
            imports.add(full);
        }
        return imports;
    }
    static int insertion(String code){
        Matcher m=Pattern.compile("(?m)^\\h*package\\h+[\\w.]+\\h*;?").matcher(code);
        return m.find()?m.end():0;
    }
}
