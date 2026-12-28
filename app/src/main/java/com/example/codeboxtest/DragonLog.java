package com.example.codeboxtest;

import java.util.regex.Pattern;
import java.util.ArrayList;

final class DragonLog {
    static final int RED=0xffff737c, YELLOW=0xffffd65c, WHITE=0xffffffff;
    private static Pattern pattern(String s){return Pattern.compile(s,Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);}
    private static final Pattern error=pattern("^(?:\\d+\\. )?(?:error|fatal|ошибка|сбой|failed|failure)(?![а-яёa-z0-9_])|\\[(?:error|fatal)\\]|:\\s*(?:error|fatal|ошибка)(?![а-яёa-z0-9_])|(?:^|\\s)[\\w.]+Exception:|cannot be resolved|ECJ result: false|exit code: -?[1-9]|(?<![а-яёa-z0-9_])FAILED(?![а-яёa-z0-9_])|^Caused by:");
    private static final Pattern warn=pattern("^(?:\\d+\\. )?(?:warning|warn|предупреждение|внимание)(?![а-яёa-z0-9_])|\\[WARN(?:ING)?\\]|:\\s*(?:warning|предупреждение)(?![а-яёa-z0-9_])|deprecated|never used|обрезан|сомнительн|не рекомендуется");
    private static final Pattern ecj=pattern("^\\d+\\. (?:ERROR|WARNING) in ");
    private static final Pattern summary=pattern("^\\d+ problems? \\(");
    static final class Span {
        final int from,to,color;
        Span(int a,int b,int c){from=a;to=b;color=c;}
    }
    final ArrayList<Span> spans=new ArrayList<>();
    final String text;
    int errors,warnings;
    DragonLog(String source, boolean failed){
        text=source;
        int block=WHITE, last=WHITE, start=0;
        for(int p=0;p<source.length();){
            int end=source.indexOf('\n',p);
            if(end<0)end=source.length();
            String line=source.substring(p,end).trim();
            if(line.startsWith("-----")||line.startsWith("===")||line.startsWith("ECJ result:")||summary.matcher(line).find())block=WHITE;
            boolean header=ecj.matcher(line).find();
            int color=block;
            if(block==WHITE||header){
                color=error.matcher(line).find()?RED:warn.matcher(line).find()?YELLOW:WHITE;
                if(header)block=color;
                if(color==RED && !(errors>0 && (line.startsWith("ECJ result:") ||
                    line.startsWith("Статус: FAILED") || line.startsWith("ОШИБКА [") ||
                    line.startsWith("ОШИБКА: Сборка остановлена") || line.startsWith("ОШИБКА: Подпись APK"))))errors++;
                if(color==YELLOW)warnings++;
            }
            if(color!=last){
                if(last!=WHITE)spans.add(new Span(start,p,last));
                start=p;last=color;
            }
            p=end+1;
        }
        if(last!=WHITE)spans.add(new Span(start,text.length(),last));
        if(failed&&errors==0)errors=1;
    }
}
