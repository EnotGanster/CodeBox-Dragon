package com.example.codeboxtest;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.Gravity;
import android.widget.*;

final class DragonProgress extends AlertDialog {
    private final TextView label;
    DragonProgress(Activity owner){
        super(owner);
        int gap=Math.round(16*owner.getResources().getDisplayMetrics().density);
        LinearLayout row=new LinearLayout(owner);
        row.setPadding(gap,gap,gap,gap);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(new ProgressBar(owner),2*gap,2*gap);
        label=new TextView(owner);
        label.setTextSize(16);
        label.setPaddingRelative(gap,0,0,0);
        label.setAccessibilityLiveRegion(1);
        row.addView(label,new LinearLayout.LayoutParams(0,-2,1));
        setView(row);
        setCancelable(false);
    }
    @Override public void setMessage(CharSequence message){label.setText(message);}
    static DragonProgress open(Activity owner,String message){
        DragonProgress d=new DragonProgress(owner);
        d.setMessage(message);d.show();return d;
    }
}
