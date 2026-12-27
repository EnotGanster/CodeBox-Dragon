package com.example.codeboxtest;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;

/** Компактный главный экран Codibox Dragon. Навигация через Listener. */
public final class HomeScreen {
    public interface Listener {
        void onProjects();
        void onBuild();
        void onEditor();
        // Actual MainActivity uses onLibrary(), not the legacy onGraphics().
        void onLibrary();

        // Compatibility bridge for the tablet dashboard built in group 1.
        // D8 supports Java 8 default methods at minSdk 26.
        default void onGraphics() { onLibrary(); }
        void onSettings();
    }

    private static final int BG = 0xFFF4F6FA;
    private static final int TEXT = 0xFF172B4D;
    private static final int MUTED = 0xFF64748B;
    private static final int WHITE = Color.WHITE;

    private final Activity activity;
    private final Listener listener;
    private final View view;
    private final TextView projectsButton;
    private final DragonTabletDashboard tabletDashboard;

    public HomeScreen(Activity activity, Listener listener) {
        this.activity = activity;
        this.listener = listener;

        // Phone UI remains unchanged. Tablet UI is isolated in a second class;
        // no MainActivity, builder, signing or settings code is replaced.
        if (DragonTabletLayout.isTabletWindow(activity)) {
            tabletDashboard = new DragonTabletDashboard(activity, listener);
            projectsButton = null;
            view = tabletDashboard.getView();
            return;
        }
        tabletDashboard = null;

        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BG);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(12), dp(20), dp(24));
        scroll.addView(root);

        ImageView logo = new ImageView(activity);
        int logoId = activity.getResources().getIdentifier(
                "codibox_dragon", "drawable", activity.getPackageName());
        if (logoId != 0) logo.setImageResource(logoId);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams logoParams =
                new LinearLayout.LayoutParams(-1, dp(140));
        logoParams.bottomMargin = dp(2);
        root.addView(logo, logoParams);

        LinearLayout hero = new LinearLayout(activity);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(dp(22), dp(24), dp(22), dp(22));
        GradientDrawable gradient = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF8853F2, 0xFF5427C8});
        gradient.setCornerRadius(dp(26));
        hero.setBackground(gradient);
        LinearLayout.LayoutParams heroParams =
                new LinearLayout.LayoutParams(-1, -2);
        heroParams.topMargin = dp(4);
        root.addView(hero, heroParams);

        TextView slogan = label("Создавай.\nПиши. Развивай.", 25, WHITE, true);
        hero.addView(slogan);

        projectsButton = label("", 17, WHITE, true);
        projectsButton.setGravity(Gravity.CENTER);
        projectsButton.setSingleLine(true);
        projectsButton.setPadding(dp(12), dp(12), dp(12), dp(12));
        projectsButton.setBackground(background(0xFF7850D2, 17));
        LinearLayout.LayoutParams buttonParams =
                new LinearLayout.LayoutParams(-1, -2);
        buttonParams.topMargin = dp(18);
        hero.addView(projectsButton, buttonParams);
        projectsButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (HomeScreen.this.listener != null)
                    HomeScreen.this.listener.onProjects();
            }
        });

        TextView heading = label("Инструменты разработки", 18, TEXT, true);
        heading.setPadding(0, dp(20), 0, dp(12));
        root.addView(heading);

        addCard(root, "⚙️", "Сборка APK и AAB", "Локальная сборка APK и AAB", 0);
        addCard(root, "🖋️", "Редактор кода", "Java, XML, подсветка и автодополнение", 1);
        addCard(root, "📚", "Библиотека проектов", "Шаблоны и готовые проекты", 2);
        addCard(root, "⚙", "Настройки", "Инструменты, темы и параметры IDE", 3);

        TextView footer = label("Codibox Dragon • Offline Android IDE", 13, MUTED, false);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(22), 0, dp(12));
        root.addView(footer);

        refreshProjectCount();
        view = scroll;
    }

    public View getView() {
        return view;
    }

    public void refreshProjectCount() {
        if (tabletDashboard != null) {
            tabletDashboard.refreshProjects();
            return;
        }
        File dir = new File(activity.getFilesDir(), "projects");
        File[] files = dir.listFiles();
        int count = 0;
        if (files != null) {
            for (File file : files) {
                if (file.isDirectory() && !java.nio.file.Files.isSymbolicLink(file.toPath()))
                    count++;
            }
        }
        int mod10 = count % 10;
        int mod100 = count % 100;
        String noun = (mod10 == 1 && mod100 != 11) ? "мой проект"
                : (mod10 >= 2 && mod10 <= 4 && (mod100 < 12 || mod100 > 14))
                ? "моих проекта" : "моих проектов";
        projectsButton.setText(count + " " + noun + "  ❯");
    }

    private void addCard(LinearLayout root, String emoji, String title,
                         String description, final int action) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        card.setBackground(background(WHITE, 18));
        card.setElevation(dp(2));

        LinearLayout.LayoutParams cardParams =
                new LinearLayout.LayoutParams(-1, -2);
        cardParams.bottomMargin = dp(10);

        TextView icon = label(emoji, 25, TEXT, false);
        icon.setGravity(Gravity.CENTER);
        card.addView(icon, new LinearLayout.LayoutParams(dp(44), dp(44)));

        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams contentParams =
                new LinearLayout.LayoutParams(0, -2, 1);
        contentParams.leftMargin = dp(10);
        content.addView(label(title, 16, TEXT, true));
        TextView desc = label(description, 13, MUTED, false);
        desc.setPadding(0, dp(5), 0, 0);
        content.addView(desc);
        card.addView(content, contentParams);
        card.addView(label("›", 26, MUTED, false));

        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (listener == null) return;
                switch (action) {
                    case 0: listener.onBuild(); break;
                    case 1: listener.onEditor(); break;
                    case 2: listener.onLibrary(); break;
                    case 3: listener.onSettings(); break;
                    default: break;
                }
            }
        });
        root.addView(card, cardParams);
    }

    private TextView label(String text, int size, int color, boolean bold) {
        TextView label = new TextView(activity);
        label.setText(text);
        label.setTextSize(size);
        label.setTextColor(color);
        if (bold) label.setTypeface(null, Typeface.BOLD);
        return label;
    }

    private GradientDrawable background(int color, int radius) {
        GradientDrawable result = new GradientDrawable();
        result.setColor(color);
        result.setCornerRadius(dp(radius));
        return result;
    }

    private int dp(float value) {
        return (int) (value * activity.getResources().getDisplayMetrics().density + 0.5f);
    }
}
