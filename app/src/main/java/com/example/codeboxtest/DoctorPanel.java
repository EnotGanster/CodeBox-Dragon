package com.example.codeboxtest;
import android.app.*;
import android.widget.*;
final class DoctorPanel {
    static void open(MainActivity a){
        ScrollView scroll=new ScrollView(a);TextView report=new TextView(a);
        a.studio.pad(report,18,14);report.setTextIsSelectable(true);scroll.addView(report);
        DragonSelfCheck.bind(report,()->{
            DragonStatus state=DragonSelfCheck.result;
            StringBuilder text=new StringBuilder(DragonControl.status(a)).append("\n\n").append(state.heading);
            for(DragonStatus.Check c:state.items)text.append("\n\n").append(c.level==0?"✓  ":c.level==1?"!  ":"×  ").append(c.name).append("\n").append(c.detail);
            report.setText(text);
        });
        AlertDialog d=new AlertDialog.Builder(a).setTitle("Dragon Doctor").setView(scroll)
            .setNegativeButton("Закрыть",null).setNeutralButton("Инструменты",(x,i)->a.studio.refreshTools())
            .setPositiveButton("Повторить",null).show();
        d.getButton(-1).setOnClickListener(v->DragonSelfCheck.run(a));DragonSelfCheck.run(a);
    }
}
