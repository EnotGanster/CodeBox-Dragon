package com.example.codeboxtest;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.SpannableStringBuilder;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.inputmethod.InputMethodManager;
import android.view.View;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * CodeBox Dragon: a compact, dependency-free Java/XML editor for phones.
 *
 * Construct this screen from MainActivity, call getView() to display it,
 * call requestClose() for Back and give it a Listener to return to Explorer.
 * The file is intentionally independent of the tablet workspace and build tools.
 *
 * Stage 18.5: supports soft-wrap for long lines, persistent font and wrap
 * preferences, compact bottom shortcuts and startup without automatic IME.
 * TXT/Java replacement, immediate safe save and MainActivity API are unchanged.
 */
public final class DragonMobileCodeEditor {
    public interface Listener {
        void onEditorClose();
    }

    static final int REQUEST_TXT=937, REQUEST_EXPORT=938;
    void receiveDocument(int code,Uri uri){
        if(released || uri==null)return;
        if(code==REQUEST_TXT)receiveSelectedTxt(uri);
        else if(code==REQUEST_EXPORT)receiveExportDestination(uri);
    }

    private static final int SUCCESS = 0xFF15834A;
    private static final int FAILURE = 0xFFD33D44;
    private static final int TEXT = 0xFF192D4B;
    private static final int MUTED = 0xFF728099;
    private static final int PURPLE = 0xFF8059B2;
    private static final int MAX_BYTES = 1024 * 1024;
    private static final int MAX_HIGHLIGHT = 160000;
    private static final int HISTORY_LIMIT = 32;
    private static final int HISTORY_CHAR_LIMIT = 1200000;

    private static final Pattern JAVA_KEYWORDS = Pattern.compile(
            "\\b(?:abstract|assert|boolean|break|byte|case|catch|char|class|const|continue|"
            + "default|do|double|else|enum|extends|final|finally|float|for|goto|if|"
            + "implements|import|instanceof|int|interface|long|native|new|package|private|"
            + "protected|public|return|short|static|strictfp|super|switch|synchronized|"
            + "this|throw|throws|transient|try|void|volatile|while|true|false|null)\\b");
    private static final Pattern JAVA_NUMBERS = Pattern.compile(
            "\\b(?:0[xX][0-9a-fA-F_]+|0[bB][01_]+|[0-9][0-9_]*(?:\\.[0-9_]+)?(?:[eE][+-]?[0-9_]+)?[fFdDlL]?)\\b");
    private static final Pattern JAVA_ANNOTATIONS = Pattern.compile("@[a-zA-Z_$][a-zA-Z_0-9$]*");
    private static final Pattern JAVA_STRINGS = Pattern.compile(
            "\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'");
    private static final Pattern JAVA_LINE_COMMENT = Pattern.compile("//[^\\r\\n]*");
    private static final Pattern JAVA_BLOCK_COMMENT = Pattern.compile("/\\*[\\s\\S]*?\\*/");
    private static final Pattern XML_TAGS = Pattern.compile("</?[A-Za-z_][A-Za-z_0-9:.\\-]*");
    private static final Pattern XML_ATTRIBUTES = Pattern.compile(
            "\\b[A-Za-z_:][A-Za-z_0-9:.\\-]*(?=\\s*=)");
    private static final Pattern XML_STRINGS = Pattern.compile("\"[^\"]*\"|'[^']*'");
    private static final Pattern XML_COMMENTS = Pattern.compile("<!--[\\s\\S]*?-->");

    private final Activity activity;
    private final File project;
    private final File file;
    private final Listener listener;
    private final SharedPreferences editorSettings;
    private final LinearLayout root;
    private final CodeEdit editor;
    private final TextView title;
    private final TextView status;
    private final TextView activityStatus;
    private volatile boolean released;
    private String activityKind = "ОТКРЫТ";
    private String activityAt = currentTime();
    private String savedAt = "";
    private String saveFailure = null;
    private String exportSnapshot;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayDeque<String> undos = new ArrayDeque<String>();
    private final ArrayDeque<String> redos = new ArrayDeque<String>();

    private String savedText;
    private String savedFingerprint;
    private boolean utf8Bom;
    private boolean internalChange;
    private boolean dirty;
    private int historyChars;
    private long lastHistoryMillis;
    private int pendingStart;
    private int pendingBefore;
    private int pendingCount;
    private int fontSp = 14;
    private boolean wrapLongLines = true;
    private String searchWord = "";

    private final Runnable highlightTask = new Runnable() {
        @Override public void run() { colorize(); }
    };

    public DragonMobileCodeEditor(Activity activity, File project, File file,
                                  Listener listener) throws IOException {
        if (activity == null || project == null || file == null || listener == null) {
            throw new IOException("Не указан экран, проект, файл или обработчик возврата.");
        }
        this.activity = activity;
        this.listener = listener;
        this.project = validateProject(project);
        this.file = validateFile(this.project, file);
        editorSettings = activity.getSharedPreferences("dragon_phone_editor_view", Context.MODE_PRIVATE);
        fontSp = Math.max(11, Math.min(22, editorSettings.getInt("font_sp", 14)));
        wrapLongLines = editorSettings.getBoolean("wrap_lines", true);
        byte[] initial = readSafe(this.file);
        utf8Bom = startsWithBom(initial);
        savedText = decodeUtf8(initial, utf8Bom);
        savedFingerprint = hash(initial);

        root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xffffffff);
        // Focus the screen rather than EditText: reading a file should not open IME.
        root.setFocusableInTouchMode(true);
        root.requestFocus();

        LinearLayout header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(9), dp(8), dp(9), dp(5));
        header.setVisibility(View.GONE);
        root.addView(header, new LinearLayout.LayoutParams(-1, -2));

        TextView back = makeButton("❮", false);
        header.addView(back, new LinearLayout.LayoutParams(dp(44), dp(45)));
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { requestClose(); }
        });

        title = new TextView(activity);
        title.setTextSize(17);
        title.setTextColor(TEXT);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        title.setPadding(dp(10), 0, dp(5), 0);
        title.setText(file.getName());
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));

        TextView menuButton = makeButton("⋮", false);
        menuButton.setTextSize(26);
        menuButton.setContentDescription("Действия с файлом");
        header.addView(menuButton, new LinearLayout.LayoutParams(dp(47), dp(45)));
        menuButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showActions(v); }
        });

        TextView pathLine = new TextView(activity);
        pathLine.setTextSize(11);
        pathLine.setTextColor(MUTED);
        pathLine.setSingleLine(true);
        pathLine.setEllipsize(android.text.TextUtils.TruncateAt.START);
        pathLine.setPadding(dp(14), 0, dp(12), dp(5));
        pathLine.setText(this.project.getName() + "/" + relativePath(this.project, this.file));
        pathLine.setVisibility(View.GONE);
        root.addView(pathLine, new LinearLayout.LayoutParams(-1, -2));

        editor = new CodeEdit(activity);
        editor.setTextSize(fontSp);
        editor.setTextColor(0xFF180F2F);
        editor.setSelectAllOnFocus(false);
        editor.setGravity(Gravity.TOP | Gravity.START);
        editor.setPadding(dp(46), dp(13), dp(8), dp(14));
        editor.setBackground(rounded(0xFFFFFFFF, 12));
        if(TabletStudio.night(activity)){
            int background=TabletStudio.mode(activity)==3?0xff000000:0xff101123;
            root.setBackgroundColor(background);editor.setBackgroundColor(background);
            editor.setTextColor(0xfff1edff);editor.setHighlightColor(0x99754bb1);
        }
        editor.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        editor.setSingleLine(false);
        // Soft wrap prevents long source lines from disappearing off the phone edge.
        // Users can switch back to horizontal swipe from the overflow menu.
        editor.setHorizontallyScrolling(!wrapLongLines);
        editor.setTypeface(Typeface.MONOSPACE);
        editor.setText(savedText);
        editor.setSelection(0);

        LinearLayout.LayoutParams editParams = new LinearLayout.LayoutParams(-1, 0, 1);
        editParams.leftMargin = dp(8);
        editParams.rightMargin = dp(8);
        root.addView(editor, editParams);

        status = new TextView(activity);
        status.setTextSize(11);
        status.setTextColor(TabletStudio.night(activity)?0xffc8bddf:MUTED);
        status.setPadding(dp(14), dp(8), dp(14), dp(10));
        if(isJava()||isKotlin())new DragonSuggest(editor,isKotlin(),root);
        root.addView(status, new LinearLayout.LayoutParams(-1, -2));

        activityStatus = new TextView(activity);
        activityStatus.setTextSize(12);
        activityStatus.setPadding(dp(13), dp(1), dp(13), dp(9));
        root.addView(activityStatus, new LinearLayout.LayoutParams(-1, -2));

        // Six compact shortcuts normally fit on a narrow (320dp) phone;
        // horizontal swipe remains available on exceptionally narrow displays.
        HorizontalScrollView toolScroller = new HorizontalScrollView(activity);
        toolScroller.setHorizontalScrollBarEnabled(false);
        LinearLayout tools = new LinearLayout(activity);
        tools.setPadding(dp(7), dp(3), dp(7), dp(7));
        tools.setGravity(Gravity.CENTER_VERTICAL);
        toolScroller.addView(tools, new HorizontalScrollView.LayoutParams(-2, -2));
        root.addView(toolScroller, new LinearLayout.LayoutParams(-1, -2));
        toolScroller.setVisibility(View.GONE);
        status.setVisibility(View.GONE);
        activityStatus.setVisibility(View.GONE);
        editor.setOnFocusChangeListener((v,focus)->{
            toolScroller.setVisibility(focus?View.VISIBLE:View.GONE);
            status.setVisibility(focus?View.VISIBLE:View.GONE);
            activityStatus.setVisibility(focus?View.VISIBLE:View.GONE);
        });
        int availableWidth = activity.getResources().getDisplayMetrics().widthPixels - dp(14);
        final int toolWidth = Math.max(dp(42), Math.min(dp(57),
                (availableWidth - dp(5) * 5) / 6));
        if(isJava()||isKotlin())addTool(tools,"Aa","Дополнить код",toolWidth,v->DragonSuggest.show(editor,isKotlin()));
        if(isJava())addTool(tools,"●","Точки наблюдения",toolWidth,v->DragonWatch.show(activity,editor,file));
        if(isXml())addTool(tools,"▦","Макет",toolWidth,v->DragonCanvas.open(activity,editor,project));
        addTool(tools, "↶", "Отменить", toolWidth, new View.OnClickListener() {
            @Override public void onClick(View v) { undo(); }
        });
        addTool(tools, "↷", "Повторить", toolWidth, new View.OnClickListener() {
            @Override public void onClick(View v) { redo(); }
        });
        addTool(tools, "{}", "Фигурные скобки", toolWidth, new View.OnClickListener() {
            @Override public void onClick(View v) { insertAtCaret("{}"); }
        });
        addTool(tools, "\"\"", "Кавычки", toolWidth, new View.OnClickListener() {
            @Override public void onClick(View v) { insertAtCaret("\"\""); }
        });
        addTool(tools, "()", "Круглые скобки", toolWidth, new View.OnClickListener() {
            @Override public void onClick(View v) { insertAtCaret("()"); }
        });
        addTool(tools, "⇥", "Отступ (4 пробела)", toolWidth, new View.OnClickListener() {
            @Override public void onClick(View v) { insertAtCaret("    "); }
        });
        editor.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                if (!internalChange) recordUndo(s.toString());
                pendingStart = start;
                pendingBefore = count;
                pendingCount = after;
            }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                pendingStart = start;
                pendingBefore = before;
                pendingCount = count;
            }
            @Override public void afterTextChanged(Editable e) {
                if (internalChange) return;
                smartInsert(e);
                dirty = !e.toString().equals(savedText);
                activityKind = "ИЗМЕНЁН";
                activityAt = currentTime();
                saveFailure = null;
                updateStatus();
                handler.removeCallbacks(highlightTask);
                handler.postDelayed(highlightTask, 180);
                handler.removeCallbacks(rescueTask);
                if(dirty)handler.postDelayed(rescueTask,1500);
            }
        });
        updateStatus();
        handler.post(highlightTask);
        // Keep focus on the root when the Activity attaches this view.
        // Tapping into the editor still opens the normal Android keyboard.
        root.requestFocus();
        root.post(new Runnable() {
            @Override public void run() {
                if (!released && root.hasFocus()) hideKeyboard();
            }
        });
    }

    private final Runnable rescueTask=new Runnable(){
        public void run(){
            if(!released&&dirty)DragonRescue.update(activity.getFilesDir(),project,file,editor.getText().toString());
        }
    };
    private void rescue(){
        try{
            String draft=DragonRescue.read(activity.getFilesDir(),project,file);
            new android.app.AlertDialog.Builder(activity).setTitle("Аварийный черновик")
                .setMessage(DragonFormat.compare(editor.getText().toString(),draft))
                .setPositiveButton("Открыть",(d,i)->editor.getText().replace(0,editor.length(),draft))
                .setNegativeButton("Отмена",null)
                .setNeutralButton("Удалить копию",(d,i)->DragonRescue.update(activity.getFilesDir(),project,file,null)).show();
        }catch(IOException ex){notifyShort(ex.getMessage());}
    }
    String baseFingerprint(){return savedFingerprint;}
    public View getView() { return root; }
    public File getFile() { return file; }
    public boolean hasUnsavedChanges() { return dirty; }
    public String getDraft() { return editor.getText().toString(); }
    public int getCaret() { return editor.getSelectionStart(); }

    /** Supply a draft restored by the Activity after a configuration change. */
    public void restoreDraft(String draft, int caret) {
        if (draft == null) return;
        internalChange = true;
        try {
            editor.setText(draft);
            editor.setSelection(Math.max(0, Math.min(caret, draft.length())));
            dirty = !draft.equals(savedText);
            undos.clear();
            redos.clear();
            historyChars = 0;
        } finally { internalChange = false; }
        if (dirty) {
            activityKind = "ИЗМЕНЁН";
            activityAt = currentTime();
        }
        updateStatus();
        handler.removeCallbacks(highlightTask);
        handler.post(highlightTask);
    }

    /** Call from the hosting Activity when system Back is pressed. */
    public void requestClose() {
        if (!dirty) {
            release();
            listener.onEditorClose();
            return;
        }
        new AlertDialog.Builder(activity)
                .setTitle("Несохранённые изменения")
                .setMessage("Файл «" + file.getName() + "» изменён. Сохранить перед выходом?")
                .setNegativeButton("ОСТАТЬСЯ", null)
                .setNeutralButton("БЕЗ СОХРАНЕНИЯ", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        release();
                        listener.onEditorClose();
                    }
                })
                .setPositiveButton("СОХРАНИТЬ", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        saveFile(true);
                    }
                }).show();
    }

    /** Cancels delayed syntax highlighting when this screen is closed. */
    public void release() {
        handler.removeCallbacks(rescueTask);
        released = true;
        handler.removeCallbacks(highlightTask);
    }

    private void recordUndo(String previous) {
        long now = SystemClock.uptimeMillis();
        if (undos.isEmpty() || now - lastHistoryMillis > 650) {
            undos.addLast(previous);
            historyChars += previous.length();
            while (undos.size() > HISTORY_LIMIT || historyChars > HISTORY_CHAR_LIMIT) {
                String discarded = undos.removeFirst();
                historyChars -= discarded.length();
            }
        }
        lastHistoryMillis = now;
        redos.clear();
    }

    private void undo() {
        if (undos.isEmpty()) { notifyShort("Нечего отменять"); return; }
        String previous = undos.removeLast();
        historyChars -= previous.length();
        redos.addLast(editor.getText().toString());
        replaceProgrammatically(previous);
    }

    private void redo() {
        if (redos.isEmpty()) { notifyShort("Нечего повторять"); return; }
        String next = redos.removeLast();
        String current = editor.getText().toString();
        undos.addLast(current);
        historyChars += current.length();
        replaceProgrammatically(next);
    }

    private void replaceProgrammatically(String text) {
        int selection = Math.max(0, editor.getSelectionStart());
        internalChange = true;
        try {
            editor.setText(text);
            editor.setSelection(Math.min(selection, text.length()));
        } finally { internalChange = false; }
        dirty = !text.equals(savedText);
        activityKind = "ИЗМЕНЁН";
        activityAt = currentTime();
        saveFailure = null;
        updateStatus();
        handler.removeCallbacks(highlightTask);
        handler.post(highlightTask);
    }

    private void smartInsert(Editable e) {
        if (pendingBefore != 0 || pendingCount != 1 || pendingStart < 0
                || pendingStart >= e.length() || e.length() > MAX_BYTES) return;
        int caret = editor.getSelectionStart();
        if (caret != pendingStart + 1) return;
        char added = e.charAt(pendingStart);
        String append = null;
        if (added == '\n') {
            int previousStart = e.toString().lastIndexOf('\n', Math.max(0, pendingStart - 1)) + 1;
            StringBuilder indent = new StringBuilder();
            for (int pos = previousStart; pos < pendingStart && indent.length() < 40; pos++) {
                char c = e.charAt(pos);
                if (c == ' ' || c == '\t') indent.append(c);
                else break;
            }
            int before = pendingStart - 1;
            while (before >= previousStart && Character.isWhitespace(e.charAt(before))) before--;
            if (before >= previousStart && e.charAt(before) == '{') indent.append("    ");
            append = indent.toString();
        } else if (caret == e.length() || Character.isWhitespace(e.charAt(caret))
                || ";,)]}".indexOf(e.charAt(caret)) >= 0) {
            if (added == '(') append = ")";
            else if (added == '[') append = "]";
            else if (added == '{') append = "}";
            else if (added == '"') append = "\"";
            else if (added == '\'') append = "'";
        }
        if (append == null || append.length() == 0) return;
        internalChange = true;
        try {
            e.insert(caret, append);
            editor.setSelection(caret);
        } finally { internalChange = false; }
    }

    private void insertAtCaret(String inserted) {
        int first = editor.getSelectionStart();
        int last = editor.getSelectionEnd();
        if (first < 0 || last < 0) return;
        int start = Math.min(first, last);
        int end = Math.max(first, last);
        editor.getText().replace(start, end, inserted);
        int newCaret = start + (inserted.equals("{}") || inserted.equals("()") ? 1 : inserted.length());
        editor.setSelection(Math.min(newCaret, editor.length()));
    }

    private void resizeFont(int change) {
        int next = Math.max(11, Math.min(22, fontSp + change));
        if (fontSp == next) {
            notifyShort(next == 11 ? "Минимальный размер шрифта" : "Максимальный размер шрифта");
            return;
        }
        fontSp = next;
        editor.setTextSize(fontSp);
        editorSettings.edit().putInt("font_sp", fontSp).apply();
        notifyShort("Размер шрифта: " + fontSp + " sp");
    }

    private void askFontSize() {
        new AlertDialog.Builder(activity)
                .setTitle("Размер шрифта")
                .setMessage("Сейчас: " + fontSp + " sp. Настройка сохраняется для всех файлов Dragon.")
                .setNegativeButton("A−", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { resizeFont(-1); }
                })
                .setNeutralButton("14 sp", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        resizeFont(14 - fontSp);
                    }
                })
                .setPositiveButton("A+", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { resizeFont(1); }
                }).show();
    }

    private void toggleWrapLongLines() {
        wrapLongLines = !wrapLongLines;
        int selection = Math.max(0, editor.getSelectionStart());
        editor.setHorizontallyScrolling(!wrapLongLines);
        editor.setSelection(Math.min(selection, editor.length()));
        editorSettings.edit().putBoolean("wrap_lines", wrapLongLines).apply();
        notifyShort(wrapLongLines ? "Перенос длинных строк включён"
                : "Горизонтальная прокрутка включена");
    }

    private void hideKeyboard() {
        InputMethodManager keyboard = (InputMethodManager)
                activity.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (keyboard != null) {
            keyboard.hideSoftInputFromWindow(root.getWindowToken(), 0);
        }
    }

    private void askFind() {
        final EditText query = new EditText(activity);
        query.setSingleLine(true);
        query.setText(searchWord);
        query.setHint("Что найти?");
        LinearLayout wrap = new LinearLayout(activity);
        wrap.setPadding(dp(18), 0, dp(18), 0);
        wrap.addView(query, new LinearLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(activity)
                .setTitle("Поиск в файле")
                .setView(wrap)
                .setNegativeButton("ОТМЕНА", null)
                .setPositiveButton("НАЙТИ", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        searchWord = query.getText().toString();
                        findNext();
                    }
                }).show();
    }

    private void findNext() {
        if (searchWord.isEmpty()) return;
        String entire = editor.getText().toString();
        int from = Math.max(0, editor.getSelectionEnd());
        int match = searchAt(entire, searchWord, from);
        if (match < 0) match = searchAt(entire, searchWord, 0);
        if (match < 0) {
            notifyShort("Совпадений не найдено");
        } else {
            editor.requestFocus();
            editor.setSelection(match, match + searchWord.length());
        }
    }

    private static int searchAt(String text, String needle, int from) {
        for (int i = Math.max(0, from); i + needle.length() <= text.length(); i++) {
            if (text.regionMatches(true, i, needle, 0, needle.length())) return i;
        }
        return -1;
    }

    private void askLine() {
        final EditText lineNumber = new EditText(activity);
        lineNumber.setSingleLine(true);
        lineNumber.setInputType(InputType.TYPE_CLASS_NUMBER);
        lineNumber.setHint("Номер строки");
        LinearLayout wrap = new LinearLayout(activity);
        wrap.setPadding(dp(18), 0, dp(18), 0);
        wrap.addView(lineNumber, new LinearLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(activity)
                .setTitle("Перейти к строке")
                .setView(wrap)
                .setNegativeButton("ОТМЕНА", null)
                .setPositiveButton("ПЕРЕЙТИ", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        try { goToLine(Integer.parseInt(lineNumber.getText().toString())); }
                        catch (NumberFormatException error) { notifyShort("Введите номер строки"); }
                    }
                }).show();
    }

    void goToLine(int line) {
        if (line < 1) { notifyShort("Номер строки должен быть положительным"); return; }
        Editable text = editor.getText();
        int current = 1;
        int position = 0;
        while (position < text.length() && current < line) {
            if (text.charAt(position) == '\n') current++;
            position++;
        }
        if (current != line) { notifyShort("Такой строки нет"); return; }
        editor.requestFocus();
        editor.setSelection(position);
    }

    /** Manual save from the overflow menu or exit dialog. */
    private void saveFile(final boolean closeAfterSave) {
        try {
            persistFile(false);
            notifyShort("Файл сохранён");
            if (closeAfterSave) {
                release();
                listener.onEditorClose();
            }
        } catch (ExternalChangeException conflict) {
            markSaveFailure(conflict);
            new AlertDialog.Builder(activity)
                    .setTitle("Файл изменён извне")
                    .setMessage("Версия «" + file.getName() + "» на диске отличается от открытой. "
                            + "Перезаписать внешние изменения? Это действие нельзя отменить.")
                    .setNegativeButton("ОТМЕНА", null)
                    .setPositiveButton("ПЕРЕЗАПИСАТЬ", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int which) {
                            try {
                                persistFile(true);
                                notifyShort("Файл сохранён");
                                if (closeAfterSave) {
                                    release();
                                    listener.onEditorClose();
                                }
                            } catch (IOException error) {
                                markSaveFailure(error);
                                showError(error);
                            }
                        }
                    }).show();
        } catch (Exception error) {
            markSaveFailure(error);
            showError(error);
        }
    }

    private static final class ExternalChangeException extends IOException {
        private static final long serialVersionUID = 1L;
        ExternalChangeException(String message) { super(message); }
    }

    /** Atomic commit with a SHA-256 conflict check; no confirmation for TXT replacement. */
    void persistFile(boolean allowExternalOverwrite) throws IOException {
        String value=editor.getText().toString();
        savedFingerprint=commitDraft(project,file,value,savedFingerprint,allowExternalOverwrite);
        handler.removeCallbacks(rescueTask);
        DragonRescue.update(activity.getFilesDir(),project,file,null);
        savedText=value;
        dirty=false;
        savedAt=currentTime();
        saveFailure=null;
        updateStatus();
    }

    static String commitDraft(File project,File file,String value,String savedFingerprint,
                              boolean allowExternalOverwrite) throws IOException {
        File valid = validateFile(project, file);
        byte[] original = readSafe(valid);
        if (!allowExternalOverwrite && !hash(original).equals(savedFingerprint)) {
            throw new ExternalChangeException("Файл на диске был изменён другой операцией. Автосохранение остановлено.");
        }
        byte[] encoded = encodeUtf8(value, startsWithBom(original));
        if (encoded.length > MAX_BYTES) throw new IOException("Файл больше 1 МБ — сохранение отменено.");
        if(!java.util.Arrays.equals(encoded,original))DragonStore.snapshot(project,file);
        Path temp = Files.createTempFile(file.getParentFile().toPath(), ".dragon-editor-", ".tmp");
        try {
            try (FileOutputStream out = new FileOutputStream(temp.toFile())) {
                out.write(encoded);
                out.getFD().sync();
            }
            validateFile(project, file);
            // Recheck just before the atomic replacement to reduce external-edit races.
            if (!allowExternalOverwrite &&
                    !hash(readSafe(file)).equals(savedFingerprint)) {
                throw new ExternalChangeException("Файл изменился на диске во время сохранения.");
            }
            try {
                Files.move(temp, file.toPath(), StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temp, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            return hash(encoded);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private void markSaveFailure(Exception error) {
        saveFailure = error.getMessage() == null ? "Ошибка сохранения" : error.getMessage();
        dirty = !editor.getText().toString().equals(savedText);
        updateStatus();
    }

    private void showError(Exception error) {
        new AlertDialog.Builder(activity)
                .setTitle("Ошибка редактора")
                .setMessage(error.getMessage() == null ? error.toString() : error.getMessage())
                .setPositiveButton("OK", null).show();
    }

    private void updateStatus() {
        if (status == null || activityStatus == null || editor == null) return;
        int position = Math.max(0, editor.getSelectionStart());
        Editable text = editor.getText();
        int row = 1;
        int column = 1;
        for (int i = 0; i < Math.min(position, text.length()); i++) {
            if (text.charAt(i) == '\n') { row++; column = 1; }
            else column++;
        }
        title.setText((dirty ? "● " : "") + file.getName());
        status.setText("Стр. " + row + " · Кол. " + column + "     UTF-8 · "
                + (isJava() ? "Java" : isKotlin() ? "Kotlin" : isXml() ? "XML" : "Текст"));
        String event = activityKind + " " + activityAt + "   ·   ";
        boolean ok = !dirty && saveFailure == null;
        String saveLabel = ok
                ? (savedAt.isEmpty() ? "СОХРАНЁН" : "СОХРАНЁН " + savedAt)
                : "НЕ СОХРАНЁН";
        SpannableStringBuilder line = new SpannableStringBuilder(event + saveLabel);
        line.setSpan(new ForegroundColorSpan(ok ? SUCCESS : FAILURE),
                event.length(), line.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        activityStatus.setText(line);
    }

    private void colorize() {
        Editable text = editor.getText();
        ForegroundColorSpan[] previous = text.getSpans(0, text.length(), ForegroundColorSpan.class);
        for (ForegroundColorSpan span : previous) text.removeSpan(span);
        if (text.length() > MAX_HIGHLIGHT) return;
        String source = text.toString();
        if (isJava()||isKotlin()) {
            if(isKotlin())spans(text,source,Pattern.compile("\\b(fun|val|var|override|when|in|object|companion|suspend|data|as|is|internal|sealed|by|lateinit|typealias|open)\\b"),0xFF8D04AF);
            spans(text, source, JAVA_KEYWORDS, 0xFF8D04AF);
            spans(text, source, JAVA_NUMBERS, 0xFF12739A);
            spans(text, source, JAVA_ANNOTATIONS, 0xFF026779);
            spans(text, source, JAVA_STRINGS, 0xFF198451);
            spans(text, source, JAVA_LINE_COMMENT, 0xFF8997A8);
            spans(text, source, JAVA_BLOCK_COMMENT, 0xFF8997A8);
        } else if (isXml()) {
            spans(text, source, XML_TAGS, 0xFF8D04AF);
            spans(text, source, XML_ATTRIBUTES, 0xFF1A6F9E);
            spans(text, source, XML_STRINGS, 0xFF198451);
            spans(text, source, XML_COMMENTS, 0xFF8997A8);
        }
    }

    private void spans(Editable toColor, String source, Pattern pattern, int color) {
        if(TabletStudio.night(activity)){
            switch(color){
                case 0xFF8D04AF:color=0xffdf90ff;break;
                case 0xFF198451:color=0xffa7ed86;break;
                case 0xFF026779:color=0xffffce77;break;
                case 0xFF8997A8:color=0xffa4acc9;break;
                default:color=0xff70e6ed;
            }
        }
        Matcher matcher = pattern.matcher(source);
        int count = 0;
        while (matcher.find() && count++ < 8000) {
            if (matcher.end() > matcher.start()) {
                toColor.setSpan(new ForegroundColorSpan(color), matcher.start(), matcher.end(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
    }

    void showActions(View anchor) {
        // Hide the keyboard to leave room for the overflow menu.
        root.requestFocus();
        hideKeyboard();
        final int width = Math.min(dp(282),
                activity.getResources().getDisplayMetrics().widthPixels - dp(18));
        final int screenHeight = activity.getResources().getDisplayMetrics().heightPixels;
        final int menuHeight = Math.min(dp(430), Math.max(dp(215), screenHeight - dp(170)));
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(7), dp(7), dp(7), dp(7));
        ScrollView scrollingMenu = new ScrollView(activity);
        scrollingMenu.setVerticalScrollBarEnabled(false);
        scrollingMenu.addView(content);
        scrollingMenu.setBackground(rounded(0xFFFFFFFF, 20));
        final PopupWindow popup = new PopupWindow(scrollingMenu, width, menuHeight, true);
        popup.setBackgroundDrawable(rounded(0xFFFFFFFF, 20));
        popup.setElevation(dp(10));
        popup.setOutsideTouchable(true);
        if(isXml())addMenuItem(content,"▦","Макет",popup,v->DragonCanvas.open(activity,editor,project));
        if(isJava()||isKotlin())addMenuItem(content,"Aa","Дополнить код",popup,v->DragonSuggest.show(editor,isKotlin()));
        if(isJava()||isKotlin()){
            addMenuItem(content,"{ }","Проверить скобки и выровнять",popup,v->formatCode());
            addMenuItem(content,"≡","Структура файла",popup,v->outline(false));
            addMenuItem(content,"+","Добавить импорт",popup,v->outline(true));
        }
        if(isJava())addMenuItem(content,"●","Точки наблюдения",popup,v->DragonWatch.show(activity,editor,file));
        addMenuItem(content,"↺","Аварийный черновик",popup,v->rescue());
        addMenuItem(content,"↶","Версии файла",popup,v->versions());
        addMenuItem(content,"⇄","Заменить все в файле",popup,v->DragonSearch.replaceHere(activity,editor));
        addMenuItem(content, "⌕", "Поиск", popup, new View.OnClickListener() {
            @Override public void onClick(View v) { askFind(); }
        });
        addMenuItem(content, "≡", "Строка", popup, new View.OnClickListener() {
            @Override public void onClick(View v) { askLine(); }
        });
        addMenuItem(content, "⇄", "Заменить из TXT / Java", popup, new View.OnClickListener() {
            @Override public void onClick(View v) { chooseTxtReplacement(); }
        });
        addMenuItem(content, "↓", "Сохранить TXT в Загрузки", popup, new View.OnClickListener() {
            @Override public void onClick(View v) { exportTextToDownloads(); }
        });
        addMenuItem(content, "▢", "Копировать всё", popup, new View.OnClickListener() {
            @Override public void onClick(View v) { copyWholeText(); }
        });
        addMenuItem(content, "▣", "СОХРАНИТЬ", popup, new View.OnClickListener() {
            @Override public void onClick(View v) { saveFile(false); }
        });
        addMenuItem(content, "A±", "Размер шрифта (" + fontSp + " sp)", popup,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { askFontSize(); }
                });
        addMenuItem(content, "↔", wrapLongLines ? "Перенос строк: ВКЛ" : "Перенос строк: ВЫКЛ",
                popup, new View.OnClickListener() {
                    @Override public void onClick(View v) { toggleWrapLongLines(); }
                });
        addMenuItem(content, "ⓘ", "Информация о файле", popup, new View.OnClickListener() {
            @Override public void onClick(View v) { showFileInfo(); }
        });
        popup.showAsDropDown(anchor, anchor.getWidth() - width, -dp(3));
    }

    private void formatCode(){
        String original=editor.getText().toString();
        try{
            String result=DragonFormat.indent(original);
            if(original.equals(result)){notifyShort("Скобки и отступы в порядке");return;}
            new android.app.AlertDialog.Builder(activity).setTitle("Выровнять отступы?")
                .setMessage(DragonFormat.compare(original,result)).setNegativeButton("Отмена",null)
                .setPositiveButton("Применить",(d,i)->{if(editor.getText().toString().equals(original))editor.getText().replace(0,editor.length(),result);}).show();
        }catch(DragonFormat.Issue error){
            goToLine(error.line);
            notifyShort(error.getMessage());
        }
    }

    private void outline(boolean imports){
        String code=editor.getText().toString();
        java.util.Map<String,Integer> map=imports?java.util.Collections.emptyMap():DragonOutline.lines(code);
        String[] entries=(imports?DragonOutline.candidates(code,isKotlin()):map.keySet()).toArray(new String[0]);
        if(entries.length==0){notifyShort(imports?"Нет подходящих импортов":"Объявлений не найдено");return;}
        new android.app.AlertDialog.Builder(activity).setTitle(imports?"Выберите импорт":"Перейти к объявлению")
            .setItems(entries,(d,i)->{
                if(!code.equals(editor.getText().toString()))return;
                if(imports){
                    int at=DragonOutline.insertion(code);
                    String nl=code.contains("\r\n")?"\r\n":"\n";
                    editor.getText().insert(at,(at>0?nl:"")+"import "+entries[i]+(isKotlin()?"":";")+nl);
                }else goToLine(map.get(entries[i]));
            }).setNegativeButton("Отмена",null).show();
    }

    private void versions(){
        try{
            DragonFileHistory h=new DragonFileHistory(project,new File(activity.getFilesDir(),"dragon-recovery/automatic"));
            String rel=relativePath(project,file);
            java.util.List<DragonFileHistory.Version> versions=h.listVersions(rel);
            String[] labels=new String[versions.size()];
            for(int i=0;i<labels.length;i++)labels[i]=android.text.format.DateFormat.format("dd.MM.yy HH:mm:ss",versions.get(i).timeMillis)+" · "+versions.get(i).sizeBytes+" Б";
            new android.app.AlertDialog.Builder(activity).setTitle(labels.length==0?"Нет предыдущих версий":"Версии файла").setItems(labels,(d,i)->{
                try{
                    byte[] data=h.readVersion(rel,versions.get(i).id);
                    String value=decodeUtf8(data,startsWithBom(data));
                    new android.app.AlertDialog.Builder(activity).setTitle("Заменить текст в редакторе?")
                        .setMessage(DragonFormat.compare(editor.getText().toString(),value))
                        .setNegativeButton("Отмена",null).setPositiveButton("Восстановить",(b,j)->editor.getText().replace(0,editor.length(),value)).show();
                }catch(Exception e){android.widget.Toast.makeText(activity,e.getMessage(),1).show();}
            }).setNegativeButton("Закрыть",null).show();
        }catch(Exception e){android.widget.Toast.makeText(activity,e.getMessage(),1).show();}
    }

    private void addMenuItem(LinearLayout parent, String symbol, String caption,
                             final PopupWindow popup, final View.OnClickListener click) {
        LinearLayout item = new LinearLayout(activity);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(8), dp(2), dp(6), dp(2));
        final boolean saveAccent = "СОХРАНИТЬ".equals(caption);
        TextView icon = new TextView(activity);
        icon.setText(symbol);
        icon.setTextSize(saveAccent ? 25 : 23);
        icon.setTextColor(saveAccent ? 0xFF198451 : PURPLE);
        icon.setGravity(Gravity.CENTER);
        item.addView(icon, new LinearLayout.LayoutParams(dp(35), dp(39)));
        TextView text = new TextView(activity);
        text.setText(caption);
        text.setTextColor(saveAccent ? 0xFF198451 : TEXT);
        text.setTextSize(saveAccent ? 18 : 14);
        if (saveAccent) text.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        text.setGravity(Gravity.CENTER_VERTICAL);
        text.setPadding(dp(7), 0, dp(1), 0);
        item.addView(text, new LinearLayout.LayoutParams(0, dp(39), 1));
        parent.addView(item, new LinearLayout.LayoutParams(-1, -2));
        item.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                popup.dismiss();
                click.onClick(v);
            }
        });
    }

    private void chooseTxtReplacement() {
        if (dirty) {
            new AlertDialog.Builder(activity)
                    .setTitle("Есть несохранённые изменения")
                    .setMessage("В редакторе есть ручные изменения, которые ещё не сохранены. "
                            + "Замена текста удалит их из текущего окна. Выбрать TXT или Java?")
                    .setNegativeButton("ОТМЕНА", null)
                    .setPositiveButton("ВЫБРАТЬ ФАЙЛ", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) { launchTxtPicker(); }
                    }).show();
        } else launchTxtPicker();
    }

    private void launchTxtPicker() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            // Java files often have a provider-specific MIME type (or application/octet-stream).
            // Accept the picker result by filename instead of trusting MIME classification.
            intent.setType("*/*");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivityForResult(intent, REQUEST_TXT);
        } catch (Exception error) { showError(error); }
    }

    private void receiveSelectedTxt(final Uri uri) {
        new Thread(new Runnable() {
            @Override public void run() {
                String value = null;
                Exception problem = null;
                try {
                    String displayName = externalDocumentName(uri);
                    if (displayName == null || displayName.trim().length() == 0) {
                        displayName = uri.getLastPathSegment();
                    }
                    if (!isSupportedReplacementName(displayName)) {
                        throw new IOException("Выберите файл .txt или .java (ZIP и другие форматы не подходят).");
                    }
                    byte[] bytes = readLimitedUri(uri);
                    boolean bom = startsWithBom(bytes);
                    value = decodeUtf8(bytes, bom);
                    if (encodeUtf8(value, utf8Bom).length > MAX_BYTES) {
                        throw new IOException("После замены размер файла превысит 1 МБ.");
                    }
                } catch (Exception e) { problem = e; }
                final String replacement = value;
                final Exception failure = problem;
                activity.runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (released || activity.isFinishing() || activity.isDestroyed()) return;
                        if (failure != null) { showError(failure); return; }
                        String old = editor.getText().toString();
                        if (!old.equals(replacement)) recordUndo(old);
                        replaceProgrammatically(replacement);
                        activityKind = "ЗАМЕНЁН";
                        activityAt = currentTime();
                        try {
                            persistFile(false);
                            notifyShort("Код из TXT / Java заменён и автоматически сохранён");
                        } catch (Exception error) {
                            markSaveFailure(error);
                            showError(error);
                        }
                    }
                });
            }
        }, "dragon-txt-read").start();
    }

    /** Only TXT and Java source files may replace the editor document. */
    private static boolean isSupportedReplacementName(String name) {
        if (name == null) return false;
        String normalized = name.trim().toLowerCase(Locale.ROOT);
        return normalized.endsWith(".gd") || normalized.endsWith(".tscn") || normalized.endsWith(".txt") || normalized.endsWith(".java");
    }

    private String externalDocumentName(Uri uri) {
        try (Cursor cursor = activity.getContentResolver().query(uri,
                new String[] { OpenableColumns.DISPLAY_NAME }, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (column >= 0) return cursor.getString(column);
            }
        } catch (Exception ignored) { }
        return null;
    }

    private byte[] readLimitedUri(Uri uri) throws IOException {
        try (InputStream input = activity.getContentResolver().openInputStream(uri)) {
            if (input == null) throw new IOException("Не удалось открыть выбранный TXT / Java файл.");
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int read;
            while ((read = input.read(chunk)) != -1) {
                if (read == 0) continue;
                if (buffer.size() + read > MAX_BYTES) {
                    throw new IOException("Файл больше 1 МБ. Замена отменена.");
                }
                buffer.write(chunk, 0, read);
            }
            byte[] bytes = buffer.toByteArray();
            for (byte b : bytes) if (b == 0) throw new IOException("Бинарный файл не поддерживается.");
            return bytes;
        }
    }

    private void copyWholeText() {
        ClipboardManager clipboard = (ClipboardManager)
                activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
        if (clipboard == null) { notifyShort("Буфер обмена недоступен"); return; }
        clipboard.setPrimaryClip(ClipData.newPlainText(file.getName(), editor.getText().toString()));
        notifyShort("Весь код скопирован");
    }

    private void showFileInfo() {
        String report = "Проект: " + project.getName()
                + "\nФайл: " + relativePath(project, file)
                + "\nРазмер на диске: " + file.length() + " байт"
                + "\nКодировка: UTF-8" + (utf8Bom ? " (BOM)" : "")
                + "\nСостояние: " + (dirty ? "Есть несохранённые изменения" : "Сохранено")
                + (savedAt.isEmpty() ? "" : "\nПоследнее сохранение в редакторе: " + savedAt);
        new AlertDialog.Builder(activity).setTitle("Информация о файле")
                .setMessage(report).setPositiveButton("OK", null).show();
    }

    private void exportTextToDownloads() {
        exportSnapshot = editor.getText().toString();
        String base = file.getName().replaceAll("[^A-Za-z0-9._-]", "_");
        final String displayName = base + "_" + new SimpleDateFormat(
                "yyyyMMdd_HHmmss_SSS", Locale.ROOT).format(new Date()) + ".txt";
        if (Build.VERSION.SDK_INT < 29) {
            try {
                Intent create = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                create.addCategory(Intent.CATEGORY_OPENABLE);
                create.setType("text/plain");
                create.putExtra(Intent.EXTRA_TITLE, displayName);
                activity.startActivityForResult(create, REQUEST_EXPORT);
            } catch (Exception error) { showError(error); }
            return;
        }
        final String content = exportSnapshot;
        new Thread(new Runnable() {
            @Override public void run() {
                Exception issue = null;
                Uri output = null;
                ContentResolver resolver = activity.getContentResolver();
                try {
                    byte[] data = encodeUtf8(content, false);
                    ContentValues metadata = new ContentValues();
                    metadata.put(MediaStore.Downloads.DISPLAY_NAME, displayName);
                    metadata.put(MediaStore.Downloads.MIME_TYPE, "text/plain");
                    metadata.put(MediaStore.Downloads.RELATIVE_PATH,
                            Environment.DIRECTORY_DOWNLOADS + "/CodeBoxDragon");
                    metadata.put(MediaStore.Downloads.IS_PENDING, 1);
                    output = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, metadata);
                    if (output == null) throw new IOException("Не удалось создать TXT в Загрузках.");
                    try (OutputStream out = resolver.openOutputStream(output, "w")) {
                        if (out == null) throw new IOException("Не удалось открыть TXT для записи.");
                        out.write(data);
                        out.flush();
                    }
                    ContentValues published = new ContentValues();
                    published.put(MediaStore.Downloads.IS_PENDING, 0);
                    if (resolver.update(output, published, null, null) < 1) {
                        throw new IOException("Не удалось завершить сохранение TXT.");
                    }
                } catch (Exception e) {
                    issue = e;
                    if (output != null) {
                        try { resolver.delete(output, null, null); } catch (Exception ignored) { }
                    }
                }
                final Exception failed = issue;
                activity.runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (released || activity.isFinishing() || activity.isDestroyed()) return;
                        if (failed == null) notifyShort("TXT сохранён в Загрузки/CodeBoxDragon");
                        else showError(failed);
                    }
                });
            }
        }, "dragon-txt-export").start();
    }

    private void receiveExportDestination(Uri uri) {
        final String text = exportSnapshot == null ? editor.getText().toString() : exportSnapshot;
        try (OutputStream out = activity.getContentResolver().openOutputStream(uri, "w")) {
            if (out == null) throw new IOException("Не удалось открыть файл для сохранения.");
            out.write(encodeUtf8(text, false));
            out.flush();
            notifyShort("Текстовый файл сохранён");
        } catch (IOException error) { showError(error); }
    }

    private static String currentTime() {
        return new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date());
    }

    private boolean isKotlin(){return file.getName().endsWith(".kt")||file.getName().endsWith(".kts");}
    private boolean isJava() { return file.getName().toLowerCase(Locale.ROOT).endsWith(".java"); }
    private boolean isXml() { return file.getName().toLowerCase(Locale.ROOT).endsWith(".xml"); }

    private static File validateProject(File project) throws IOException {
        if (Files.isSymbolicLink(project.toPath())) throw new IOException("Ссылка вместо проекта запрещена.");
        File root = project.getCanonicalFile();
        if (!root.isDirectory()) throw new IOException("Проект не является папкой.");
        if (Files.isSymbolicLink(root.toPath())) throw new IOException("Ссылка вместо проекта запрещена.");
        return root;
    }

    static File validateFile(File project, File file) throws IOException {
        Path projectPath = project.toPath();
        Path requested = file.toPath().toAbsolutePath().normalize();
        if (!requested.startsWith(projectPath) || requested.equals(projectPath)) {
            throw new IOException("Файл находится вне проекта.");
        }
        Path part = requested;
        while (part != null && part.startsWith(projectPath)) {
            if (Files.isSymbolicLink(part)) {
                throw new IOException("Символическая ссылка в пути к файлу.");
            }
            if (part.equals(projectPath)) break;
            part = part.getParent();
        }
        File target = file.getCanonicalFile();
        if (!target.toPath().startsWith(projectPath) || target.equals(project)) {
            throw new IOException("Файл находится вне проекта.");
        }
        if (!target.isFile()) throw new IOException("Файл не существует или не является обычным файлом.");
        return target;
    }

    static byte[] readSafe(File file) throws IOException {
        if (file.length() > MAX_BYTES) throw new IOException("Размер файла больше 1 МБ.");
        byte[] data = Files.readAllBytes(file.toPath());
        if (data.length > MAX_BYTES) throw new IOException("Размер файла больше 1 МБ.");
        for (byte b : data) if (b == 0) throw new IOException("Бинарный файл нельзя открыть как текст.");
        return data;
    }

    static boolean startsWithBom(byte[] data) {
        return data.length >= 3 && (data[0] & 255) == 239
                && (data[1] & 255) == 187 && (data[2] & 255) == 191;
    }

    static String decodeUtf8(byte[] data, boolean hasBom) throws IOException {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(data, hasBom ? 3 : 0, data.length - (hasBom ? 3 : 0)))
                    .toString();
        } catch (CharacterCodingException error) {
            throw new IOException("Файл содержит неверную кодировку UTF-8.", error);
        }
    }

    private static byte[] encodeUtf8(String text, boolean bom) throws IOException {
        try {
            ByteBuffer buffer = StandardCharsets.UTF_8.newEncoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .encode(java.nio.CharBuffer.wrap(text));
            byte[] result = new byte[buffer.remaining() + (bom ? 3 : 0)];
            int offset = 0;
            if (bom) {
                result[0] = (byte) 0xEF;
                result[1] = (byte) 0xBB;
                result[2] = (byte) 0xBF;
                offset = 3;
            }
            buffer.get(result, offset, buffer.remaining());
            return result;
        } catch (CharacterCodingException error) {
            throw new IOException("В тексте есть символы, которые нельзя сохранить в UTF-8.", error);
        }
    }

    static String hash(byte[] content) throws IOException {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(content);
            StringBuilder result = new StringBuilder();
            for (byte part : hash) result.append(String.format(Locale.ROOT, "%02x", part & 255));
            return result.toString();
        } catch (NoSuchAlgorithmException error) { throw new IOException(error); }
    }

    private static String relativePath(File project, File file) {
        return project.toPath().relativize(file.toPath()).toString();
    }

    private TextView makeButton(String caption, boolean accent) {
        TextView button = new TextView(activity);
        button.setText(caption);
        button.setTextColor(accent ? 0xFFFFFFFF : TEXT);
        button.setTextSize(16);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setGravity(Gravity.CENTER);
        button.setBackground(rounded(accent ? PURPLE : 0xFFFFFFFF, 14));
        button.setElevation(dp(2));
        return button;
    }

    private void addTool(LinearLayout tools, String caption, String description,
                         int buttonWidth, View.OnClickListener click) {
        TextView action = makeButton(caption, false);
        action.setTextSize(17);
        action.setContentDescription(description);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(buttonWidth, dp(42));
        params.rightMargin = dp(5);
        tools.addView(action, params);
        action.setOnClickListener(click);
    }

    private GradientDrawable rounded(int fill, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(radiusDp));
        drawable.setStroke(dp(1), fill == 0xFFFFFFFF ? 0xFFDDD7E8 : PURPLE);
        return drawable;
    }

    private int dp(float value) {
        return (int) (value * activity.getResources().getDisplayMetrics().density + 0.5f);
    }

    private void notifyShort(String message) {
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
    }

    private final class CodeEdit extends EditText {
        CodeEdit(Activity activity) { super(activity); }
        final android.graphics.Paint gutter = new android.graphics.Paint(1);
        @Override protected void onDraw(android.graphics.Canvas canvas){
            super.onDraw(canvas);
            android.text.Layout layout=getLayout();
            if(layout==null)return;
            gutter.setColor(TabletStudio.night(activity)?0xffada5c9:0xff736b83);
            gutter.setTextAlign(android.graphics.Paint.Align.RIGHT);
            gutter.setTextSize(getTextSize()*.78f);
            int first=layout.getLineForVertical(Math.max(0,getScrollY()-getTotalPaddingTop()));
            int end=layout.getLineForVertical(getScrollY()+getHeight());
            int lineNo=first+1;
            if(wrapLongLines){
                lineNo=1;
                for(int j=1;j<=first;j++)if(getText().charAt(layout.getLineStart(j)-1)=='\n')lineNo++;
            }
            for(int i=first;i<=end;i++){
                int off=layout.getLineStart(i);
                if(off>0&&getText().charAt(off-1)!='\n')continue;
                canvas.drawText(String.valueOf(lineNo++),getScrollX()+dp(37),getTotalPaddingTop()+layout.getLineBaseline(i),gutter);
            }
        }
        @Override protected void onSelectionChanged(int start, int end) {
            super.onSelectionChanged(start, end);
            if (status != null) updateStatus();
        }
    }
}
