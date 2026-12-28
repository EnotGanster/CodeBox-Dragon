package com.example.codeboxtest;
import java.util.*;

public final class DiagnosticsTest {
    private static String result(DragonDiagnostics writer){
        StringBuilder text=new StringBuilder();writer.appendTo(text,"");return text.toString();
    }
    public static void main(String[] args){
        Random random=new Random(4242);
        for(int size:new int[]{0,1,98303,98304,98305,131071,131072,131073,262145,500000}){
            char[] chars=new char[size];
            for(int i=0;i<size;i++)chars[i]=(char)('a'+random.nextInt(26));
            String source=new String(chars);
            for(int mode=0;mode<3;mode++){
                DragonDiagnostics writer=new DragonDiagnostics();
                if(mode==0)writer.write(chars,0,size);
                if(mode==1)writer.write(source,0,size);
                if(mode==2)for(int pos=0;pos<size;){
                    int n=Math.min(1+random.nextInt(55000),size-pos);
                    writer.write(chars,pos,n);pos+=n;
                }
                String log=result(writer);
                if(size<=131072)assert source.equals(log);
                else{
                    assert log.startsWith(source.substring(0,98304));
                    assert log.endsWith(source.substring(size-32768));
                    assert log.contains("пропущено символов: "+(size-131072)+".");
                }
            }
        }
        System.out.println("PASS diagnostics boundary sizes, wrap and write variants");
        char[] chunk=new char[8192];Arrays.fill(chunk,'x');
        for(int run=0;run<8;run++){
            DragonDiagnostics writer=new DragonDiagnostics();
            writer.write("first",0,5);
            for(int i=0;i<8192;i++)writer.write(chunk,0,chunk.length);
            writer.write("last",0,4);
            String log=result(writer);
            assert log.startsWith("first") && log.endsWith("last") && log.length()<132000;
        }
        System.out.println("PASS eight diagnostic streams of 64 Mi characters each");
    }
}
