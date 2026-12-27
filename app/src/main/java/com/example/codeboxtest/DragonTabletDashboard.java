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
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.List;

/**
 * Tablet home screen based on approved CodeBox Dragon portrait sketch.
 * Pure Android views, no XML resources or new dependencies.
 * Only calls existing HomeScreen.Listener routes; no new Activity wiring.
 */
public final class DragonTabletDashboard {
    private static final int BACKGROUND = 0xFFF7F5FC;
    private static final int NAVY = 0xFF202C4A;
    private static final int MUTED = 0xFF67748D;
    private static final int PURPLE = 0xFF6630B6;
    private static final int LIGHT = 0xFFEEE6FA;
    private static final int GREEN = 0xFF258258;
    private final Activity activity;
    private final HomeScreen.Listener listener;
    private final LinearLayout root;
    private final LinearLayout cardsHost;
    private final LinearLayout recentHost;
    private TextView projectBadge;
    private TextView statusTitle;
    private TextView statusDescription;
    private int previousColumns = -1;

    public DragonTabletDashboard(Activity activity, HomeScreen.Listener listener) {
        this.activity = activity;
        this.listener = listener;
        root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BACKGROUND);

        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(24);
        page.setPadding(pad, dp(18), pad, dp(20));
        scroll.addView(page);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        buildHeader(page);
        LinearLayout banner = buildStatusBanner();
        LinearLayout.LayoutParams bannerParams = fill();
        bannerParams.topMargin = dp(18);
        page.addView(banner, bannerParams);

        cardsHost = new LinearLayout(activity);
        cardsHost.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams gridParams = fill();
        gridParams.topMargin = dp(20);
        page.addView(cardsHost, gridParams);

        LinearLayout recent = panel();
        LinearLayout.LayoutParams recentParams = fill();
        recentParams.topMargin = dp(12);
        page.addView(recent, recentParams);
        LinearLayout recentHeader = horizontal();
        recentHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView recentTitle = text("◷  Недавние проекты", 18, NAVY, true);
        recentHeader.addView(recentTitle, new LinearLayout.LayoutParams(0, -2, 1));
        TextView all = text("Все проекты  ›", 14, PURPLE, true);
        all.setPadding(dp(8), dp(8), dp(2), dp(8));
        recentHeader.addView(all);
        all.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (DragonTabletDashboard.this.listener != null) DragonTabletDashboard.this.listener.onProjects(); }
        });
        recent.addView(recentHeader);
        recentHost = new LinearLayout(activity);
        recentHost.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams recentListParams = fill();
        recentListParams.topMargin = dp(8);
        recent.addView(recentHost, recentListParams);

        TextView footer = text("CodeBox Dragon  •  Android IDE", 12, MUTED, false);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(19), 0, dp(4));
        page.addView(footer);

        root.addView(buildNavigation(), new LinearLayout.LayoutParams(-1, -2));
        refreshProjects();
        refreshStatus();
        final int initial = DragonTabletLayout.widthDp(activity);
        rebuildGrid(initial);
        // Handles tablet rotations and multi-window resizing even if Activity
        // declares configChanges and Android does not recreate HomeScreen.
        root.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                                 int oldLeft, int oldTop, int oldRight, int oldBottom) {
                int pixels = right - left;
                float density = DragonTabletDashboard.this.activity.getResources().getDisplayMetrics().density;
                int width = density > 0 ? Math.round(pixels / density) : initial;
                if (width > 0) rebuildGrid(width);
            }
        });
    }

    public View getView() { return root; }

    public void refreshProjects() {
        File[] projects = existingProjects();
        int count = projects.length;
        if (projectBadge != null) projectBadge.setText(count + " " + projectWord(count));
        recentHost.removeAllViews();
        if (count == 0) {
            TextView empty = text("Проектов пока нет. Откройте «Мои проекты», чтобы создать первый.", 14, MUTED, false);
            empty.setPadding(0, dp(12), 0, dp(12));
            recentHost.addView(empty);
            return;
        }
        int visible = Math.min(4, count);
        for (int i = 0; i < visible; i++) {
            final File project = projects[i];
            if (i > 0) recentHost.addView(divider(), new LinearLayout.LayoutParams(-1, dp(1)));
            LinearLayout row = horizontal();
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(11), 0, dp(11));
            TextView icon = text("▣", 23, PURPLE, true);
            icon.setGravity(Gravity.CENTER);
            icon.setBackground(shape(LIGHT, 13));
            row.addView(icon, new LinearLayout.LayoutParams(dp(46), dp(46)));
            LinearLayout nameColumn = new LinearLayout(activity);
            nameColumn.setOrientation(LinearLayout.VERTICAL);
            nameColumn.setPadding(dp(14), 0, dp(5), 0);
            nameColumn.addView(text(project.getName(), 16, NAVY, true));
            nameColumn.addView(text("Проект Android", 12, MUTED, false));
            row.addView(nameColumn, new LinearLayout.LayoutParams(0, -2, 1));
            if (project.lastModified() > 0) {
                String date = DateFormat.getDateInstance(DateFormat.SHORT).format(new Date(project.lastModified()));
                row.addView(text(date, 12, MUTED, false));
            }
            TextView arrow = text("  ›", 25, PURPLE, false);
            row.addView(arrow);
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    // Existing project-list navigation remains the source of truth.
                    if (DragonTabletDashboard.this.listener instanceof ProjectsScreen.Listener) {
                        ((ProjectsScreen.Listener) DragonTabletDashboard.this.listener)
                                .onOpenProject(project);
                    } else if (DragonTabletDashboard.this.listener != null) {
                        DragonTabletDashboard.this.listener.onProjects();
                    }
                }
            });
            recentHost.addView(row);
        }
    }

    private File[] existingProjects() {
        File folder = new File(activity.getFilesDir(), "projects");
        File[] all = folder.listFiles();
        if (all == null) return new File[0];
        List<File> dirs = new ArrayList<File>();
        for (File f : all) {
            try {
                if (f.isDirectory() && !java.nio.file.Files.isSymbolicLink(f.toPath())
                        && f.getName().matches("[A-Za-z][A-Za-z0-9_]{0,49}")) dirs.add(f);
            } catch (SecurityException ignored) { }
        }
        File[] result = dirs.toArray(new File[dirs.size()]);
        Arrays.sort(result, new Comparator<File>() {
            @Override public int compare(File a, File b) {
                int byTime = Long.compare(b.lastModified(), a.lastModified());
                return byTime != 0 ? byTime : a.getName().compareToIgnoreCase(b.getName());
            }
        });
        return result;
    }

    private String projectWord(int n) {
        int mod10 = n % 10;
        int mod100 = n % 100;
        if (mod10 == 1 && mod100 != 11) return "проект";
        if (mod10 >= 2 && mod10 <= 4 && (mod100 < 12 || mod100 > 14)) return "проекта";
        return "проектов";
    }

    private void buildHeader(LinearLayout page) {
        LinearLayout header = horizontal();
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView mark = text("☰", 25, PURPLE, true);
        mark.setGravity(Gravity.CENTER);
        mark.setBackground(shape(LIGHT, 15));
        header.addView(mark, new LinearLayout.LayoutParams(dp(52), dp(52)));
        mark.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (listener != null) listener.onProjects(); }
        });
        int iconId = activity.getResources().getIdentifier("codibox_dragon", "drawable", activity.getPackageName());
        if (iconId != 0) {
            ImageView logo = new ImageView(activity);
            logo.setImageResource(iconId);
            logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(54), dp(54));
            ip.leftMargin = dp(16);
            header.addView(logo, ip);
        }
        LinearLayout titles = new LinearLayout(activity);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1);
        tl.leftMargin = dp(14);
        titles.addView(text("CodeBox Dragon", 24, NAVY, true));
        titles.addView(text("Автономная Android IDE", 13, MUTED, false));
        header.addView(titles, tl);
        TextView settings = text("⚙", 27, PURPLE, true);
        settings.setGravity(Gravity.CENTER);
        settings.setContentDescription("Открыть настройки");
        settings.setBackground(shape(LIGHT, 14));
        header.addView(settings, new LinearLayout.LayoutParams(dp(48), dp(48)));
        settings.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (listener != null) listener.onSettings(); }
        });
        page.addView(header);
    }

    private LinearLayout buildStatusBanner() {
        LinearLayout banner = new LinearLayout(activity);
        banner.setOrientation(LinearLayout.HORIZONTAL);
        banner.setGravity(Gravity.CENTER_VERTICAL);
        banner.setPadding(dp(22), dp(19), dp(21), dp(19));
        GradientDrawable gradient = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFFEDE3FF, 0xFFD9C3FA});
        gradient.setCornerRadius(dp(22));
        banner.setBackground(gradient);
        LinearLayout messages = new LinearLayout(activity);
        messages.setOrientation(LinearLayout.VERTICAL);
        banner.addView(messages, new LinearLayout.LayoutParams(0, -2, 1));
        statusTitle = text("Проверка инструментов", 20, GREEN, true);
        messages.addView(statusTitle);
        statusDescription = text("Состояние среды отображается по результатам самопроверки APK", 13, MUTED, false);
        statusDescription.setPadding(0, dp(7), 0, dp(10));
        messages.addView(statusDescription);
        TextView details = text("Подробнее о среде   ›", 14, PURPLE, true);
        details.setPadding(dp(13), dp(10), dp(13), dp(10));
        details.setBackground(shape(0xFFF7F0FF, 14));
        messages.addView(details);
        details.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (listener != null) listener.onSettings(); }
        });
        int logoId = activity.getResources().getIdentifier("codibox_dragon", "drawable", activity.getPackageName());
        if (logoId != 0) {
            ImageView dragon = new ImageView(activity);
            dragon.setImageResource(logoId);
            dragon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LinearLayout.LayoutParams imageParams = new LinearLayout.LayoutParams(dp(115), dp(115));
            imageParams.leftMargin = dp(10);
            banner.addView(dragon, imageParams);
        }
        return banner;
    }

    private void refreshStatus() {
        try {
            String state = DragonStartupCheck.state(activity);
            if (DragonStartupCheck.READY.equals(state)) {
                statusTitle.setText("✓  Самопроверка APK пройдена");
                statusTitle.setTextColor(GREEN);
                statusDescription.setText("AAPT2, ECJ, D8 и подпись APK v2 проверены");
            } else if (DragonStartupCheck.CHECKING.equals(state) || DragonStartupCheck.isRunning()) {
                statusTitle.setText("◌  Проверяем инструменты…");
                statusTitle.setTextColor(PURPLE);
                statusDescription.setText("Выполняется самопроверка среды");
            } else if (DragonStartupCheck.FAILED.equals(state)) {
                statusTitle.setText("!  Проверьте инструменты");
                statusTitle.setTextColor(0xFFA56B1B);
                statusDescription.setText("Самопроверка APK обнаружила ошибку");
            } else {
                statusTitle.setText("◇  Инструменты Dragon");
                statusTitle.setTextColor(PURPLE);
                statusDescription.setText("Откройте настройки для проверки AAPT2, ECJ, D8 и подписи");
            }
        } catch (Throwable ignored) {
            statusTitle.setText("Инструменты Dragon");
            statusTitle.setTextColor(PURPLE);
            statusDescription.setText("Диагностика доступна в настройках");
        }
    }

    private void rebuildGrid(int windowWidthDp) {
        int columns = DragonTabletLayout.columns(windowWidthDp);
        if (columns == previousColumns) return;
        previousColumns = columns;
        cardsHost.removeAllViews();
        if (columns == 1) {
            addSingleCard("▣", "Мои проекты", "Файлы, исходный код и ресурсы", "projects");
            addSingleCard("▱", "Библиотека проектов", "Шаблоны и примеры", "library");
            addSingleCard("⬡", "Сборка APK / AAB", "Компиляция, упаковка и подпись", "build");
            addSingleCard("⚙", "Настройки", "Инструменты и диагностика", "settings");
        } else {
            addCardRow(new String[][] {
                {"▣", "Мои проекты", "Файлы, исходный код и ресурсы", "projects"},
                {"▱", "Библиотека проектов", "Шаблоны и примеры", "library"}
            });
            addCardRow(new String[][] {
                {"⬡", "Сборка APK / AAB", "Компиляция, упаковка и подпись", "build"},
                {"⚙", "Настройки", "Инструменты и диагностика", "settings"}
            });
        }
    }

    private void addSingleCard(String symbol, String title, String description, String action) {
        LinearLayout card = featureCard(symbol, title, description, action);
        LinearLayout.LayoutParams params = fill();
        params.bottomMargin = dp(12);
        cardsHost.addView(card, params);
    }

    private void addCardRow(String[][] definitions) {
        LinearLayout row = horizontal();
        LinearLayout.LayoutParams p = fill();
        p.bottomMargin = dp(12);
        cardsHost.addView(row, p);
        for (int i = 0; i < definitions.length; i++) {
            String[] d = definitions[i];
            LinearLayout card = featureCard(d[0], d[1], d[2], d[3]);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i > 0) cp.leftMargin = dp(14);
            row.addView(card, cp);
        }
    }

    private LinearLayout featureCard(String symbol, String title, String description, final String action) {
        LinearLayout card = panel();
        card.setMinimumHeight(dp(132));
        LinearLayout header = horizontal();
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView icon = text(symbol, 26, PURPLE, true);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(shape(LIGHT, 14));
        header.addView(icon, new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout labels = new LinearLayout(activity);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPadding(dp(13), 0, dp(4), 0);
        labels.addView(text(title, 17, NAVY, true));
        labels.addView(text(description, 12, MUTED, false));
        header.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        header.addView(text("›", 24, PURPLE, true));
        card.addView(header);
        if ("projects".equals(action)) {
            projectBadge = text("", 13, PURPLE, true);
            projectBadge.setPadding(dp(9), dp(6), dp(9), dp(6));
            projectBadge.setBackground(shape(LIGHT, 12));
            LinearLayout.LayoutParams badgeParams = fill();
            badgeParams.topMargin = dp(10);
            card.addView(projectBadge, badgeParams);
            int n = existingProjects().length;
            projectBadge.setText(n + " " + projectWord(n));
        }
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { navigate(action); }
        });
        card.setContentDescription(title);
        return card;
    }

    private void navigate(String action) {
        if (listener == null) return;
        if ("projects".equals(action)) listener.onProjects();
        else if ("library".equals(action)) listener.onGraphics();
        else if ("build".equals(action)) listener.onBuild();
        else if ("settings".equals(action)) listener.onSettings();
    }

    private LinearLayout buildNavigation() {
        LinearLayout nav = horizontal();
        nav.setGravity(Gravity.CENTER);
        nav.setPadding(dp(12), dp(9), dp(12), dp(10));
        nav.setBackground(shape(Color.WHITE, 20));
        addNav(nav, "⌂", "Главная", "home");
        addNav(nav, "▣", "Проекты", "projects");
        addNav(nav, "▱", "Библиотека", "library");
        addNav(nav, "⬡", "Сборка", "build");
        addNav(nav, "⚙", "Настройки", "settings");
        return nav;
    }

    private void addNav(LinearLayout nav, String icon, String caption, final String action) {
        LinearLayout item = new LinearLayout(activity);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        item.setPadding(dp(5), dp(7), dp(5), dp(7));
        if ("home".equals(action)) item.setBackground(shape(LIGHT, 15));
        TextView symbol = text(icon, 23, "home".equals(action) ? PURPLE : MUTED, true);
        symbol.setGravity(Gravity.CENTER);
        item.addView(symbol);
        TextView word = text(caption, 12, "home".equals(action) ? PURPLE : NAVY, "home".equals(action));
        word.setGravity(Gravity.CENTER);
        item.addView(word);
        nav.addView(item, new LinearLayout.LayoutParams(0, -2, 1));
        item.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { navigate(action); }
        });
    }

    private LinearLayout panel() {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(17), dp(18), dp(17));
        card.setBackground(shape(Color.WHITE, 19));
        card.setElevation(dp(2));
        return card;
    }

    private LinearLayout horizontal() {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        return row;
    }

    private View divider() {
        View line = new View(activity);
        line.setBackgroundColor(0xFFE8E5F0);
        return line;
    }

    private TextView text(String value, int sp, int color, boolean bold) {
        TextView v = new TextView(activity);
        v.setText(value);
        v.setTextSize(sp);
        v.setTextColor(color);
        if (bold) v.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return v;
    }

    private GradientDrawable shape(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private LinearLayout.LayoutParams fill() {
        return new LinearLayout.LayoutParams(-1, -2);
    }

    private int dp(float value) {
        return DragonTabletLayout.dp(activity, value);
    }
}
