package com.example.codeboxtest;

import java.io.Writer;

/** Preserve the first diagnostics and final summary with a fixed memory ceiling. */
final class DragonDiagnostics extends Writer {
    private static final int HEAD=98304,TAIL=32768;
    private final StringBuilder first=new StringBuilder();
    private char[] last;
    private long overflow;

    @Override public void write(char[] buf,int off,int len) {
        if(off<0 || len<0 || off>buf.length-len)throw new IndexOutOfBoundsException();
        int n=Math.min(HEAD-first.length(),len);
        first.append(buf,off,n);
        off+=n;len-=n;
        if(len==0)return;
        if(last==null)last=new char[TAIL];
        if(len>TAIL){overflow+=len-TAIL;off+=len-TAIL;len=TAIL;}
        int start=(int)(overflow%TAIL);
        n=Math.min(len,TAIL-start);
        System.arraycopy(buf,off,last,start,n);
        System.arraycopy(buf,off+n,last,0,len-n);
        overflow+=len;
    }
    @Override public void write(String s,int off,int len){
        if(off<0 || len<0 || off>s.length()-len)throw new IndexOutOfBoundsException();
        while(len>0){
            int n=Math.min(len,4096);
            s.getChars(off,off+n,slice,0);
            write(slice,0,n);
            off+=n;len-=n;
        }
    }
    private final char[] slice=new char[4096];
    @Override public void flush(){}
    @Override public void close(){}
    void appendTo(StringBuilder log,String title){
        if(first.length()==0)return;
        log.append(title).append(first);
        if(overflow<=TAIL){
            if(overflow>0)log.append(last,0,(int)overflow);
        }else{
            int pos=(int)(overflow%TAIL);
            if(Character.isHighSurrogate(first.charAt(HEAD-1)))log.setLength(log.length()-1);
            log.append("\n-----\nПредупреждение: журнал ECJ сокращён, пропущено символов: ")
               .append(overflow-TAIL).append(". Счётчики относятся к видимым сообщениям.\n-----\n");
            int skip=Character.isLowSurrogate(last[pos])?1:0;
            log.append(last,pos+skip,TAIL-pos-skip).append(last,0,pos);
        }
    }
}
