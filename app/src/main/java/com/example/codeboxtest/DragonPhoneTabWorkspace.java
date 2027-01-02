package com.example.codeboxtest;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Locale;

/**
 * CodeBox Dragon — Stage 18.7: mobile tab usability upgrade.
 *
 * A phone editor with up to 12 project-local file tabs, retaining unsaved
 * drafts in memory while switching files. All real editing, safe saving,
 * TXT/Java replacement and document picker activity results remain owned by
 * the tested DragonMobileCodeEditor from Stage 18.5.
 *
 * This class preserves the already-tested Stage 18.6 MainActivity API.
 * Adds live unsaved markers, smart scrolling to the selected tab and a
 * compact always-visible list of open files without touching the editor.
 */
public final class DragonPhoneTabWorkspace {
    private static final int MAX_TABS = 12;
    private static final long MAX_FILE_BYTES = 1024L * 1024L;
    private static final String SESSION_MARKER = "DRAGON_PHONE_TABS_V1\n";
    private static final int PURPLE = 0xFF8059B2;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int TEXT = 0xFF25304B;

    private final Activity activity;
    private final File project;
    private final DragonMobileCodeEditor.Listener exitListener;
    private final LinearLayout root;
    private final LinearLayout tabHeader;
    private final HorizontalScrollView scrollingTabs;
    private final TextView allTabsButton;
    private final LinearLayout tabRow;
    private final FrameLayout editorContainer;
    private final ArrayList<Tab> tabs = new ArrayList<Tab>();
    private final HashMap<Tab, TextView> tabTitles = new HashMap<Tab, TextView>();
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final Runnable dirtyStatusTask = new Runnable() {
        @Override public void run() {
            if (released) return;
            refreshActiveDirtyMarker();
            if(second!=null&&tabTitles.get(pinned)!=null)setTabTitle(pinned,tabTitles.get(pinned),second.hasUnsavedChanges());
            uiHandler.postDelayed(this, 650L);
        }
    };

    private Tab activeTab;
    private DragonMobileCodeEditor activeEditor;
    private boolean released;

    private static final class Tab {
        final File file;
        String draft;
        int caret;
        boolean dirty;
        String diskFingerprint;

        Tab(File file) {
            this.file = file;
        }
    }

    public DragonPhoneTabWorkspace(Activity activity, File project, File firstFile,
                                   DragonMobileCodeEditor.Listener exitListener)
            throws IOException {
        if (activity == null || project == null || firstFile == null || exitListener == null) {
            throw new IOException("Не указаны экран, проект, файл или действие выхода.");
        }
        this.activity = activity;
        this.project = project.getCanonicalFile();
        if (!this.project.isDirectory()
                || Files.isSymbolicLink(this.project.toPath())) {
            throw new IOException("Папка проекта недоступна или является ссылкой.");
        }
        this.exitListener = exitListener;

        root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(TabletStudio.night(activity)?0xff151529:0xFFFFFFFF);

        // A fixed button remains visible when 12 tabs extend beyond the screen.
        tabHeader = new LinearLayout(activity);
        tabHeader.setGravity(Gravity.CENTER_VERTICAL);
        tabHeader.setOrientation(LinearLayout.HORIZONTAL);
        root.addView(tabHeader, new LinearLayout.LayoutParams(-1, -2));

        scrollingTabs = new HorizontalScrollView(activity);
        scrollingTabs.setHorizontalScrollBarEnabled(false);
        scrollingTabs.setFillViewport(false);
        tabRow = new LinearLayout(activity);
        tabRow.setGravity(Gravity.CENTER_VERTICAL);
        tabRow.setPadding(dp(7), dp(5), dp(7), dp(5));
        scrollingTabs.addView(tabRow,
                new HorizontalScrollView.LayoutParams(-2, -2));
        tabHeader.addView(scrollingTabs, new LinearLayout.LayoutParams(0, -2, 1));

        allTabsButton = new TextView(activity);
        allTabsButton.setText("☰");
        allTabsButton.setTextColor(PURPLE);
        allTabsButton.setTextSize(25);
        allTabsButton.setGravity(Gravity.CENTER);
        allTabsButton.setBackground(round(WHITE, 12));
        LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(dp(43), dp(39));
        listParams.rightMargin = dp(7);
        tabHeader.addView(allTabsButton, listParams);
        allTabsButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showOpenTabsDialog(); }
        });

        editorContainer = new FrameLayout(activity);
        root.addView(editorContainer, new LinearLayout.LayoutParams(-1, 0, 1));

        File safeFirstFile = requireSafeTextFile(firstFile);
        Tab first = new Tab(safeFirstFile);
        first.diskFingerprint = fingerprint(safeFirstFile);
        tabs.add(first);
        switchTo(first, false);
        uiHandler.postDelayed(dirtyStatusTask, 650L);
    }

    public View getView() {
        return root;
    }

    public File getFile() {
        return activeTab == null ? null : activeTab.file;
    }

    /**
     * Reports true for an edited tab OR for a multi-tab session that should
     * be restored after Activity recreation, even if all files are saved.
     * MainActivity uses this to decide whether to save a draft snapshot.
     */
    public boolean hasUnsavedChanges() {
        if (tabs.size() > 1) return true;
        for (Tab t : tabs) {
            if (t == activeTab) {
                if (activeEditor != null && activeEditor.hasUnsavedChanges()) return true;
            } else if (t.dirty) return true;
        }
        return false;
    }

    public int getCaret() {
        return activeEditor == null ? 0 : activeEditor.getCaret();
    }

    /**
     * One dirty tab uses the original editor's plain-text draft protocol.
     * Multiple tabs use a versioned JSON session; MainActivity will put it
     * in its existing app-private draft cache if it exceeds Bundle size.
     */
    public String getDraft() {
        snapshotActive();
        if (tabs.size() == 1) {
            return activeEditor == null ? "" : activeEditor.getDraft();
        }
        try {
            JSONObject session = new JSONObject();
            session.put("version", 1);
            session.put("active", activeTab == null ? "" : relative(activeTab.file));
            JSONArray items = new JSONArray();
            for (Tab t : tabs) {
                JSONObject item = new JSONObject();
                item.put("path", relative(t.file));
                item.put("caret", t.caret);
                item.put("dirty", t.dirty);
                item.put("base", t.diskFingerprint == null ? "" : t.diskFingerprint);
                if (t.dirty && t.draft != null) item.put("text", t.draft);
                items.put(item);
            }
            session.put("tabs", items);
            return SESSION_MARKER + session.toString();
        } catch (Exception failure) {
            // Never silently turn serialized session data into Java source.
            return activeEditor == null ? "" : activeEditor.getDraft();
        }
    }

    public void restoreDraft(String draft, int caret) {
        if (released || activeEditor == null || draft == null) return;
        if (!draft.startsWith(SESSION_MARKER)) {
            activeEditor.restoreDraft(draft, caret);
            snapshotActive();
            renderTabs();
            return;
        }
        try {
            JSONObject session = new JSONObject(draft.substring(SESSION_MARKER.length()));
            if (session.optInt("version", 0) != 1) {
                throw new IOException("Неизвестная версия сессии вкладок.");
            }
            JSONArray entries = session.getJSONArray("tabs");
            if (entries.length() < 1 || entries.length() > MAX_TABS) {
                throw new IOException("Некорректное количество вкладок.");
            }
            ArrayList<Tab> recovered = new ArrayList<Tab>();
            for (int i = 0; i < entries.length(); i++) {
                JSONObject entry = entries.getJSONObject(i);
                File safeFile = requireSafeTextFile(
                        new File(project, entry.getString("path")));
                boolean duplicate = false;
                for (Tab existing : recovered) {
                    if (existing.file.equals(safeFile)) duplicate = true;
                }
                if (duplicate) continue;

                Tab t = new Tab(safeFile);
                t.caret = Math.max(0, entry.optInt("caret", 0));
                t.dirty = entry.optBoolean("dirty", false);
                t.diskFingerprint = entry.optString("base", "");
                if (t.dirty) {
                    String text = entry.getString("text");
                    if (text.getBytes("UTF-8").length > MAX_FILE_BYTES) {
                        throw new IOException("Черновик вкладки превышает 1 МБ.");
                    }
                    t.draft = text;
                } else {
                    t.diskFingerprint = fingerprint(safeFile);
                }
                recovered.add(t);
            }
            if (recovered.isEmpty()) throw new IOException("Нет доступных вкладок.");
            String activePath = session.optString("active", "");
            Tab preferred = recovered.get(0);
            for (Tab candidate : recovered) {
                if (relative(candidate.file).equals(activePath)) {
                    preferred = candidate;
                    break;
                }
            }

            // Construct a fresh editor before detaching the previous one.
            DragonMobileCodeEditor next = createEditor(preferred);
            if (activeEditor != null) activeEditor.release();
            tabs.clear();
            tabs.addAll(recovered);
            activeTab = preferred;remember(preferred);
            activeEditor = next;
            editorContainer.removeAllViews();
            editorContainer.addView(next.getView(),
                    new FrameLayout.LayoutParams(-1, -1));
            renderTabs();
            checkRecoveredDraftWarning(preferred);
        } catch (Exception error) {
            Toast.makeText(activity, "Не удалось восстановить вкладки: "
                    + error.getMessage(), Toast.LENGTH_LONG).show();
            // The originally opened file remains intact on disk.
        }
    }

    /** Back closes the current tab, with the editor's existing save prompt. */
    void receiveDocument(int code,android.net.Uri uri){
        if(!released && activeEditor!=null)activeEditor.receiveDocument(code,uri);
    }

    private DragonMobileCodeEditor second;
    private Tab pinned;
    private void snapshotSecond(){
        if(second==null)return;
        pinned.caret=second.getCaret();
        pinned.dirty=second.hasUnsavedChanges();
        pinned.draft=pinned.dirty?second.getDraft():null;
        pinned.diskFingerprint=second.baseFingerprint();
    }
    private void unsplit(){
        if(second==null)return;
        snapshotSecond();second.release();second=null;pinned=null;
        ((android.view.ViewGroup)activeEditor.getView().getParent()).removeView(activeEditor.getView());
        editorContainer.removeAllViews();editorContainer.addView(activeEditor.getView(),-1,-1);
        renderTabs();
    }
    void toggleSplit(){
        if(second!=null){unsplit();return;}
        ArrayList<Tab> others=new ArrayList<>(tabs);others.remove(activeTab);
        if(others.isEmpty()){notice("Откройте второй файл и нажмите ◫ ещё раз");showFilePicker(project);return;}
        String[] names=new String[others.size()];
        for(int i=0;i<names.length;i++)names[i]=relative(others.get(i).file);
        new AlertDialog.Builder(activity).setTitle("Открыть справа").setItems(names,(dialog,i)->{
            if(released)return;
            Tab t=others.get(i);
            try{
                if(t.dirty&&!fingerprint(t.file).equals(t.diskFingerprint)){
                    notice("Файл изменён на диске. Проверьте его во вкладке.");return;
                }
                second=createEditor(t);pinned=t;
                editorContainer.removeAllViews();
                LinearLayout pair=new LinearLayout(activity);pair.setBaselineAligned(false);
                editorContainer.addView(pair,-1,-1);
                android.content.SharedPreferences prefs=activity.getSharedPreferences("studio",0);
                int weight=Math.max(25,Math.min(75,prefs.getInt("splitWeight",50)));
                LinearLayout.LayoutParams left=new LinearLayout.LayoutParams(0,-1,weight),right=new LinearLayout.LayoutParams(0,-1,100-weight);
                pair.addView(activeEditor.getView(),left);
                View divider=new View(activity);divider.setBackgroundColor(0xff6085a8);pair.addView(divider,dp(12),-1);
                divider.setContentDescription("Изменить ширину окон");
                divider.setOnTouchListener((v,e)->{
                    if(e.getAction()==android.view.MotionEvent.ACTION_MOVE){
                        int[] pos=new int[2];pair.getLocationOnScreen(pos);
                        int width=Math.max(1,pair.getWidth()-v.getWidth());
                        int min=Math.min(50,Math.max(25,dp(235)*100/width));
                        int share=Math.max(min,Math.min(100-min,Math.round(100*(e.getRawX()-pos[0]-v.getWidth()/2f)/width)));
                        left.weight=share;right.weight=100-share;pair.requestLayout();
                    }
                    if(e.getAction()==android.view.MotionEvent.ACTION_UP)prefs.edit().putInt("splitWeight",(int)left.weight).apply();
                    return true;
                });
                pair.addView(second.getView(),right);
                renderTabs();
            }catch(IOException error){showError(error);}
        }).setNegativeButton("Отмена",null).show();
    }
    public void requestClose() {
        unsplit();
        if (activeEditor != null && !released) activeEditor.requestClose();
    }

    public void release() {
        if(second!=null){second.release();second=null;}
        if (released) return;
        released = true;
        uiHandler.removeCallbacks(dirtyStatusTask);
        if (activeEditor != null) activeEditor.release();
    }

    void jumpTo(File f,int line){addFileTab(f);if(activeTab!=null&&activeTab.file.equals(f)&&activeEditor!=null)activeEditor.goToLine(line);}
    void openFile(File file){ addFileTab(file); }
    void more(View anchor){ if(activeEditor!=null)activeEditor.showActions(anchor); }
    boolean ready(){
        try {
            if(second!=null&&second.hasUnsavedChanges())second.persistFile(false);
            snapshotSecond();
            for(Tab tab:tabs) if(tab!=activeTab && tab.dirty) {
                if(tab.draft==null || !fingerprint(requireSafeTextFile(tab.file)).equals(tab.diskFingerprint))
                    throw new IOException("Конфликт сохранения: "+tab.file.getName());
            }
            for(Tab tab:tabs) if(tab!=activeTab && tab.dirty) {
                tab.diskFingerprint=DragonMobileCodeEditor.commitDraft(project,tab.file,tab.draft,tab.diskFingerprint,false);
                tab.dirty=false;
                tab.draft=null;
            }
            if(activeEditor==null)return false;
            if(activeEditor.hasUnsavedChanges())activeEditor.persistFile(false);
            snapshotActive();
            return true;
        } catch(IOException e){showError(e);return false;}
    }
    private void addFileTab(File selected) {
        if (released) return;
        try {
            File safe = requireSafeTextFile(selected);
            for (Tab tab : tabs) {
                if (tab.file.equals(safe)) {
                    switchTo(tab, true);
                    return;
                }
            }
            if (tabs.size() >= MAX_TABS) {
                notice("Открыто максимум " + MAX_TABS + " вкладок");
                return;
            }
            Tab next = new Tab(safe);
            next.diskFingerprint = fingerprint(safe);
            // Do not store a tab that fails to open.
            if (switchTo(next, true)) tabs.add(next);
            renderTabs();
        } catch (Exception error) {
            showError(error);
        }
    }

    private boolean switchTo(final Tab target, boolean confirmExternalChange) {
        if (released || target == null) return false;
        if (target == activeTab && activeEditor != null) return true;

        unsplit();
        if (confirmExternalChange && target.dirty) {
            try {
                String currentDisk = fingerprint(target.file);
                if (target.diskFingerprint != null
                        && target.diskFingerprint.length() > 0
                        && !target.diskFingerprint.equals(currentDisk)) {
                    new AlertDialog.Builder(activity)
                            .setTitle("Файл изменён вне редактора")
                            .setMessage("Для вкладки «" + target.file.getName()
                                    + "» есть несохранённый черновик, но файл на диске "
                                    + "уже изменился. Восстановление черновика может "
                                    + "заменить внешние изменения при следующем сохранении.")
                            .setNegativeButton("ОТМЕНА", null)
                            .setNeutralButton("ОТКРЫТЬ С ДИСКА",
                                    new DialogInterface.OnClickListener() {
                                @Override public void onClick(DialogInterface dialog, int which) {
                                    target.dirty = false;
                                    target.draft = null;
                                    try {
                                        target.diskFingerprint = fingerprint(target.file);
                                        switchTo(target, false);
                                    } catch (IOException issue) { showError(issue); }
                                }
                            })
                            .setPositiveButton("ВЕРНУТЬ ЧЕРНОВИК",
                                    new DialogInterface.OnClickListener() {
                                @Override public void onClick(DialogInterface dialog, int which) {
                                    switchTo(target, false);
                                }
                            }).show();
                    return false;
                }
            } catch (IOException error) {
                showError(error);
                return false;
            }
        }

        try {
            DragonMobileCodeEditor newEditor = createEditor(target);
            snapshotActive();
            if (activeEditor != null) activeEditor.release();
            activeEditor = newEditor;
            activeTab = target;remember(target);
            editorContainer.removeAllViews();
            editorContainer.addView(newEditor.getView(),
                    new FrameLayout.LayoutParams(-1, -1));
            renderTabs();
            return true;
        } catch (Exception error) {
            showError(error);
            return false;
        }
    }

    private DragonMobileCodeEditor createEditor(final Tab tab) throws IOException {
        DragonMobileCodeEditor screen =
                new DragonMobileCodeEditor(activity, project, tab.file,
                        new DragonMobileCodeEditor.Listener() {
                    @Override public void onEditorClose() {
                        editorClosed(tab);
                    }
                });
        if (tab.dirty && tab.draft != null) {
            screen.restoreDraft(tab.draft, tab.caret);
        } else if (tab.caret > 0) {
            screen.restoreDraft(screen.getDraft(), tab.caret);
        }
        return screen;
    }

    private void snapshotActive() {
        snapshotSecond();
        if (activeTab == null || activeEditor == null) return;
        activeTab.caret = Math.max(0, activeEditor.getCaret());
        activeTab.dirty = activeEditor.hasUnsavedChanges();
        activeTab.draft = activeTab.dirty ? activeEditor.getDraft() : null;
        if (!activeTab.dirty) {
            try { activeTab.diskFingerprint = fingerprint(activeTab.file); }
            catch (IOException ignored) { }
        }
    }

    /** Called after the existing editor confirmed save or discard. */
    private void editorClosed(Tab closed) {
        if (released || closed != activeTab) return;
        unsplit();
        int index = tabs.indexOf(closed);
        if (activeEditor != null) activeEditor.release();
        activeEditor = null;
        activeTab = null;
        editorContainer.removeAllViews();
        tabs.remove(closed);
        if (tabs.isEmpty()) {
            released = true;
            uiHandler.removeCallbacks(dirtyStatusTask);
            exitListener.onEditorClose();
        } else {
            switchTo(tabs.get(Math.max(0, Math.min(index, tabs.size() - 1))), true);
            renderTabs();
        }
    }

    private void closeTab(final Tab selected) {
        if(selected==pinned)unsplit();
        if (selected == activeTab) {
            requestClose();
            return;
        }
        if (selected.dirty) {
            new AlertDialog.Builder(activity)
                    .setTitle("Закрыть несохранённую вкладку?")
                    .setMessage("Черновик «" + selected.file.getName()
                            + "» будет потерян. Файл на диске не изменится.")
                    .setNegativeButton("ОТМЕНА", null)
                    .setPositiveButton("ЗАКРЫТЬ БЕЗ СОХРАНЕНИЯ",
                            new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            tabs.remove(selected);
                            renderTabs();
                        }
                    }).show();
        } else {
            tabs.remove(selected);
            renderTabs();
        }
    }

    private void renderTabs() {
        tabRow.removeAllViews();
        tabTitles.clear();
        View selectedChip = null;
        for (final Tab tab : tabs) {
            boolean chosen = tab == activeTab;
            boolean isDirty = chosen && activeEditor != null
                    ? activeEditor.hasUnsavedChanges() : tab.dirty;
            LinearLayout chip = new LinearLayout(activity);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setPadding(dp(8), 0, dp(4), 0);
            chip.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{WHITE,WHITE,WHITE,WHITE,WHITE,WHITE,WHITE,WHITE,WHITE,WHITE,WHITE,WHITE,WHITE,WHITE,WHITE,chosen?DragonStudio.V:WHITE}));
            LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(-2, dp(39));
            chipParams.rightMargin = dp(5);
            tabRow.addView(chip, chipParams);
            if (chosen) selectedChip = chip;

            TextView name = new TextView(activity);
            name.setSingleLine(true);
            name.setTextSize(15);
            name.setMaxWidth(dp(150));
            name.setTypeface(Typeface.DEFAULT, chosen ? Typeface.BOLD : Typeface.NORMAL);
            name.setTextColor(chosen ? DragonStudio.V : TEXT);
            name.setGravity(Gravity.CENTER);
            if(TabletStudio.night(activity)){
                chip.setBackground(round(chosen?0xff39265e:tab==pinned?0xff25405d:0xff1a1a30,9));
                name.setTextColor(chosen?0xffe6cfff:0xffd5d3ea);
            }
            chip.addView(name, new LinearLayout.LayoutParams(-2, -1));
            tabTitles.put(tab, name);
            setTabTitle(tab, name, isDirty);
            name.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { switchTo(tab, true); }
            });
            // Long-press shows the full relative path for identical Java names.
            name.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    boolean dirty = tab == activeTab && activeEditor != null
                            ? activeEditor.hasUnsavedChanges() : tab.dirty;
                    new AlertDialog.Builder(activity)
                            .setTitle(tab.file.getName())
                            .setMessage(relative(tab.file)
                                    + (dirty ? "\n\n● Есть несохранённые изменения"
                                             : "\n\nВсе изменения сохранены"))
                            .setPositiveButton("OK", null).show();
                    return true;
                }
            });

            TextView close = new TextView(activity);
            close.setText("×");
            close.setTextSize(21);
            close.setTextColor(chosen ? DragonStudio.V : 0xFF6B7180);
            if(TabletStudio.night(activity))close.setTextColor(0xffe6cfff);
            close.setGravity(Gravity.CENTER);
            close.setContentDescription("Закрыть вкладку " + tab.file.getName());
            chip.addView(close, new LinearLayout.LayoutParams(dp(34), -1));
            close.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { closeTab(tab); }
            });
        }

        TextView plus = new TextView(activity);
        plus.setText("+");
        plus.setTextColor(PURPLE);
        plus.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        plus.setTextSize(27);
        plus.setGravity(Gravity.CENTER);
        plus.setBackground(round(WHITE, 13));
        plus.setContentDescription("Открыть ещё один файл проекта");
        tabRow.addView(plus, new LinearLayout.LayoutParams(dp(45), dp(39)));
        plus.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showFilePicker(project); }
        });

        if(TabletStudio.night(activity)){
            plus.setBackground(round(0xff302748,10));plus.setTextColor(0xffdec5ff);
            allTabsButton.setBackground(round(0xff302748,10));allTabsButton.setTextColor(0xffdec5ff);
        }
        allTabsButton.setContentDescription("Список открытых файлов: "
                + tabs.size() + " из " + MAX_TABS);
        scrollToActiveTab(selectedChip);
    }

    /** Update the selected dot without rebuilding the strip or losing scroll. */
    private void refreshActiveDirtyMarker() {
        if (released || activeTab == null || activeEditor == null) return;
        TextView label = tabTitles.get(activeTab);
        if (label == null) return;
        setTabTitle(activeTab, label, activeEditor.hasUnsavedChanges());
    }

    private void setTabTitle(Tab tab, TextView label, boolean dirty) {
        String visible = (tab==pinned?"▸ ":"")+(dirty ? "● " : "") + tab.file.getName();
        if (!visible.contentEquals(label.getText())) label.setText(visible);
        label.setContentDescription((dirty ? "Не сохранено: " : "Открыть: ")
                + relative(tab.file));
    }

    /** Keep the selected tab within the horizontal viewport after each switch. */
    private void scrollToActiveTab(final View selected) {
        if (selected == null) return;
        scrollingTabs.post(new Runnable() {
            @Override public void run() {
                if (released || selected.getParent() != tabRow) return;
                int width = scrollingTabs.getWidth();
                if (width <= 0) return;
                int current = scrollingTabs.getScrollX();
                int left = selected.getLeft() - dp(7);
                int right = selected.getRight() + dp(7);
                int target = current;
                if (left < current) target = left;
                else if (right > current + width) target = right - width;
                if (target != current) scrollingTabs.smoothScrollTo(Math.max(0, target), 0);
            }
        });
    }

    /** Fixed quick-access menu: choose among all 12 files, even off-screen. */
    private void showOpenTabsDialog() {
        if (released || tabs.isEmpty()) return;
        final ArrayList<Tab> snapshot = new ArrayList<Tab>(tabs);
        String[] choices = new String[snapshot.size()];
        for (int i = 0; i < snapshot.size(); i++) {
            Tab tab = snapshot.get(i);
            boolean dirty = tab == activeTab && activeEditor != null
                    ? activeEditor.hasUnsavedChanges() : tab.dirty;
            choices[i] = (tab == activeTab ? "▶ " : "  ")
                    + (dirty ? "● " : "") + relative(tab.file);
        }
        new AlertDialog.Builder(activity)
                .setTitle("Открытые вкладки · " + tabs.size() + "/" + MAX_TABS)
                .setItems(choices, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        if (which >= 0 && which < snapshot.size()
                                && tabs.contains(snapshot.get(which))) {
                            switchTo(snapshot.get(which), true);
                        }
                    }
                })
                .setNeutralButton("ОТКРЫТЬ ФАЙЛ +", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        showFilePicker(project);
                    }
                })
                .setNegativeButton("ЗАКРЫТЬ", null).show();
    }

    private void showFilePicker(File directory) {
        if (released) return;
        try {
            final File safeFolder = requireSafeDirectory(directory);
            File[] all = safeFolder.listFiles();
            if (all == null) throw new IOException("Не удалось прочитать папку.");
            Arrays.sort(all, new Comparator<File>() {
                @Override public int compare(File a, File b) {
                    if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
                    return a.getName().compareToIgnoreCase(b.getName());
                }
            });

            final ArrayList<File> choices = new ArrayList<File>();
            final ArrayList<String> labels = new ArrayList<String>();
            if (!safeFolder.equals(project)) {
                choices.add(safeFolder.getParentFile());
                labels.add("⬆ ..");
            }
            int count = 0;
            for (File item : all) {
                if (count >= 300) break;
                if (item.getName().startsWith(".")) continue;
                if (Files.isSymbolicLink(item.toPath())) continue;
                if (item.isDirectory()) {
                    if (isSkippedFolder(item.getName())) continue;
                    choices.add(item);
                    labels.add("📁 " + item.getName());
                    count++;
                } else if (item.isFile() && item.length() <= MAX_FILE_BYTES
                        && isTextFilename(item.getName())) {
                    choices.add(item);
                    labels.add("📄 " + item.getName());
                    count++;
                }
            }

            String relativeFolder = relative(safeFolder);
            String title = relativeFolder.length() == 0 ? project.getName()
                    : project.getName() + "/" + relativeFolder;
            new AlertDialog.Builder(activity)
                    .setTitle("Открыть вкладку · " + title)
                    .setItems(labels.toArray(new String[labels.size()]),
                            new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface dialog, int index) {
                            File picked = choices.get(index);
                            if (picked.isDirectory()) showFilePicker(picked);
                            else addFileTab(picked);
                        }
                    })
                    .setNegativeButton("ОТМЕНА", null)
                    .show();
        } catch (IOException error) {
            showError(error);
        }
    }

    private File requireSafeDirectory(File directory) throws IOException {
        Path base = project.toPath();
        Path wanted = directory.toPath().toAbsolutePath().normalize();
        if (!wanted.startsWith(base)) throw new IOException("Папка вне проекта.");
        Path part = wanted;
        while (part != null && part.startsWith(base)) {
            if (Files.isSymbolicLink(part)) throw new IOException("Символическая ссылка запрещена.");
            if (part.equals(base)) break;
            part = part.getParent();
        }
        File valid = directory.getCanonicalFile();
        if (!valid.toPath().startsWith(base) || !valid.isDirectory()) {
            throw new IOException("Папка недоступна.");
        }
        return valid;
    }

    private File requireSafeTextFile(File requested) throws IOException {
        Path base = project.toPath();
        Path wanted = requested.toPath().toAbsolutePath().normalize();
        if (!wanted.startsWith(base) || wanted.equals(base)) {
            throw new IOException("Файл находится вне проекта.");
        }
        Path part = wanted;
        while (part != null && part.startsWith(base)) {
            if (Files.isSymbolicLink(part)) throw new IOException("Символические ссылки запрещены.");
            if (part.equals(base)) break;
            part = part.getParent();
        }
        File valid = requested.getCanonicalFile();
        if (!valid.toPath().startsWith(base) || !valid.isFile()) {
            throw new IOException("Файл недоступен.");
        }
        if (valid.length() > MAX_FILE_BYTES) {
            throw new IOException("Файл больше 1 МБ.");
        }
        if (!isTextFilename(valid.getName())) {
            throw new IOException("Этот формат не открывается во вкладке.");
        }
        return valid;
    }

    private static boolean isSkippedFolder(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.equals("build") || lower.equals("node_modules")
                || lower.equals("libs") || lower.equals("captures");
    }

    private static boolean isTextFilename(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".cpp") || lower.endsWith(".hpp") || lower.endsWith(".h") || lower.endsWith(".c") || lower.endsWith(".gd") || lower.endsWith(".tscn") || lower.endsWith(".java") || lower.endsWith(".xml")
                || lower.endsWith(".txt") || lower.endsWith(".gradle")
                || lower.endsWith(".properties") || lower.endsWith(".json")
                || lower.endsWith(".md") || lower.endsWith(".kt") || lower.endsWith(".kts")
                || lower.endsWith(".html") || lower.endsWith(".css")
                || lower.endsWith(".js") || lower.endsWith(".yml")
                || lower.endsWith(".yaml");
    }

    private void remember(Tab t){
        activity.getSharedPreferences("studio",0).edit()
            .putString("file:"+project.getName(),relative(t.file))
            .putLong("open:"+project.getName(),System.currentTimeMillis()).apply();
    }

    private String relative(File file) {
        if (file.equals(project)) return "";
        return project.toPath().relativize(file.toPath()).toString();
    }

    private String fingerprint(File file) throws IOException {
        if (!file.isFile() || file.length() > MAX_FILE_BYTES) {
            throw new IOException("Файл недоступен для контрольной проверки.");
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            FileInputStream input = new FileInputStream(file);
            try {
                byte[] buffer = new byte[8192];
                int count;
                long total = 0;
                while ((count = input.read(buffer)) != -1) {
                    total += count;
                    if (total > MAX_FILE_BYTES) throw new IOException("Файл больше 1 МБ.");
                    digest.update(buffer, 0, count);
                }
            } finally {
                input.close();
            }
            byte[] hash = digest.digest();
            StringBuilder result = new StringBuilder(hash.length * 2);
            for (byte b : hash) result.append(String.format(Locale.ROOT, "%02x", b & 255));
            return result.toString();
        } catch (java.security.NoSuchAlgorithmException error) {
            throw new IOException("SHA-256 недоступен.", error);
        }
    }

    private void checkRecoveredDraftWarning(Tab selected) {
        if (!selected.dirty || selected.diskFingerprint == null
                || selected.diskFingerprint.length() == 0) return;
        try {
            if (!selected.diskFingerprint.equals(fingerprint(selected.file))) {
                new AlertDialog.Builder(activity)
                        .setTitle("Внимание: внешний файл изменился")
                        .setMessage("Черновик восстановлен, но файл «"
                                + selected.file.getName() + "» отличается от версии "
                                + "до поворота экрана. Прежде чем сохранять, проверьте код.")
                        .setPositiveButton("ПОНЯТНО", null).show();
            }
        } catch (Exception ignored) { }
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(radius));
        background.setStroke(dp(1), color == WHITE ? 0xFFDDD7E8 : PURPLE);
        return background;
    }

    private int dp(int value) {
        return (int) (value * activity.getResources()
                .getDisplayMetrics().density + 0.5f);
    }

    private void showError(Exception error) {
        new AlertDialog.Builder(activity)
                .setTitle("Вкладки редактора")
                .setMessage(error.getMessage() == null
                        ? error.toString() : error.getMessage())
                .setPositiveButton("OK", null)
                .show();
    }

    private void notice(String message) {
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
    }
}
