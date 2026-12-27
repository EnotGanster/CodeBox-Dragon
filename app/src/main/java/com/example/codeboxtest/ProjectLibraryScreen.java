package com.example.codeboxtest;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Functional offline project library with saved copies and buildable starter templates. */
public final class ProjectLibraryScreen {
    public interface Listener {
        void onLibraryBack();
        void onLibraryRestore(String id);
        void onLibraryDelete(String id);
        void onLibraryCreateTemplate(String id);
    }

    private static final int BG = 0xFFF6F5FA;
    private static final int INK = 0xFF192A46;
    private static final int MUTED = 0xFF6B788D;
    private static final int PURPLE = 0xFF8057B5;
    private final Activity activity;
    private final ProjectLibraryManager manager;
    private final Listener listener;
    private final LinearLayout root;
    private final LinearLayout content;
    private int tab; // 0 = all, 1 = saved, 2 = templates

    public ProjectLibraryScreen(Activity activity, ProjectLibraryManager manager, Listener listener) {
        this.activity = activity;
        this.manager = manager;
        this.listener = listener;
        root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(16), dp(12), dp(16), dp(12));

        LinearLayout header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = text("❮", 26, INK, true);
        back.setGravity(Gravity.CENTER);
        back.setBackground(round(Color.WHITE, 18));
        header.addView(back, new LinearLayout.LayoutParams(dp(52), dp(52)));
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { listener.onLibraryBack(); }
        });
        LinearLayout heading = new LinearLayout(activity);
        heading.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(0, -2, 1);
        headingParams.leftMargin = dp(14);
        heading.addView(text("Библиотека проектов", 22, INK, true));
        heading.addView(text("Готовые проекты и ваши копии", 12, MUTED, false));
        header.addView(heading, headingParams);
        root.addView(header);

        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(2), dp(14), dp(2), dp(24));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        refresh();
    }

    public View getView() { return root; }

    public void refresh() {
        content.removeAllViews();
        LinearLayout hero = new LinearLayout(activity);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(dp(20), dp(18), dp(20), dp(18));
        GradientDrawable purple = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF9161EC, 0xFF592AC6});
        purple.setCornerRadius(dp(22));
        hero.setBackground(purple);
        hero.addView(text("📚  Книжная полка Dragon", 20, Color.WHITE, true));
        TextView tagline = text("Сохраняйте рабочие проекты, изучайте примеры и создавайте новые приложения без интернета.",
                13, Color.WHITE, false);
        tagline.setPadding(0, dp(8), 0, 0);
        hero.addView(tagline);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2);
        hp.bottomMargin = dp(18);
        content.addView(hero, hp);

        LinearLayout tabs = new LinearLayout(activity);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        addTab(tabs, "Все", 0);
        addTab(tabs, "Мои копии", 1);
        addTab(tabs, "Шаблоны", 2);
        content.addView(tabs);

        List<ProjectLibraryManager.Entry> entries;
        try {
            entries = manager.listEntries();
        } catch (Exception e) {
            TextView error = text("Ошибка библиотеки: " + e.getMessage(), 14, 0xFFB02A2A, false);
            error.setPadding(dp(8), dp(12), 0, dp(12));
            content.addView(error);
            return;
        }
        if (tab != 2) {
            addSectionTitle("Мои сохранённые проекты", entries.size() + " копий");
            if (entries.isEmpty()) {
                LinearLayout empty = new LinearLayout(activity);
                empty.setOrientation(LinearLayout.VERTICAL);
                empty.setPadding(dp(18), dp(20), dp(18), dp(20));
                empty.setBackground(round(Color.WHITE, 18));
                empty.addView(text("📖  Ваша полка пока пуста", 17, INK, true));
                TextView info = text("Откройте «Мои проекты», нажмите ⋮ у нужного проекта и выберите «Отправить в библиотеку проектов». Оригинал останется в работе.",
                        13, MUTED, false);
                info.setPadding(0, dp(8), 0, 0);
                empty.addView(info);
                content.addView(empty);
            } else {
                for (ProjectLibraryManager.Entry entry : entries) addSavedCard(entry);
            }
        }
        if (tab != 1) {
            addSectionTitle("Готовые шаблоны", "4 примера");
            addTemplate("hello", "👋", "Привет, Android", "Простейший проект с главным экраном", 0xFFEADFFF);
            addTemplate("button", "✅", "Кнопка и действие", "Экран, кнопка и обработчик нажатия", 0xFFDFF5E6);
            addTemplate("counter", "🔢", "Счётчик", "Две кнопки и изменяющееся число", 0xFFE1EEFF);
            addTemplate("notes", "📝", "Мои заметки", "Текстовый редактор с локальным сохранением", 0xFFFFF0D8);
        }
        TextView footer = text("Все шаблоны работают офлайн · Java 8 · Android", 12, MUTED, false);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(20), 0, 0);
        content.addView(footer);
    }

    private void addTab(LinearLayout parent, String title, final int index) {
        boolean active = tab == index;
        TextView button = text(title, 13, active ? Color.WHITE : PURPLE, true);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(3), dp(12), dp(3), dp(12));
        button.setBackground(round(active ? PURPLE : 0xFFECE5F7, 14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.leftMargin = dp(2);
        lp.rightMargin = dp(2);
        lp.bottomMargin = dp(8);
        parent.addView(button, lp);
        button.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { tab = index; refresh(); }
        });
    }

    private void addSectionTitle(String label, String counter) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(3), dp(15), dp(3), dp(10));
        row.addView(text(label, 18, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(text(counter, 12, PURPLE, true));
        content.addView(row);
    }

    private void addSavedCard(final ProjectLibraryManager.Entry entry) {
        LinearLayout card = cardBase();
        LinearLayout top = new LinearLayout(activity);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView icon = text("📚", 24, PURPLE, false);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(round(0xFFECE5FA, 15));
        top.addView(icon, new LinearLayout.LayoutParams(dp(56), dp(58)));
        LinearLayout info = new LinearLayout(activity);
        info.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(0, -2, 1);
        ip.leftMargin = dp(12);
        info.addView(text(entry.name, 17, INK, true));
        String date = new SimpleDateFormat("dd.MM.yyyy  HH:mm", Locale.getDefault())
                .format(new Date(entry.savedAt));
        info.addView(text("Сохранено: " + date, 12, MUTED, false));
        top.addView(info, ip);
        card.addView(top);
        LinearLayout actions = new LinearLayout(activity);
        actions.setPadding(0, dp(14), 0, 0);
        TextView restore = action("↩  В проекты", PURPLE, Color.WHITE);
        actions.addView(restore, new LinearLayout.LayoutParams(0, dp(44), 2));
        LinearLayout.LayoutParams delParams = new LinearLayout.LayoutParams(0, dp(44), 1);
        delParams.leftMargin = dp(8);
        TextView delete = action("✕  Удалить", 0xFFB83333, 0xFFFFE9E9);
        actions.addView(delete, delParams);
        restore.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { listener.onLibraryRestore(entry.id); }
        });
        delete.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { listener.onLibraryDelete(entry.id); }
        });
        card.addView(actions);
        addCard(card);
    }

    private void addTemplate(final String id, String emoji, String name, String description, int accent) {
        LinearLayout card = cardBase();
        LinearLayout top = new LinearLayout(activity);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView image = text(emoji, 25, INK, false);
        image.setGravity(Gravity.CENTER);
        image.setBackground(round(accent, 16));
        top.addView(image, new LinearLayout.LayoutParams(dp(58), dp(60)));
        LinearLayout info = new LinearLayout(activity);
        info.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(0, -2, 1);
        ip.leftMargin = dp(12);
        info.addView(text(name, 17, INK, true));
        TextView subtitle = text(description, 12, MUTED, false);
        subtitle.setPadding(0, dp(4), 0, 0);
        info.addView(subtitle);
        top.addView(info, ip);
        card.addView(top);
        TextView button = action("＋  Создать из шаблона", PURPLE, 0xFFF2EBFA);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, dp(43));
        bp.topMargin = dp(12);
        card.addView(button, bp);
        button.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { listener.onLibraryCreateTemplate(id); }
        });
        addCard(card);
    }

    private LinearLayout cardBase() {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(15), dp(14), dp(15), dp(14));
        card.setBackground(round(Color.WHITE, 20));
        card.setElevation(dp(2));
        return card;
    }

    private void addCard(LinearLayout card) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(11);
        lp.leftMargin = dp(2);
        lp.rightMargin = dp(2);
        content.addView(card, lp);
    }

    private TextView action(String title, int ink, int background) {
        TextView text = text(title, 13, ink, true);
        text.setGravity(Gravity.CENTER);
        text.setBackground(round(background, 13));
        return text;
    }

    private TextView text(String title, int size, int color, boolean bold) {
        TextView text = new TextView(activity);
        text.setText(title);
        text.setTextSize(size);
        text.setTextColor(color);
        if (bold) text.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return text;
    }

    private GradientDrawable round(int fill, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private int dp(int value) {
        return (int) (value * activity.getResources().getDisplayMetrics().density + 0.5f);
    }
}
