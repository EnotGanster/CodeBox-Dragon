package com.example.codeboxtest;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Compact settings UI: five subpages instead of a wall of diagnostic buttons.
 * Each page runs a read-only diagnostic automatically in a worker thread.
 * The caller owns screen navigation and may supply existing installer callbacks.
 * No AndroidManifest change is required.
 */
public final class DragonSettingsCenter {
    private int BACKGROUND = 0xFFF7F6FB;
    private int PURPLE = 0xFF6534AC;
    private int NAVY = 0xFF24304E;
    private int MUTED = 0xFF67728A;
    private int SUCCESS = 0xFF21814D;
    private int WARNING = 0xFFAD7217;
    private int FAILURE = 0xFFB53D48;

    private TabletStudio tablet;
    private final Activity activity;
    private final Runnable onExit;
    private final LinearLayout root;
    private TextView currentStatus;
    private TextView currentReport;
    private LinearLayout detailActions;
    private Runnable chooseAndroidJar;
    private Runnable chooseToolchainZip;
    private volatile int generation;
    private volatile int requestSerial;
    private int currentSection = -1;
    private String lastReport = "";

    public DragonSettingsCenter(Activity activity, Runnable onExit) {
        if (activity == null) throw new IllegalArgumentException("Нет Activity");
        this.activity = activity;
        this.onExit = onExit;
        if(activity instanceof MainActivity && DragonTabletLayout.isTabletWindow(activity)){
            tablet=new TabletStudio(((MainActivity)activity).studio,false);
            BACKGROUND=tablet.bg;NAVY=tablet.fg;PURPLE=tablet.accent;MUTED=tablet.muted;
            SUCCESS=tablet.ok;WARNING=tablet.ink(1);FAILURE=tablet.ink(2);
        }
        root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BACKGROUND);
        // On Android 12 the focused root can consume BACK while a subpage is open.
        // Back on the home page is still handled by MainActivity.
        root.setFocusableInTouchMode(true);
        root.setOnKeyListener(new View.OnKeyListener() {
            @Override public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (keyCode != KeyEvent.KEYCODE_BACK || currentSection < 0) return false;
                if (event.getAction() == KeyEvent.ACTION_UP) navigateBack();
                return true;
            }
        });
        showHome();
    }

    /** The owner attaches the view via setContentView() or an existing container. */
    public View getView() { return root; }

    /** Hook existing AndroidJarInstaller chooser; it is not recreated here. */
    public void setAndroidJarAction(Runnable action) { chooseAndroidJar = action; }

    /** Hook existing ToolchainInstaller ZIP chooser; it is not recreated here. */
    public void setToolchainZipAction(Runnable action) { chooseToolchainZip = action; }

    /** Called by the existing screen after choosing an instrument file. */
    public void refreshCurrentSection() {
        runInspection(currentSection < 0 ? DragonSettingsDiagnostics.OVERVIEW : currentSection,
                generation);
    }

    public boolean navigateBack() {
        if (currentSection == -1) return false;
        showHome();
        return true;
    }

    private void showHome() {
        final int token = ++generation;
        currentSection = -1;
        currentReport = null;
        root.removeAllViews();
        ScrollView scroll = createScroll();
        LinearLayout content = pageContent(scroll);
        header(content, "Настройки", "Диагностика и обслуживание Dragon", new Runnable() {
            @Override public void run() { exit(); }
        });

        LinearLayout statusCard = card(content, 18);
        TextView heading = label("Автоматическая проверка", 18, NAVY, true);
        statusCard.addView(heading);
        currentStatus = label("Проверяем встроенные механизмы…", 14, PURPLE, true);
        add(statusCard, currentStatus, 9);
        TextView checkAgain = link("Проверить снова");
        add(statusCard, checkAgain, 10);
        checkAgain.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { runInspection(DragonSettingsDiagnostics.OVERVIEW, token); }
        });

        if(activity instanceof MainActivity){
            TextView update=action("Обновить инструменты из APK");
            update.setOnClickListener(v->((MainActivity)activity).studio.refreshTools());
            add(content,update,12);
        }
        if(tablet!=null){
            TextView theme=action("Оформление  ·  "+TabletStudio.modes[TabletStudio.mode(activity)]);
            theme.setOnClickListener(v->tablet.theme());add(content,theme,12);
        }
        if(tablet==null||!tablet.wide){
        add(content, label("Разделы", 18, NAVY, true), 23);
        if (isWideWindow()) {
            // On tablets and landscape, cards use two columns without changing
            // the underlying project/build screens or their navigation.
            LinearLayout row1 = menuRow(content);
            menuWide(row1, "⚙", "Инструменты APK", "Android API, ECJ, D8, AAPT2",
                    DragonSettingsDiagnostics.APK, false);
            menuWide(row1, "◈", "AAB и Bundletool", "DEX, SHA-256, встроенный ресурс",
                    DragonSettingsDiagnostics.AAB, true);
            LinearLayout row2 = menuRow(content);
            menuWide(row2, "◆", "Подпись и безопасность", "Ключи APK/AAB",
                    DragonSettingsDiagnostics.SIGNING, false);
            menuWide(row2, "▤", "Автозагрузка и журнал", "Установка инструментов",
                    DragonSettingsDiagnostics.STARTUP, true);
        } else {
            menu(content, "⚙", "Инструменты APK", "Android API, ECJ, D8, AAPT2",
                    DragonSettingsDiagnostics.APK);
            menu(content, "◈", "AAB и Bundletool", "DEX, SHA-256, проверка встроенной копии",
                    DragonSettingsDiagnostics.AAB);
            menu(content, "◆", "Подпись и безопасность", "AndroidKeyStore, ключи APK и AAB",
                    DragonSettingsDiagnostics.SIGNING);
            menu(content, "▤", "Автозагрузка и журнал", "Проверка инструментов после запуска",
                    DragonSettingsDiagnostics.STARTUP);
        }
        menu(content, "▣", "Совместимость Android", "Android 13–16 · 16 КБ · планшеты",
                DragonSettingsDiagnostics.COMPATIBILITY);
        }
        add(content, label("Сборку и тесты конкретного проекта запускайте из его экрана. "
                + "Здесь проводятся безопасные проверки среды.", 12, MUTED, false), 20);
        attachPage(scroll);
        root.requestFocus();
        runInspection(DragonSettingsDiagnostics.OVERVIEW, token);
    }

    private void attachPage(ScrollView scroll){
        if(tablet==null||!tablet.wide){root.addView(scroll,-1,-1);return;}
        root.setOrientation(LinearLayout.HORIZONTAL);
        ScrollView sidebar=createScroll();LinearLayout nav=pageContent(sidebar);
        add(nav,label("Настройки",22,NAVY,true),4);
        String[] titles={"Обзор","Инструменты APK","AAB и Bundletool","Подпись и ключи","Автозагрузка","Совместимость"};
        for(int i=0;i<titles.length;i++){
            final int index=i;
            TextView item=tablet.button(titles[i],i==Math.max(0,currentSection),()->{
                if(index==0)showHome();else showDetail(index,titles[index],"Диагностика Dragon");
            });
            item.setMinHeight(dp(50));add(nav,item,10);
        }
        TextView exit=action("На главную");exit.setOnClickListener(v->exit());add(nav,exit,20);
        root.addView(sidebar,dp(245),-1);root.addView(scroll,new LinearLayout.LayoutParams(0,-1,1));
        tablet.s.enter(scroll);
    }

    private void showDetail(final int section, String title, String subtitle) {
        int token = ++generation;
        currentSection = section;
        root.removeAllViews();
        ScrollView scroll = createScroll();
        LinearLayout content = pageContent(scroll);
        header(content, title, subtitle, new Runnable() {
            @Override public void run() { showHome(); }
        });
        LinearLayout resultCard = card(content, 18);
        currentStatus = label("Проверяем…", 15, PURPLE, true);
        resultCard.addView(currentStatus);
        currentReport = label("Проверка выполняется на отдельном потоке.", 12, NAVY, false);
        currentReport.setTextIsSelectable(true);
        currentReport.setTypeface(Typeface.MONOSPACE);
        currentReport.setPadding(dp(10), dp(12), dp(10), dp(12));
        currentReport.setBackground(shape(0xFFF7F6FC, 12));
        add(resultCard, currentReport, 12);
        detailActions = new LinearLayout(activity);
        detailActions.setOrientation(LinearLayout.VERTICAL);
        add(resultCard, detailActions, 14);

        if(section==DragonSettingsDiagnostics.SIGNING){
            TextView keys=action("Подготовить и проверить ключи");
            add(detailActions,keys,8);
            keys.setOnLongClickListener(v->{DragonSigning.choose(activity);return true;});
            keys.setOnClickListener(v->{
                keys.setEnabled(false);
                keys.setText("Проверяем ключи…");
                new Thread(()->{
                    DragonKeys.prepare();
                    DragonSelfCheck.run(activity);
                    activity.runOnUiThread(()->{
                        if(token!=generation||activity.isDestroyed()||activity.isFinishing())return;
                        keys.setEnabled(true);
                        keys.setText("Подготовить и проверить ключи");
                        runInspection(section,token);
                    });
                },"dragon-key-test").start();
            });
        }
        if(section==DragonSettingsDiagnostics.SIGNING||section==DragonSettingsDiagnostics.COMPATIBILITY
                ||section==DragonSettingsDiagnostics.APK){
            addToolAction(detailActions,"Разрешение установки APK",()->{
                try {
                    activity.startActivityForResult(new android.content.Intent(
                        android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        android.net.Uri.parse("package:"+activity.getPackageName())),7033);
                }catch(RuntimeException ex){
                    Toast.makeText(activity,"Откройте в Android «Установка неизвестных приложений» → CodeBox Dragon",Toast.LENGTH_LONG).show();
                }
            });
        }
        // Keep infrequently used installation controls inside the relevant subpage.
        if (section == DragonSettingsDiagnostics.APK) {
            TextView buildTest = action("▶ Проверить APK и AAB");
            add(detailActions, buildTest, 8);
            buildTest.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { startFullApkTest(); }
            });
            TextView testLog = action("Журнал самопроверки");
            add(detailActions, testLog, 8);
            testLog.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { showFullApkTestLog(); }
            });
            addToolAction(detailActions, "Выбрать android.jar", chooseAndroidJar);
            addToolAction(detailActions, "Установить инструменты из ZIP", chooseToolchainZip);
        }
        TextView rerun = action("Повторить проверку");
        add(detailActions, rerun, 8);
        rerun.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { runInspection(section, generation); }
        });
        TextView copy = action("Копировать журнал");
        add(detailActions, copy, 8);
        copy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClipboardManager manager = (ClipboardManager)
                        activity.getSystemService(Context.CLIPBOARD_SERVICE);
                if (manager != null) {
                    manager.setPrimaryClip(ClipData.newPlainText("CodeBox Dragon diagnostics", lastReport));
                    Toast.makeText(activity, "Журнал скопирован", Toast.LENGTH_SHORT).show();
                }
            }
        });
        add(content, label("Проверка инструментов не удаляет и не заменяет проекты. "
                + "Для подписи тестовой сборки Dragon может создать локальные ключи. Установщик не запускается.",
                12, MUTED, false), 20);
        attachPage(scroll);
        root.requestFocus();
        runInspection(section, token);
    }

    private void startFullApkTest() {
        if (!DragonStartupCheck.runAsync(activity.getApplicationContext(), true)) {
            Toast.makeText(activity, "Дождитесь завершения текущей проверки и повторите запуск", Toast.LENGTH_SHORT).show();
            showFullApkTestLog();
            return;
        }
        ++requestSerial; // An older quick-check must not overwrite the full-test result.
        currentStatus.setText("Выполняется самопроверка APK и AAB…");
        currentStatus.setTextColor(PURPLE);
        currentReport.setText("Создаётся временный тестовый проект: AAPT2 → ECJ → D8 → APK → подпись v1/v2/v3. Затем сравниваем DEX двух сборок, собираем и подписываем AAB.\n"
                + "Это реальная проверка сборки. Рабочие проекты не изменяются.");
        pollFullApkTest(generation);
    }

    private void showFullApkTestLog() {
        if (currentSection != DragonSettingsDiagnostics.APK || currentReport == null) return;
        String value = DragonStartupCheck.report(activity);
        lastReport = value;
        currentReport.setText(value);
        currentStatus.setText("Журнал самопроверки");
        currentStatus.setTextColor(PURPLE);
    }

    private void pollFullApkTest(final int token) {
        if (currentReport == null) return;
        currentReport.postDelayed(new Runnable() {
            private int checks;
            @Override public void run() {
                if (token != generation || currentSection != DragonSettingsDiagnostics.APK
                        || activity.isFinishing() || activity.isDestroyed()) return;
                String state = DragonStartupCheck.state(activity);
                if (DragonStartupCheck.isRunning() || DragonStartupCheck.CHECKING.equals(state)
                        || (DragonStartupCheck.UNKNOWN.equals(state) && checks < 20)) {
                    checks++;
                    currentStatus.setText("Проверка APK и AAB выполняется…");
                    currentStatus.setTextColor(PURPLE);
                    currentReport.postDelayed(this, 1200);
                } else {
                    showFullApkTestLog();
                    if (DragonStartupCheck.READY.equals(state)) {
                        currentStatus.setText("✓ Проверка APK и AAB успешна");
                        currentStatus.setTextColor(SUCCESS);
                    } else {
                        currentStatus.setText("! Проверка APK и AAB: см. журнал");
                        currentStatus.setTextColor(WARNING);
                    }
                }
            }
        }, 1200);
    }

    private void addToolAction(LinearLayout parent, String caption, final Runnable callback) {
        if (callback == null) return;
        TextView item = action(caption);
        add(parent, item, 8);
        item.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { callback.run(); }
        });
    }

    private void runInspection(final int section, final int token) {
        final int request = ++requestSerial;
        if (currentStatus != null) {
            currentStatus.setText("Проверка выполняется…");
            currentStatus.setTextColor(PURPLE);
        }
        if (currentReport != null && section == currentSection) {
            currentReport.setText("Читаем состояние инструментов и проверяем необходимые файлы…");
        }
        new Thread(new Runnable() {
            @Override public void run() {
                final DragonSettingsDiagnostics.Result result =
                        DragonSettingsDiagnostics.inspect(activity.getApplicationContext(), section);
                activity.runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (token != generation || request != requestSerial
                                || activity.isFinishing() || activity.isDestroyed()) return;
                        int color = result.state == DragonSettingsDiagnostics.OK ? SUCCESS :
                                result.state == DragonSettingsDiagnostics.WARNING ? WARNING : FAILURE;
                        if (currentStatus != null) {
                            currentStatus.setText((result.state == DragonSettingsDiagnostics.OK ? "✓ " :
                                    result.state == DragonSettingsDiagnostics.WARNING ? "! " : "✗ ")
                                    + result.title);
                            currentStatus.setTextColor(color);
                        }
                        lastReport = result.details;
                        if (currentReport != null && section == currentSection) {
                            currentReport.setText(result.details);
                        }
                    }
                });
            }
        }, "dragon-settings-check-" + section).start();
    }

    private boolean isWideWindow() {
        Configuration c = activity.getResources().getConfiguration();
        if (c != null && c.screenWidthDp > 0) return c.screenWidthDp >= 720;
        android.util.DisplayMetrics metrics = activity.getResources().getDisplayMetrics();
        return metrics != null && metrics.density > 0
                && metrics.widthPixels / metrics.density >= 720;
    }

    private LinearLayout menuRow(LinearLayout container) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(9);
        container.addView(row, p);
        return row;
    }

    private void menuWide(LinearLayout row, String mark, String title, String subtitle,
                          final int section, boolean last) {
        LinearLayout item = menuItem(mark, title, subtitle, section);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1f);
        if (!last) p.rightMargin = dp(10);
        row.addView(item, p);
    }

    private void menu(LinearLayout content, String mark, String title, String subtitle,
                      final int section) {
        LinearLayout item = menuItem(mark, title, subtitle, section);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(9);
        content.addView(item, p);
    }

    private LinearLayout menuItem(String mark, String title, String subtitle,
                                  final int section) {
        LinearLayout item = new LinearLayout(activity);
        item.setOrientation(LinearLayout.HORIZONTAL);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(13), dp(15), dp(13), dp(15));
        item.setBackground(shape(Color.WHITE, 17));
        TextView icon = label(mark, 23, PURPLE, true);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(shape(0xFFF0E9FA, 15));
        item.addView(icon, new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout labels = new LinearLayout(activity);
        labels.setOrientation(LinearLayout.VERTICAL);
        add(labels, label(title, 16, NAVY, true), 0);
        add(labels, label(subtitle, 12, MUTED, false), 5);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(0, -2, 1f);
        labelParams.leftMargin = dp(11);
        item.addView(labels, labelParams);
        item.addView(label("›", 29, PURPLE, true));
        item.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                switch (section) {
                    case DragonSettingsDiagnostics.APK:
                        showDetail(section, "Инструменты APK", "Проверка AAPT2, ECJ, D8, Android API"); break;
                    case DragonSettingsDiagnostics.AAB:
                        showDetail(section, "AAB и Bundletool", "DEX и проверка встроенного ресурса"); break;
                    case DragonSettingsDiagnostics.SIGNING:
                        showDetail(section, "Подпись и безопасность", "Ключи и сертификаты AndroidKeyStore"); break;
                    case DragonSettingsDiagnostics.STARTUP:
                        showDetail(section, "Автозагрузка и журнал", "Проверка фоновой установки инструментов"); break;
                    case DragonSettingsDiagnostics.COMPATIBILITY:
                        showDetail(section, "Совместимость Android", "Android 13–16, AAPT2, DEX, 16 КБ и планшеты"); break;
                    default:
                        showHome();
                }
            }
        });
        return item;
    }

    private void header(LinearLayout content, String title, String subtitle, final Runnable backAction) {
        LinearLayout head = new LinearLayout(activity);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = label("‹", 30, PURPLE, true);
        back.setGravity(Gravity.CENTER);
        back.setBackground(shape(0xFFECE4FA, 12));
        head.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { backAction.run(); }
        });
        LinearLayout titleBlock = new LinearLayout(activity);
        titleBlock.setOrientation(LinearLayout.VERTICAL);
        titleBlock.addView(label(title, 22, NAVY, true));
        add(titleBlock, label(subtitle, 12, MUTED, false), 4);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
        p.leftMargin = dp(13);
        head.addView(titleBlock, p);
        content.addView(head);
    }

    private ScrollView createScroll() {
        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        return scroll;
    }

    private LinearLayout pageContent(ScrollView scroll) {
        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(16), dp(18), dp(16), dp(26));
        scroll.addView(column);
        return column;
    }

    private LinearLayout card(LinearLayout container, int marginTop) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(shape(Color.WHITE, 18));
        card.setPadding(dp(17), dp(16), dp(17), dp(16));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(marginTop);
        container.addView(card, p);
        return card;
    }

    private TextView action(String caption) {
        TextView v = label(caption, 14, PURPLE, true);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(13), dp(13), dp(13), dp(13));
        v.setBackground(shape(0xFFF0E9FA, 13));
        return v;
    }

    private TextView link(String caption) {
        TextView v = label(caption, 13, PURPLE, true);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setPadding(dp(4), dp(7), dp(4), dp(7));
        return v;
    }

    private TextView label(String text, int size, int color, boolean bold) {
        TextView v = new TextView(activity);
        v.setText(text);
        v.setTextSize(size);
        v.setTextColor(color);
        if (bold) v.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return v;
    }

    private void add(LinearLayout parent, View item, int marginTop) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(marginTop);
        parent.addView(item, lp);
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        if(tablet!=null&&tablet.dark)color=color==Color.WHITE?tablet.panel:color==0xFFF7F6FC?tablet.bg:tablet.tint;
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    private int dp(float n) {
        return (int) (n * activity.getResources().getDisplayMetrics().density + 0.5f);
    }

    private void exit() {
        if (onExit != null) onExit.run();
        else activity.onBackPressed();
    }
}
