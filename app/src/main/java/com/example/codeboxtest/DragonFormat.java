package com.example.codeboxtest;
import java.util.*;
import java.io.*;

final class DragonFormat {
    static final class Issue extends IOException {
        final int line;
        Issue(int n,String why){super("Строка "+n+" · "+why);line=n;}
    }
    static String indent(String text)throws Issue{
        if(text.contains("\"\"\""))throw new Issue(1,"Многострочные литералы требуют ручного форматирования");
        String[] lines=text.split("\n",-1);
        StringBuilder out=new StringBuilder();
        Deque<Character> stack=new ArrayDeque<>();
        Deque<Integer> places=new ArrayDeque<>();
        int depth=0,comment=0;
        for(int n=0;n<lines.length;n++){
            String raw=lines[n],s=raw.trim();
            int level=Math.max(0,depth-(s.startsWith("}")?1:0));
            if(n>0)out.append('\n');
            if(comment!=0)out.append(raw);
            else{
                if(!s.isEmpty())for(int i=0;i<Math.min(level,40);i++)out.append("    ");
                out.append(s);
                if(raw.endsWith("\r"))out.append('\r');
            }
            if(out.length()>1048576)throw new Issue(n+1,"Слишком большой файл");
            char quote=0;
            for(int i=0;i<s.length();i++){
                char c=s.charAt(i),next=i+1<s.length()?s.charAt(i+1):0;
                if(quote!=0){
                    if(c=='\\')i++;else if(c==quote)quote=0;
                }else if(c=='/'&&next=='*'){comment++;i++;}
                else if(comment>0){if(c=='*'&&next=='/'){comment--;i++;}}
                else if(c=='/'&&next=='/')break;
                else if(c=='\''||c=='"'||c=='\u0060')quote=c;
                else if("({[".indexOf(c)>=0){
                    if(stack.size()>4096)throw new Issue(n+1,"Слишком глубокая вложенность");
                    stack.push(c);places.push(n+1);if(c=='{')depth++;
                }else if(")}]".indexOf(c)>=0){
                    if(stack.isEmpty()||"({[".indexOf(stack.pop())!=")}]".indexOf(c))throw new Issue(n+1,"Проверьте скобку "+c);
                    places.pop();if(c=='}')depth--;
                }
            }
            if(quote!=0)throw new Issue(n+1,"Незакрытая кавычка");
        }
        if(comment>0)throw new Issue(lines.length,"Незакрытый комментарий");
        if(!stack.isEmpty())throw new Issue(places.peek(),"Нет пары для "+stack.peek());
        return out.toString();
    }
    static String compare(String before,String after){
        if(before.equals(after))return "Изменений нет";
        String[] a=before.split("\n",-1),b=after.split("\n",-1);
        int i=0,j=a.length,k=b.length;
        while(i<j&&i<k&&a[i].equals(b[i]))i++;
        while(j>i&&k>i&&a[j-1].equals(b[k-1])){j--;k--;}
        StringBuilder s=new StringBuilder("Изменённый участок со строки "+(i+1)+"\n");
        part(s,a,i,j,"− ");part(s,b,i,k,"+ ");
        return s.toString();
    }
    static void part(StringBuilder out,String[] rows,int start,int end,String sign){
        for(int i=start;i<end&&i<start+24;i++){
            String s=rows[i];out.append(sign).append(i+1).append("  ").append(s.length()>180?s.substring(0,180)+"…":s).append('\n');
        }
        if(end>start+24)out.append("… ещё ").append(end-start-24).append(" строк\n");
    }
}
