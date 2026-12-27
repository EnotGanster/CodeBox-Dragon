package com.example.codeboxtest;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;

/** Landscape/portrait tablet workspace; reuses the phone file explorer unchanged. */
public final class DragonTabletWorkspace {
    public interface Navigation {
        void onLeave();
        void onBuild();
        void onLibrary();
        void onSettings();
    }

    private static final int PURPLE = 0xFF6A34C3;
    private static final int NAVY = 0xFF1B2E4D;
    private final Activity activity;
    private final File project;
    private final Navigation navigation;
    private final LinearLayout root;
    private final FrameLayout explorerHost;
    private final DragonTabletCodeEditor editorPane;
    private final boolean wide;

    public DragonTabletWorkspace(Activity activity, File project, Navigation navigation) {
        this.activity = activity;
        this.project = project;
        this.navigation = navigation;
        this.wide = DragonTabletLayout.isWideWindow(activity);

        root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFFF5F2FA);

        LinearLayout header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(15), dp(8), dp(15), dp(7));
        header.setBackground(bg(Color.WHITE, 0));
        TextView back = text("❮", 22, PURPLE, true);
        back.setGravity(Gravity.CENTER);
        back.setBackground(bg(0xFFF0E8FB, 13));
        header.addView(back, new LinearLayout.LayoutParams(dp(42), dp(42)));
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { confirmLeave(); }
        });
        TextView name = text("CodeBox Dragon  /  " + project.getName(), wide ? 19 : 16, NAVY, true);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nameP = new LinearLayout.LayoutParams(0, -2, 1);
        nameP.leftMargin = dp(12);
        header.addView(name, nameP);
        TextView build = text("▶ Сборка", 13, Color.WHITE, true);
        build.setGravity(Gravity.CENTER);
        build.setBackground(bg(PURPLE, 12));
        header.addView(build, new LinearLayout.LayoutParams(dp(108), dp(41)));
        build.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { navigation.onBuild(); }
        });
        root.addView(header, new LinearLayout.LayoutParams(-1, dp(63)));

        LinearLayout panels = new LinearLayout(activity);
        panels.setOrientation(LinearLayout.HORIZONTAL);
        panels.setPadding(dp(7), dp(7), dp(7), dp(7));
        root.addView(panels, new LinearLayout.LayoutParams(-1, 0, 1));

        if (wide) {
            LinearLayout sidebar = buildSidebar();
            LinearLayout.LayoutParams sideP = new LinearLayout.LayoutParams(dp(161), -1);
            sideP.rightMargin = dp(9);
            panels.addView(sidebar, sideP);
        }

        explorerHost = new FrameLayout(activity);
        explorerHost.setBackground(bg(Color.WHITE, 18));
        explorerHost.setClipToOutline(true);
        int widthDp = DragonTabletLayout.widthDp(activity);
        int explorerWidth = wide ? 270 : (widthDp >= 740 ? 255 : 219);
        LinearLayout.LayoutParams explorerP = new LinearLayout.LayoutParams(dp(explorerWidth), -1);
        explorerP.rightMargin = dp(9);
        panels.addView(explorerHost, explorerP);

        editorPane = new DragonTabletCodeEditor(activity, project, new DragonTabletCodeEditor.Actions() {
            @Override public void onOpenBuild() { DragonTabletWorkspace.this.navigation.onBuild(); }
        });
        editorPane.setBackground(bg(Color.WHITE, 18));
        panels.addView(editorPane, new LinearLayout.LayoutParams(0, -1, 1));

        // The tablet build console is a separate panel; phone UI and MainActivity
        // navigation are preserved. Never compile unsaved editor drafts.
        DragonTabletBuildPanel buildPanel = new DragonTabletBuildPanel(activity, project,
                new DragonTabletBuildPanel.EditorState() {
            @Override public boolean hasUnsavedChanges() { return editorPane.hasUnsavedChanges(); }
            @Override public void focusEditor() { editorPane.focusEditor(); }
        });
        int heightDp = activity.getResources().getConfiguration().screenHeightDp;
        boolean shortWindow = heightDp > 0 && heightDp < 500;
        root.addView(buildPanel, new LinearLayout.LayoutParams(-1,
                dp(shortWindow ? 60 : (wide ? 208 : 124))));
    }

    public View getView() { return root; }

    public void attachExplorer(View view) {
        if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
        explorerHost.removeAllViews();
        explorerHost.addView(view, new FrameLayout.LayoutParams(-1, -1));
    }

    public void openFile(File file) { editorPane.openFile(file); }
    public boolean hasUnsavedChanges() { return editorPane.hasUnsavedChanges(); }
    public void focusEditor() { editorPane.focusEditor(); }
    public void confirmLeave() {
        editorPane.confirmLeave(new Runnable() { @Override public void run() { navigation.onLeave(); } });
    }

    private LinearLayout buildSidebar() {
        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setPadding(dp(7), dp(9), dp(7), dp(12));
        bar.setBackground(bg(0xFFEDE6F9, 18));
        TextView brand = text("🐉 Dragon", 18, PURPLE, true);
        brand.setPadding(dp(8), dp(12), dp(4), dp(20));
        bar.addView(brand);
        nav(bar, "📁 Проекты", new View.OnClickListener() {
            @Override public void onClick(View v) { confirmLeave(); }
        });
        nav(bar, "🗂 Проводник", new View.OnClickListener() {
            @Override public void onClick(View v) { Toast.makeText(activity, "Проводник открыт", Toast.LENGTH_SHORT).show(); }
        });
        nav(bar, "⌨ Редактор", new View.OnClickListener() {
            @Override public void onClick(View v) { editorPane.focusEditor(); }
        });
        nav(bar, "▶ Сборка", new View.OnClickListener() {
            @Override public void onClick(View v) { navigation.onBuild(); }
        });
        nav(bar, "📚 Библиотека", new View.OnClickListener() {
            @Override public void onClick(View v) { navigation.onLibrary(); }
        });
        nav(bar, "⚙ Настройки", new View.OnClickListener() {
            @Override public void onClick(View v) { navigation.onSettings(); }
        });
        LinearLayout.LayoutParams fill = new LinearLayout.LayoutParams(-1, 0, 1);
        bar.addView(new View(activity), fill);
        TextView note = text("Режим планшета\n"
                + "APK / AAB • Java 8", 11, 0xFF68758E, false);
        note.setPadding(dp(7), dp(7), dp(5), dp(8));
        bar.addView(note);
        return bar;
    }

    private void nav(LinearLayout parent, String title, View.OnClickListener listener) {
        TextView btn = text(title, 13, NAVY, true);
        btn.setGravity(Gravity.CENTER_VERTICAL);
        btn.setPadding(dp(10), dp(7), dp(6), dp(7));
        btn.setBackground(bg(Color.WHITE, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(50));
        lp.bottomMargin = dp(8);
        parent.addView(btn, lp);
        btn.setOnClickListener(listener);
    }

    private TextView text(String s, int size, int color, boolean bold) {
        TextView t = new TextView(activity); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }
    private int dp(float v) { return DragonTabletLayout.dp(activity, v); }
    private GradientDrawable bg(int color, float radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
}
