package com.example.codeboxtest;

import java.util.*;
import java.util.regex.*;

final class DragonHints {
    private static final String JAVA="abstract boolean break byte case catch char class continue default do double else enum extends final finally float for if implements import instanceof int interface long native new null package private protected public return short static super switch synchronized this throw throws true false try void volatile while String StringBuilder ArrayList HashMap List Map System Runnable Override Exception Thread";
    private static final String ANDROID="Activity Bundle Context Intent View Button TextView EditText LinearLayout ScrollView ImageView Toast AlertDialog LayoutInflater onCreate onResume onPause onDestroy onClick setContentView findViewById getApplicationContext getResources getString getText setText setTextSize setOnClickListener setVisibility startActivity runOnUiThread finish makeText show println";
    private static final String KT="fun val var class object private protected internal data sealed when is as in override suspend companion package import lateinit by lazy null true false this return super if else for while try catch finally throw String Int Boolean List MutableList Unit println listOf mutableListOf apply also let run";
    private static final Pattern WORD=Pattern.compile("[\\p{L}_$][\\p{L}\\p{N}_$]*");
    static int start(CharSequence text,int pos){
        while(pos>0&&Character.isJavaIdentifierPart(text.charAt(pos-1)))pos--;
        return pos;
    }
    static List<String> matches(CharSequence code,int pos,boolean kotlin,boolean manual){
        if(pos<0||pos>code.length())return Collections.emptyList();
        int from=start(code,pos);
        String prefix=code.subSequence(from,pos).toString();
        boolean dot=from>0&&code.charAt(from-1)=='.';
        if(!manual&&!dot&&prefix.length()<2)return Collections.emptyList();
        LinkedHashSet<String> hits=new LinkedHashSet<>();
        String before=code.subSequence(Math.max(0,from-64),from).toString();
        if(before.endsWith("System.out."))collect(hits,"println print printf flush",prefix);
        if(before.endsWith("R."))collect(hits,"id layout string drawable color mipmap style",prefix);
        if(before.endsWith("Toast."))collect(hits,"makeText LENGTH_LONG LENGTH_SHORT",prefix);
        if(before.endsWith("String."))collect(hits,"valueOf format join",prefix);
        if(dot)collect(hits,"getText setText setOnClickListener getId setVisibility length equals toString size add remove clear",prefix);
        collect(hits,code.subSequence(Math.max(0,from-16000),Math.min(code.length(),pos+8000)),prefix);
        collect(hits,(kotlin?KT:JAVA)+" "+ANDROID,prefix);
        return new ArrayList<>(hits);
    }
    static void collect(Set<String> out,CharSequence value,String prefix){
        Matcher m=WORD.matcher(value);
        while(out.size()<20&&m.find()){
            String word=m.group();
            if(word.length()<65&&!word.equals(prefix)&&word.regionMatches(true,0,prefix,0,prefix.length()))out.add(word);
        }
    }
}
