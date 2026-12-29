package com.example.codeboxtest;
import java.util.*;
import static com.example.codeboxtest.DragonStatus.*;

public class StatusTest {
    static int count;
    static void expect(boolean yes){if(!yes)throw new AssertionError("Step "+count);count++;}
    public static void main(String[] args) {
        expect(waiting().level==WAIT);
        long mib=1048576L;
        expect(storage(15*mib).level==ERROR);
        expect(storage(16*mib).level==WARN);
        expect(storage(256*mib-1).level==WARN);
        expect(storage(256*mib).level==OK);
        Check good=tool("D8",true,true,"missing");
        Check warn=tool("AAB",false,false,"bundletool");
        Check fail=tool("AAPT2",false,true,"missing");
        expect(warn.level==WARN&&warn.detail.equals("bundletool"));
        expect(fail.level==ERROR);
        expect(good.level==OK);
        for(int mask=0;mask<256;mask++){
            List<Check> items=new ArrayList<>();
            for(int i=0;i<8;i++)items.add((mask&(1<<i))==0?good:i<5?fail:warn);
            DragonStatus s=new DragonStatus(items);
            expect(s.level==((mask&31)!=0?ERROR:mask==0?OK:WARN));
            expect(s.items.size()==8&&s.items.get(0).level==s.level);
            for(int i=1;i<s.items.size();i++)expect(s.items.get(i-1).level>=s.items.get(i).level);
            items.clear();
            expect(s.items.size()==8);
        }
        System.out.println("PASS "+count+" assertions, 256 combinations");
    }
}
