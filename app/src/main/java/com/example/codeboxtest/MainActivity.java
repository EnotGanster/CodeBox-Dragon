package com.example.codeboxtest;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.DialogInterface;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ScrollView;
import android.widget.TextView;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.CheckBox;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Navigation coordinator for Codibox Dragon. */
public class MainActivity extends Activity
        implements HomeScreen.Listener, ProjectsScreen.Listener,
        ProjectExplorerScreen.Listener, ProjectExplorerScreen.ProjectActionsListener,
        BuildToolsScreen.Listener, ProjectLibraryScreen.Listener,
        ProjectLibraryCoordinator.Listener, DragonSettingsScreen.Listener,
        DragonMobileCodeEditor.Listener {
    private static final int PICK_ZIP = 702;
    private static final int PICK_ANDROID_JAR = 703;
    private static final int PICK_TOOLCHAIN_ZIP = 704;
    private ProjectManager manager;
    private ZipImportManager zipImportManager;
    private ProjectLibraryManager libraryManager;
    // Physical project transfers are separate from library snapshots/templates.
    private ProjectLibraryMoveManager libraryMoveManager;
    private ProjectLibraryCoordinator libraryCoordinator;
    private ProjectLibraryScreen libraryScreen;
    private boolean showingLibrary;
    private String libraryReturnProjectName;
    private String libraryReturnPath;
    DragonStudio studio;
    DragonBuildWindow currentBuild;
    void importFromEditor(File f){onEditorClose();pickZip(f);}
    private ProjectExplorerScreen explorerScreen;
    private BuildToolsScreen buildToolsScreen;
    private DragonSettingsScreen settingsScreen;
    private boolean showingSettings;
    private boolean showingBuildTools;
    private String explorerProjectName;
    private boolean showingProjects;
    private String zipProjectName;
    // Stage 18.2: isolated phone editor. The build engine and tablet editor are untouched.
    private DragonPhoneTabWorkspace mobileEditor;
    private String editorReturnPath;
    private String editorDraftCacheName;


    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ((DragonApplication)getApplication()).startUi();
        studio=new DragonStudio(this);
        if(DragonApplication.launch!=null&&DragonApplication.launch.isSafeMode()){
            manager=new ProjectManager(this);
            DragonCenter.safe(this,DragonApplication.launch);
            return;
        }
        getWindow().getDecorView().post(()->((DragonApplication)getApplication()).frameReady());
        if(state!=null)studio.pending=state.getString("studio_file");
        manager = new ProjectManager(this);
        zipImportManager = new ZipImportManager(this);
        libraryManager = new ProjectLibraryManager(this);
        libraryMoveManager = new ProjectLibraryMoveManager(this, manager);
        libraryCoordinator = new ProjectLibraryCoordinator(this, manager, libraryManager, this);
        if (state != null) {
            showingProjects = state.getBoolean("showing_projects", false);
            showingBuildTools = state.getBoolean("showing_build_tools", false);
            showingLibrary = state.getBoolean("showing_library", false);
            showingSettings = state.getBoolean("showing_settings", false);
            libraryReturnProjectName = state.getString("library_return_project");
            libraryReturnPath = state.getString("library_return_path");
            zipProjectName = state.getString("zip_project_name");
            explorerProjectName = state.getString("explorer_project_name");
        }
        if (explorerProjectName != null) {
            try {
                File restored = manager.findProject(explorerProjectName);
                if (showingBuildTools) showBuildTools(restored);
                else if (state != null && state.getString("mobile_editor_file") != null) {
                    String relative = state.getString("mobile_editor_file");
                    String returnPath = state.getString("mobile_editor_return_path");
                    String draft = state.getString("mobile_editor_draft");
                    editorDraftCacheName = state.getString("mobile_editor_draft_cache");
                    if (draft == null && editorDraftCacheName != null) {
                        draft = loadEditorDraft(editorDraftCacheName);
                    }
                    openMobileEditor(restored, new File(restored, relative), returnPath,
                            draft, state.getInt("mobile_editor_caret", 0));
                } else {
                    showExplorer(restored);
                    if (state != null && explorerScreen != null) {
                        explorerScreen.restoreRelativePath(state.getString("explorer_relative_path"));
                    }
                }
            }
            catch (Exception e) { explorerProjectName = null; showProjects(); }
        } else if (showingSettings) showSettings();
        else if (showingLibrary) showLibrary();
        else if (showingProjects) showProjects();
        else homePage(state==null?0:state.getInt("dashboard",0));
        if(state==null && android.content.Intent.ACTION_SEND.equals(getIntent().getAction())) {
            Object stream=getIntent().getParcelableExtra(android.content.Intent.EXTRA_STREAM);
            if(stream instanceof Uri && "content".equals(((Uri)stream).getScheme()) && checkCallingOrSelfUriPermission((Uri)stream,1)==0)
                SharedUpdate.receive(this,(Uri)stream);
        }else if(state==null)getWindow().getDecorView().post(()->DragonBuildWindow.offerResume(this));
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        if(DragonApplication.launch!=null&&DragonApplication.launch.isSafeMode()){super.onSaveInstanceState(state);return;}
        state.putInt("dashboard",dashboard);
        state.putBoolean("showing_projects", showingProjects);
        state.putBoolean("showing_build_tools", showingBuildTools);
        state.putBoolean("showing_library", showingLibrary);
        state.putBoolean("showing_settings", showingSettings);
        state.putString("library_return_project", libraryReturnProjectName);
        state.putString("library_return_path", libraryReturnPath);
        if (explorerScreen != null) state.putString("explorer_relative_path", explorerScreen.getRelativePath());
        state.putString("zip_project_name", zipProjectName);
        state.putString("explorer_project_name", explorerProjectName);
        if (mobileEditor != null) {
            try {
                File project = manager.findProject(explorerProjectName);
                String parent = project.getCanonicalPath() + File.separator;
                String filePath = mobileEditor.getFile().getCanonicalPath();
                if (filePath.startsWith(parent)) {
                    state.putString("mobile_editor_file", filePath.substring(parent.length()));
                    state.putString("mobile_editor_return_path", editorReturnPath);
                    state.putInt("mobile_editor_caret", mobileEditor.getCaret());
                    saveEditorDraft(state);
                }
            } catch (Exception error) {
                // Never modify the user's project while preserving Activity state.
            }
        }
        state.putString("studio_file",studio.pending);
        super.onSaveInstanceState(state);
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private int dashboard;
    private void showHome(){homePage(0);}
    boolean editorVisible(){return mobileEditor!=null;}
    void doctorLine(File p,File f,int line){
        try{if(mobileEditor==null)openMobileEditor(p,f,"",null,0);mobileEditor.jumpTo(f,line);}catch(Exception e){studio.error(e);}
    }
    void resumeSource(File project, File file){
        try{openMobileEditor(project,file,"",null,0);}
        catch(Exception e){showError("Не удалось открыть файл",e);}
    }
    boolean dashboardVisible(){
        return dashboard==0&&!showingSettings&&!showingLibrary&&!showingProjects&&!showingBuildTools&&mobileEditor==null;
    }
    void homePage(int page) {
        dashboard=page;
        showingSettings = false;
        settingsScreen = null;
        showingProjects = false;
        showingLibrary = false;
        libraryScreen = null;
        explorerProjectName = null;
        explorerScreen = null;
        buildToolsScreen = null;
        showingBuildTools = false;
        setContentView(studio.home(manager,page));
    }

    private void showProjects() { homePage(1); }

    private void showLibrary() {
        showingSettings = false;
        settingsScreen = null;
        if (explorerScreen != null) {
            libraryReturnProjectName = explorerProjectName;
            libraryReturnPath = explorerScreen.getRelativePath();
        } else if (!showingLibrary) {
            libraryReturnProjectName = null;
            libraryReturnPath = null;
        }
        showingLibrary = true;
        showingProjects = false;
        showingBuildTools = false;
        explorerProjectName = null;
        explorerScreen = null;
        buildToolsScreen = null;
        libraryScreen = new ProjectLibraryScreen(this, libraryManager, this);
        // One compact shelf entry is added above the existing library screen.
        // The existing snapshots/templates UI remains unchanged below it.
        LinearLayout libraryPage = new LinearLayout(this);
        libraryPage.setOrientation(LinearLayout.VERTICAL);
        libraryPage.setBackgroundColor(0xFFF4F6FA);
        TextView shelfEntry = new TextView(this);
        shelfEntry.setTextSize(16);
        shelfEntry.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        shelfEntry.setTextColor(0xFF7041A2);
        shelfEntry.setGravity(Gravity.CENTER_VERTICAL);
        shelfEntry.setPadding(dp(17), dp(12), dp(14), dp(12));
        int shelfCount = 0;
        try { shelfCount = libraryMoveManager.countStoredProjects(); }
        catch (IOException error) {
            shelfEntry.setContentDescription("Ошибка чтения перемещённых проектов: "
                    + error.getMessage());
        }
        shelfEntry.setText("📦  Перемещённые проекты: " + shelfCount + "   ›");
        GradientDrawable shelfBackground = new GradientDrawable();
        shelfBackground.setColor(0xFFF0E8FA);
        shelfBackground.setCornerRadius(dp(16));
        shelfBackground.setStroke(dp(1), 0xFFE0D3F2);
        shelfEntry.setBackground(shelfBackground);
        LinearLayout.LayoutParams shelfParams = new LinearLayout.LayoutParams(-1, dp(53));
        shelfParams.setMargins(dp(14), dp(10), dp(14), dp(3));
        libraryPage.addView(shelfEntry, shelfParams);
        shelfEntry.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) { showMovedProjects(); }
        });
        libraryPage.addView(libraryScreen.getView(),
                new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(libraryPage);
    }

    private void refreshProjects() {
        if (showingProjects) showProjects();
        else showHome();
    }

    @Override public void onProjects() { showProjects(); }
    @Override public void onBack() { showHome(); }
    @Override public void onCreateProject() { askCreateProject(); }
    @Override public void onOpenProject(File project) { openProject(project); }
    @Override public void onDeleteProject(File project) { askDeleteProject(project); }
    @Override public void onImportZip(File project) { pickZip(project); }
    @Override public void onSendProjectToLibrary(final File project) {
        if (project == null) return;
        new AlertDialog.Builder(this)
                .setTitle("Переместить проект в библиотеку?")
                .setMessage("Проект «" + project.getName() + "» будет перенесён "
                        + "в библиотеку и исчезнет из раздела «Мои проекты». "
                        + "Все файлы сохранятся; проект можно будет вернуть обратно."
                        + "\n\nЕсли нужна отдельная резервная копия без переноса, "
                        + "выберите «Сохранить копию».")
                .setNegativeButton("ОТМЕНА", null)
                .setNeutralButton("СОХРАНИТЬ КОПИЮ", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        // This is the original snapshot action, intentionally unchanged.
                        libraryCoordinator.save(project);
                    }
                })
                .setPositiveButton("ПЕРЕМЕСТИТЬ", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        try {
                            libraryMoveManager.moveToLibrary(project);
                            showHome();
                            Toast.makeText(MainActivity.this,
                                    "Проект «" + project.getName() + "» перемещён в библиотеку",
                                    Toast.LENGTH_LONG).show();
                        } catch (Exception error) {
                            showError("Перемещение в библиотеку не выполнено", error);
                        }
                    }
                }).show();
    }

    /** Opens the real moved-project shelf, distinct from snapshot templates. */
    private void showMovedProjects() {
        final File[] stored;
        try { stored = libraryMoveManager.listStoredProjects(); }
        catch (Exception error) {
            showError("Не удалось открыть перемещённые проекты", error);
            return;
        }
        if (stored.length == 0) {
            new AlertDialog.Builder(this)
                    .setTitle("Перемещённые проекты")
                    .setMessage("Здесь пока нет перемещённых проектов.\n\n"
                            + "Откройте «Мои проекты», нажмите ⋮ и выберите "
                            + "«Отправить в библиотеку проектов» → «ПЕРЕМЕСТИТЬ». "
                            + "Обычные копии и шаблоны остаются в своих вкладках библиотеки.")
                    .setPositiveButton("ПОНЯТНО", null).show();
            return;
        }
        ScrollView scroll = new ScrollView(this);
        LinearLayout items = new LinearLayout(this);
        items.setOrientation(LinearLayout.VERTICAL);
        items.setPadding(dp(16), dp(10), dp(16), dp(5));
        scroll.addView(items);
        final AlertDialog[] holder = new AlertDialog[1];
        for (final File storedProject : stored) {
            TextView projectRow = new TextView(this);
            projectRow.setText("📁  " + storedProject.getName() + "     ↩");
            projectRow.setTextColor(0xFF172B4D);
            projectRow.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            projectRow.setTextSize(16);
            projectRow.setGravity(Gravity.CENTER_VERTICAL);
            projectRow.setPadding(dp(13), dp(10), dp(13), dp(10));
            GradientDrawable itemBackground = new GradientDrawable();
            itemBackground.setColor(0xFFF3ECFB);
            itemBackground.setCornerRadius(dp(14));
            projectRow.setBackground(itemBackground);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(53));
            params.bottomMargin = dp(9);
            items.addView(projectRow, params);
            projectRow.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View view) {
                    if (holder[0] != null) holder[0].dismiss();
                    confirmReturnMovedProject(storedProject.getName());
                }
            });
        }
        holder[0] = new AlertDialog.Builder(this)
                .setTitle("Перемещённые проекты (" + stored.length + ")")
                .setMessage("Нажмите на проект, чтобы вернуть его в рабочую область.")
                .setView(scroll)
                .setNegativeButton("ЗАКРЫТЬ", null).create();
        holder[0].show();
    }

    private void confirmReturnMovedProject(final String storedName) {
        new AlertDialog.Builder(this)
                .setTitle("Вернуть проект в «Мои проекты»?")
                .setMessage("Проект «" + storedName + "» исчезнет с полки библиотеки "
                        + "и снова станет доступен для редактирования и сборки.")
                .setNegativeButton("ОТМЕНА", null)
                .setPositiveButton("ВЕРНУТЬ", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        try {
                            libraryMoveManager.moveToProjects(storedName);
                            showProjects();
                            Toast.makeText(MainActivity.this,
                                    "Проект «" + storedName + "» возвращён в рабочую область",
                                    Toast.LENGTH_LONG).show();
                        } catch (IOException error) {
                            // Never merge projects or overwrite files on a name conflict.
                            if (error.getMessage() != null
                                    && error.getMessage().contains("уже существует")) {
                                offerRestoreWithNewName(storedName);
                            } else {
                                showError("Не удалось вернуть проект", error);
                            }
                        }
                    }
                }).show();
    }

    private void offerRestoreWithNewName(final String storedName) {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(storedName + "_2");
        input.setSelectAllOnFocus(true);
        input.setPadding(dp(22), dp(14), dp(22), dp(14));
        new AlertDialog.Builder(this)
                .setTitle("Проект с таким именем уже существует")
                .setMessage("Введите другое имя для возвращаемого проекта. "
                        + "Существующие проекты перезаписаны не будут.")
                .setView(input)
                .setNegativeButton("ОТМЕНА", null)
                .setPositiveButton("ВЕРНУТЬ", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        try {
                            File restored = libraryMoveManager.moveToProjectsAs(
                                    storedName, input.getText().toString().trim());
                            showProjects();
                            Toast.makeText(MainActivity.this,
                                    "Проект возвращён под именем «" + restored.getName() + "»",
                                    Toast.LENGTH_LONG).show();
                        } catch (Exception error) {
                            showError("Не удалось вернуть проект", error);
                        }
                    }
                }).show();
    }
    @Override public void onLibrary() { showLibrary(); }
    @Override public void onExplorerOpenLibrary() { showLibrary(); }
    @Override public void onLibraryBack() {
        if (libraryReturnProjectName != null) {
            try {
                File returnProject = manager.findProject(libraryReturnProjectName);
                showExplorer(returnProject);
                if (libraryReturnPath != null) explorerScreen.restoreRelativePath(libraryReturnPath);
                return;
            } catch (Exception ignored) { }
        }
        showHome();
    }
    @Override public void onLibraryRestore(String id) { libraryCoordinator.restore(id); }
    @Override public void onLibraryDelete(String id) { libraryCoordinator.delete(id); }
    @Override public void onLibraryCreateTemplate(String id) { libraryCoordinator.createTemplate(id); }
    @Override public void onLibraryActionComplete(File openedProject, boolean refreshLibrary) {
        if (openedProject != null) openProject(openedProject);
        else if (refreshLibrary && libraryScreen != null) libraryScreen.refresh();
        else showHome();
    }
    @Override public void onBuild() { showProjects(); }
    @Override public void onEditor() {
        showProjects();
        Toast.makeText(this, "Откройте проект и выберите файл Java/XML", Toast.LENGTH_LONG).show();
    }
    @Override public void onSettings() { showSettings(); }

    private void showSettings() {
        showingSettings = true;
        showingLibrary = false;
        showingProjects = false;
        showingBuildTools = false;
        libraryScreen = null;
        explorerScreen = null;
        buildToolsScreen = null;
        explorerProjectName = null;
        settingsScreen = new DragonSettingsScreen(this, this);
        setContentView(settingsScreen.getView());
    }

    @Override public void onSettingsBack() { showHome(); }
    @Override public void onSettingsChooseAndroidJar() {
        chooseSettingsTool(PICK_ANDROID_JAR);
    }
    @Override public void onSettingsChooseToolchainZip() {
        chooseSettingsTool(PICK_TOOLCHAIN_ZIP);
    }

    private void chooseSettingsTool(int requestCode) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(requestCode == PICK_TOOLCHAIN_ZIP ? "application/zip" : "*/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivityForResult(intent, requestCode); }
        catch (Exception error) { showError("Ошибка выбора инструмента", error); }
    }

    @Override public void onBackPressed() {
        if (mobileEditor != null) {
            mobileEditor.requestClose();
        } else if (settingsScreen != null) {
            if(!settingsScreen.navigateBack()) onSettingsBack();
        } else if (buildToolsScreen != null) {
            onBuildToolsBack();
        } else if (explorerScreen != null) {
            if (!explorerScreen.goUp()) showProjects();
        } else if (libraryScreen != null) onLibraryBack();
        else if (showingProjects||dashboard!=0) showHome();
        else super.onBackPressed();
    }

    private void pickZip(File project) {
        try {
            manager.findProject(project.getName());
            zipProjectName = project.getName();
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.setType("application/zip");
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(intent, PICK_ZIP);
        } catch (Exception e) { showError("Ошибка выбора ZIP", e); }
    }

    int backgroundGeneration;
    Runnable cancelPilotRequest;
    @Override protected void onStop(){
        backgroundGeneration++;
        Runnable cancel=cancelPilotRequest;
        cancelPilotRequest=null;
        if(cancel!=null)cancel.run();
        super.onStop();
    }
    DragonAI speechTarget;
    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if(requestCode==DragonAI.SPEECH){
            DragonAI target=speechTarget;
            speechTarget=null;
            if(target!=null&&target.dialog.isShowing()&&resultCode==RESULT_OK&&data!=null)
                target.transcript(data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS));
            return;
        }
        if(requestCode==DragonMobileCodeEditor.REQUEST_TXT || requestCode==DragonMobileCodeEditor.REQUEST_EXPORT){
            if(mobileEditor!=null && resultCode==RESULT_OK && data!=null)mobileEditor.receiveDocument(requestCode,data.getData());
            return;
        }
        if(requestCode==DragonSigning.CREATE_P12 || requestCode==DragonSigning.CREATE_JKS){
            if(resultCode==RESULT_OK && data!=null)DragonSigning.create(this,data.getData(),requestCode==DragonSigning.CREATE_JKS);
            return;
        }
        if(requestCode==DragonSigning.PICK){if(resultCode==RESULT_OK&&data!=null) DragonSigning.load(this,data.getData());return;}
        if(requestCode==7033){
            if(settingsScreen!=null)settingsScreen.refreshReport();
            Toast.makeText(this,getPackageManager().canRequestPackageInstalls()?
                    "Установка APK разрешена":"Установка APK не разрешена",Toast.LENGTH_SHORT).show();
            return;
        }
        if(requestCode==DragonStudio.SAVE||requestCode==DragonStudio.IMPORT){
            studio.result(requestCode,resultCode==RESULT_OK&&data!=null?data.getData():null);
            return;
        }
        if (requestCode == PICK_ANDROID_JAR) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                installAndroidJar(data.getData());
            }
            return;
        }
        if (requestCode == PICK_TOOLCHAIN_ZIP) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                final Uri selectedZip = data.getData();
                new AlertDialog.Builder(this)
                        .setTitle("Установить инструменты из ZIP?")
                        .setMessage("Codibox Dragon проверит архив и установит распознанные JAR-файлы. "
                                + "Ранее установленные инструменты с теми же именами могут быть заменены. "
                                + "android.jar и файлы проектов не затрагиваются. Продолжить?")
                        .setNegativeButton("Отмена", null)
                        .setPositiveButton("Установить", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface dialog, int which) {
                                installToolchainZip(selectedZip);
                            }
                        }).show();
            }
            return;
        }
        if (requestCode != PICK_ZIP) return;
        final String name = zipProjectName;
        zipProjectName = null;
        if (resultCode != RESULT_OK || data == null || data.getData() == null || name == null) return;
        final Uri uri = data.getData();
        showZipImportDialog(uri, name);
    }

    /** Large, scroll-safe ZIP import dialog with two clearly selectable modes. */
    private void showZipImportDialog(final Uri uri, final String projectName) {
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        final int purple = 0xFF8059B2;
        final int ink = 0xFF172B4D;
        final int secondary = 0xFF64748B;

        // Stage 17.5: fixed header and footer. Only the form body scrolls.
        // This prevents the expanded backup section from pushing the title
        // above the visible part of a compact phone screen.
        LinearLayout dialogRoot = new LinearLayout(this);
        dialogRoot.setOrientation(LinearLayout.VERTICAL);
        dialogRoot.setPadding(dp(20), dp(18), dp(20), dp(17));
        dialogRoot.setBackground(zipGradient(0xFFFFFFFF, 0xFFF7F3FE, 24,
                0xFFE7DFF2, 1));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, 0, 0, dp(8));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView icon = zipLabel("📦", 25, purple, true);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(zipGradient(0xFFF3ECFF, 0xFFE8DAF8, 15,
                0xFFDDC9F4, 1));
        header.addView(icon, new LinearLayout.LayoutParams(dp(54), dp(54)));

        LinearLayout titleBlock = new LinearLayout(this);
        titleBlock.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, -2, 1);
        titleParams.leftMargin = dp(12);
        header.addView(titleBlock, titleParams);
        titleBlock.addView(zipLabel("Импортировать ZIP", 20, ink, true));
        titleBlock.addView(zipLabel("Выберите способ добавления", 12, secondary, false));
        dialogRoot.addView(header, new LinearLayout.LayoutParams(-1, -2));

        TextView projectInfo = zipLabel("Файлы из архива будут добавлены в проект «"
                + projectName + "».", 14, ink, false);
        projectInfo.setPadding(0, dp(16), 0, dp(13));
        content.addView(projectInfo);

        TextView subtitle = zipLabel("Если файлы уже существуют:", 14, ink, true);
        content.addView(subtitle);

        final boolean[] overwrite = { false };
        final LinearLayout keepOption = zipChoice("Не перезаписывать",
                "Оставить существующие файлы без изменений. Новые файлы добавятся.");
        final LinearLayout overwriteOption = zipChoice("Перезаписывать",
                "Заменить одноимённые файлы содержимым архива.");
        LinearLayout.LayoutParams keepParams = new LinearLayout.LayoutParams(-1, -2);
        keepParams.topMargin = dp(12);
        keepParams.bottomMargin = dp(10);
        content.addView(keepOption, keepParams);
        content.addView(overwriteOption, new LinearLayout.LayoutParams(-1, -2));

        final TextView warning = zipLabel(
                "Внимание: заменённые файлы могут быть потеряны. "
                + "Перед перезаписью рекомендуется сохранить копию проекта.",
                12, 0xFF9A4B20, false);
        warning.setPadding(dp(10), dp(10), dp(10), dp(10));
        warning.setBackground(zipGradient(0xFFFFF5E8, 0xFFFFEDDC, 12,
                0xFFF1CDB1, 1));
        warning.setVisibility(View.GONE);
        LinearLayout.LayoutParams warningParams = new LinearLayout.LayoutParams(-1, -2);
        warningParams.topMargin = dp(10);
        content.addView(warning, warningParams);

        // Stage 17.4: persistent, verified backup before overwriting project files.
        // Checkbox is ON by default; it is visible only in overwrite mode.
        final LinearLayout backupCard = new LinearLayout(this);
        backupCard.setOrientation(LinearLayout.VERTICAL);
        backupCard.setPadding(dp(12), dp(8), dp(12), dp(10));
        backupCard.setBackground(zipGradient(0xFFF1F9F5, 0xFFE7F4EE,
                13, 0xFFB6DFC9, 1));
        final CheckBox backupCheck = new CheckBox(this);
        backupCheck.setText("Создать резервную ZIP-копию до импорта");
        backupCheck.setTextColor(ink);
        backupCheck.setTextSize(13);
        backupCheck.setChecked(true);
        backupCard.addView(backupCheck, new LinearLayout.LayoutParams(-1, -2));
        TextView backupDetails = zipLabel(
                "По умолчанию включено. Копия исходников (без build, .gradle и .git) "
                + "сохранится в Загрузки/CodeBoxDragon/Backups. "
                + "Если сохранение или проверка не удастся, замена не начнётся.",
                12, secondary, false);
        backupDetails.setPadding(dp(4), 0, dp(4), dp(2));
        backupCard.addView(backupDetails);
        backupCard.setVisibility(View.GONE);
        LinearLayout.LayoutParams backupParams = new LinearLayout.LayoutParams(-1, -2);
        backupParams.topMargin = dp(10);
        content.addView(backupCard, backupParams);

        zipStyleChoice(keepOption, true);
        zipStyleChoice(overwriteOption, false);
        keepOption.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                overwrite[0] = false;
                zipStyleChoice(keepOption, true);
                zipStyleChoice(overwriteOption, false);
                warning.setVisibility(View.GONE);
                backupCard.setVisibility(View.GONE);
            }
        });
        overwriteOption.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                overwrite[0] = true;
                zipStyleChoice(keepOption, false);
                zipStyleChoice(overwriteOption, true);
                warning.setVisibility(View.VISIBLE);
                backupCard.setVisibility(View.VISIBLE);
            }
        });

        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(-1, -2);
        actionsParams.topMargin = dp(12);
        dialogRoot.addView(actions, actionsParams);

        TextView cancel = zipActionButton("ОТМЕНА", false);
        LinearLayout.LayoutParams cancelParams = new LinearLayout.LayoutParams(0, dp(52), 1f);
        cancelParams.rightMargin = dp(10);
        actions.addView(cancel, cancelParams);
        TextView importButton = zipActionButton("ИМПОРТИРОВАТЬ", true);
        actions.addView(importButton, new LinearLayout.LayoutParams(0, dp(52), 1.35f));

        cancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });
        importButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (overwrite[0] && !backupCheck.isChecked()) {
                    // Explicit second confirmation to opt out of safety backup.
                    new AlertDialog.Builder(MainActivity.this)
                            .setTitle("Продолжить БЕЗ резервной копии?")
                            .setMessage("Вы отключили сохранение текущего проекта. "
                                    + "Заменённые файлы будет невозможно восстановить "
                                    + "из постоянной копии Dragon. Выполнить импорт без защиты?")
                            .setNegativeButton("Вернуться", null)
                            .setPositiveButton("Без копии", new DialogInterface.OnClickListener() {
                                @Override public void onClick(DialogInterface confirm, int choice) {
                                    dialog.dismiss();
                                    importZipAsync(uri, projectName, true, false);
                                }
                            }).show();
                    return;
                }
                dialog.dismiss();
                importZipAsync(uri, projectName, overwrite[0],
                        overwrite[0] && backupCheck.isChecked());
            }
        });

        // Scroll only the changing options, not the dialog title or actions.
        // A fixed window height makes the expanded mode safe on small phones.
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(true);
        scroll.addView(content, new ViewGroup.LayoutParams(-1, -2));
        // Position the scrollable form between the pinned title and buttons.
        dialogRoot.addView(scroll, 1, new LinearLayout.LayoutParams(-1, 0, 1f));
        dialog.setContentView(dialogRoot);
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams params = window.getAttributes();
            params.dimAmount = 0.56f;
            window.setAttributes(params);
            int screenWidth = getResources().getDisplayMetrics().widthPixels;
            int screenHeight = getResources().getDisplayMetrics().heightPixels;
            int safeHeight = Math.max(dp(340), screenHeight - dp(112));
            window.setLayout(Math.min(dp(430), screenWidth - dp(24)),
                    Math.min(dp(690), safeHeight));
        }
    }

    private LinearLayout zipChoice(String title, String description) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.HORIZONTAL);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(13), dp(13), dp(13), dp(13));
        item.setClickable(true);
        item.setFocusable(true);
        TextView mark = zipLabel("○", 23, 0xFF9AA3B2, true);
        mark.setGravity(Gravity.CENTER);
        item.addView(mark, new LinearLayout.LayoutParams(dp(36), dp(38)));
        LinearLayout text = new LinearLayout(this);
        text.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.leftMargin = dp(8);
        item.addView(text, lp);
        text.addView(zipLabel(title, 15, 0xFF172B4D, true));
        TextView subtitle = zipLabel(description, 12, 0xFF64748B, false);
        subtitle.setPadding(0, dp(4), 0, 0);
        text.addView(subtitle);
        item.setContentDescription(title + ". " + description);
        return item;
    }

    private void zipStyleChoice(LinearLayout item, boolean selected) {
        GradientDrawable shape = zipGradient(
                selected ? 0xFFF6EFFF : Color.WHITE,
                selected ? 0xFFE8D9FA : 0xFFF5F6FA,
                16, selected ? 0xFF8059B2 : 0xFFDCE0E9, selected ? 2 : 1);
        item.setBackground(new RippleDrawable(
                ColorStateList.valueOf(0x228059B2), shape, null));
        item.setElevation(dp(selected ? 4 : 1));
        TextView mark = (TextView) item.getChildAt(0);
        mark.setText(selected ? "◉" : "○");
        mark.setTextColor(selected ? 0xFF8059B2 : 0xFF9AA3B2);
    }

    private TextView zipActionButton(String title, boolean primary) {
        TextView button = zipLabel(title, 13,
                primary ? Color.WHITE : 0xFF31405B, true);
        button.setGravity(Gravity.CENTER);
        GradientDrawable fill = zipGradient(
                primary ? 0xFF9A70C9 : 0xFFFFFFFF,
                primary ? 0xFF7345A9 : 0xFFE3E6EF,
                15, primary ? 0xFF6E419E : 0xFFCCD2DF, 1);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(
                primary ? 0x44FFFFFF : 0x228059B2), fill, null));
        button.setElevation(dp(5));
        button.setAllCaps(false);
        button.setClickable(true);
        button.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90).start();
                } else if (event.getAction() == MotionEvent.ACTION_UP
                        || event.getAction() == MotionEvent.ACTION_CANCEL) {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(90).start();
                }
                return false;
            }
        });
        return button;
    }

    private GradientDrawable zipGradient(int top, int bottom, int radius,
                                         int border, int borderDp) {
        GradientDrawable drawable = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, new int[] { top, bottom });
        drawable.setCornerRadius(dp(radius));
        drawable.setStroke(dp(borderDp), border);
        return drawable;
    }

    private TextView zipLabel(String value, int size, int color, boolean bold) {
        TextView label = new TextView(this);
        label.setText(value);
        label.setTextSize(size);
        label.setTextColor(color);
        if (bold) label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return label;
    }

    /**
     * Runs backup and import serially on one worker: a failed backup NEVER
     * allows the destructive operation to begin.
     */
    private void importZipAsync(final Uri uri, final String name,
                                final boolean overwrite, final boolean createBackup) {
        final File project;
        try {
            project = manager.findProject(name);
        } catch (Exception error) {
            showError("Ошибка проекта", error);
            return;
        }
        final DragonProgress progress = new DragonProgress(this);
        progress.setTitle("Импорт ZIP");
        progress.setMessage(createBackup
                ? "Создание и проверка резервной ZIP-копии проекта…"
                : overwrite ? "Импорт с заменой совпадающих файлов…"
                            : "Добавление новых файлов без перезаписи…");
        progress.setCancelable(false);
        progress.show();
        final Context appContext = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                ZipImportManager.ImportResult imported = null;
                Exception failure = null;
                BackupOutcome created = null;
                try {
                    // Any error here prevents the call to extractZipDetailed.
                    if (createBackup) {
                        created = createVerifiedProjectBackup(appContext, project);
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                if (progress.isShowing()) {
                                    progress.setMessage("Резервная копия проверена. "
                                            + "Импорт с заменой файлов…");
                                }
                            }
                        });
                    }
                    imported = zipImportManager.extractZipDetailed(uri, project, overwrite);
                } catch (Exception error) {
                    failure = error;
                }
                String modeInfo="";
                if(failure==null)try{modeInfo=GameEngine.hint(GameEngine.detect(project));}
                catch(Exception ex){modeInfo=ex.getMessage();}
                final String engineInfo=modeInfo;
                final ZipImportManager.ImportResult result = imported;
                final Exception error = failure;
                final BackupOutcome backup = created;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (progress.isShowing()) progress.dismiss();
                        if (isFinishing() || isDestroyed()) return;
                        if (error != null) {
                            String details = error.getMessage() == null
                                    ? error.toString() : error.getMessage();
                            if (backup != null) {
                                details += "\n\nРезервная копия сохранена: "
                                        + backup.name + "\n" + backup.location;
                            } else if (createBackup) {
                                details = "Не удалось создать и проверить резервную копию. "
                                        + "Импорт с перезаписью НЕ запускался.\n\n" + details;
                            }
                            new AlertDialog.Builder(MainActivity.this)
                                    .setTitle("Ошибка импорта ZIP")
                                    .setMessage(details)
                                    .setPositiveButton("Понятно", null).show();
                            return;
                        }
                        refreshProjects();
                        String message = engineInfo+"\n\nДобавлено файлов: " + result.added
                                + "\nЗаменено: " + result.replaced
                                + "\nПропущено: " + result.skipped;
                        if (result.skipped > 0) {
                            message += "\n\nДля совпадающих путей сохранены прежние файлы проекта.";
                        }
                        if (backup != null) {
                            message += "\n\nРезервная копия: " + backup.name
                                    + "\n" + backup.location
                                    + "\nСохранено исходных файлов: " + backup.files;
                        }
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle(result.imported == 0 ? "Файлы не изменены" : "Импорт ZIP завершён")
                                .setMessage(message)
                                .setPositiveButton("OK", null).show();
                    }
                });
            }
        }, "dragon-zip-import-with-backup").start();
    }

    /** Location and verified metadata for a permanent pre-import backup. */
    private static final class BackupOutcome {
        final String name;
        final String location;
        final int files;

        BackupOutcome(String name, String location, int files) {
            this.name = name;
            this.location = location;
            this.files = files;
        }
    }

    /**
     * Publish project-source backup in Downloads using MediaStore on Android 10+.
     * Read the published bytes back and compare their SHA-256 with the local ZIP.
     * Temporary exports remain outside the project and are always deleted.
     */
    private static BackupOutcome createVerifiedProjectBackup(Context context, File project)
            throws IOException {
        String safeName = project.getName().replaceAll("[^A-Za-z0-9_.-]", "_");
        if (safeName.length() == 0) safeName = "Project";
        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US)
                .format(new Date());
        String fileName = safeName + "_backup_before_import_" + stamp + "_"
                + UUID.randomUUID().toString().substring(0, 6) + ".zip";

        File cache = context.getCacheDir();
        if (cache == null || (!cache.isDirectory() && !cache.mkdirs())) {
            throw new IOException("Недоступен временный каталог для резервной копии");
        }
        File temporary = File.createTempFile("dragon-preimport-", ".zip", cache);
        try {
            DragonProjectZipExporter.Result created =
                    DragonProjectZipExporter.export(project, temporary);
            if (created.files <= 0 || created.archiveBytes <= 0) {
                throw new IOException("Резервный ZIP оказался пустым");
            }
            // Ensures the locally generated archive is readable before publishing.
            verifyBackupZip(temporary, created.files);
            byte[] sourceHash;
            try (InputStream input = new FileInputStream(temporary)) {
                sourceHash = sha256(input);
            }

            if (Build.VERSION.SDK_INT >= 29) {
                return publishMediaStoreBackup(context, temporary, fileName,
                        created.files, created.archiveBytes, sourceHash);
            }
            // API 26–28: app-specific external Downloads (no storage permission).
            File root = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            if (root == null) throw new IOException("Недоступно внешнее хранилище");
            File folder = new File(root, "CodeBoxDragon/Backups");
            if (!folder.isDirectory() && !folder.mkdirs()) {
                throw new IOException("Не удалось создать папку резервных копий");
            }
            File saved = new File(folder, fileName);
            boolean success = false;
            try {
                try (InputStream input = new FileInputStream(temporary);
                     FileOutputStream output = new FileOutputStream(saved)) {
                    copyZipBytes(input, output);
                    output.getFD().sync();
                }
                if (saved.length() != created.archiveBytes) {
                    throw new IOException("Размер сохранённой копии не совпадает");
                }
                try (InputStream verify = new FileInputStream(saved)) {
                    if (!Arrays.equals(sourceHash, sha256(verify))) {
                        throw new IOException("Ошибка проверки SHA-256 резервной копии");
                    }
                }
                success = true;
                return new BackupOutcome(fileName,
                        "Папка приложения: " + folder.getAbsolutePath(), created.files);
            } finally {
                if (!success) saved.delete();
            }
        } finally {
            temporary.delete();
        }
    }

    /** Never publish a partially written ZIP as an available backup. */
    private static BackupOutcome publishMediaStoreBackup(Context context, File zip,
            String fileName, int files, long expectedBytes, byte[] expectedHash)
            throws IOException {
        ContentResolver resolver = context.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
        values.put(MediaStore.MediaColumns.MIME_TYPE, "application/zip");
        values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                Environment.DIRECTORY_DOWNLOADS + "/CodeBoxDragon/Backups/");
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new IOException("Не удалось создать ZIP в Загрузках");
        boolean success = false;
        try {
            long written;
            try (InputStream input = new FileInputStream(zip);
                 OutputStream output = resolver.openOutputStream(uri, "wt")) {
                if (output == null) throw new IOException("Нет доступа к записи резервного ZIP");
                written = copyZipBytes(input, output);
                output.flush();
            }
            if (written != expectedBytes) {
                throw new IOException("Резервный ZIP записан не полностью");
            }
            try (InputStream check = resolver.openInputStream(uri)) {
                if (check == null || !Arrays.equals(expectedHash, sha256(check))) {
                    throw new IOException("Проверка SHA-256 резервной копии не прошла");
                }
            }
            ContentValues ready = new ContentValues();
            ready.put(MediaStore.MediaColumns.IS_PENDING, 0);
            if (resolver.update(uri, ready, null, null) < 1) {
                throw new IOException("Не удалось завершить сохранение резервного ZIP");
            }
            success = true;
            return new BackupOutcome(fileName,
                    "Загрузки/CodeBoxDragon/Backups", files);
        } finally {
            if (!success) {
                try { resolver.delete(uri, null, null); }
                catch (Exception ignored) { }
            }
        }
    }

    private static long copyZipBytes(InputStream input, OutputStream output)
            throws IOException {
        byte[] buffer = new byte[64 * 1024];
        long size = 0;
        int n;
        while ((n = input.read(buffer)) != -1) {
            if (n == 0) continue;
            output.write(buffer, 0, n);
            size += n;
        }
        return size;
    }

    private static byte[] sha256(InputStream stream) throws IOException {
        final MessageDigest digest;
        try { digest = MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new IOException("SHA-256 недоступен", e); }
        byte[] buffer = new byte[64 * 1024];
        int count;
        while ((count = stream.read(buffer)) != -1) {
            if (count > 0) digest.update(buffer, 0, count);
        }
        return digest.digest();
    }

    private static void verifyBackupZip(File zip, int expectedFiles) throws IOException {
        int files = 0;
        try (ZipInputStream input = new ZipInputStream(new FileInputStream(zip))) {
            byte[] buffer = new byte[8192];
            ZipEntry entry;
            while ((entry = input.getNextEntry()) != null) {
                if (!entry.isDirectory()) {
                    files++;
                    while (input.read(buffer) != -1) { /* read CRC-checked data */ }
                }
                input.closeEntry();
            }
        }
        if (files != expectedFiles) {
            throw new IOException("Неполная резервная копия: файлов " + files
                    + " вместо " + expectedFiles);
        }
    }

    private void installAndroidJar(final Uri uri) {
        final DragonProgress progress = new DragonProgress(this);
        progress.setTitle("Установка android.jar");
        progress.setMessage("Копирование и проверка файла…");
        progress.setCancelable(false);
        progress.show();
        new Thread(new Runnable() {
            @Override public void run() {
                String result;
                boolean success;
                try {
                    AndroidJarInstaller.Result installed = AndroidJarInstaller.install(MainActivity.this, uri);
                    result = installed.message;
                    success = true;
                } catch (Exception e) {
                    result = e.getMessage() == null ? e.toString() : e.getMessage();
                    success = false;
                }
                final String message = result;
                final boolean installed = success;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing()) return;
                        progress.dismiss();
                        if (installed && currentBuild != null) currentBuild.refresh();
                        if (installed && buildToolsScreen != null) buildToolsScreen.refreshReport();
                        if (installed && settingsScreen != null) settingsScreen.refreshReport();
                        if (installed) {DragonSelfCheck.run(getApplicationContext()); DragonStartupCheck.runAsync(getApplicationContext());}
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle(installed ? "android.jar установлен" : "Ошибка установки android.jar")
                                .setMessage(message)
                                .setPositiveButton("OK", null).show();
                    }
                });
            }
        }, "android-jar-installer").start();
    }

    private void installToolchainZip(final Uri uri) {
        final DragonProgress progress = new DragonProgress(this);
        progress.setTitle("Установка инструментов");
        progress.setMessage("Проверка ZIP и копирование JAR-файлов…");
        progress.setCancelable(false);
        progress.show();

        new Thread(new Runnable() {
            @Override public void run() {
                String result;
                boolean success;
                try {
                    ToolchainInstaller.Result installed = ToolchainInstaller.install(MainActivity.this, uri);
                    result = "Установлено файлов: " + installed.installedCount
                            + "\n\n" + installed.details;
                    success = true;
                } catch (Exception e) {
                    result = e.getMessage() == null ? e.toString() : e.getMessage();
                    success = false;
                }
                final String message = result;
                final boolean installed = success;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing() || isDestroyed()) {
                            progress.dismiss();
                            return;
                        }
                        progress.dismiss();
                        if (installed && currentBuild != null) currentBuild.refresh();
                        if (installed && buildToolsScreen != null) buildToolsScreen.refreshReport();
                        if (installed && settingsScreen != null) settingsScreen.refreshReport();
                        if (installed) {DragonSelfCheck.run(getApplicationContext()); DragonStartupCheck.runAsync(getApplicationContext());}
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle(installed ? "Инструменты установлены" : "Ошибка установки ZIP")
                                .setMessage(message)
                                .setPositiveButton("OK", null).show();
                    }
                });
            }
        }, "toolchain-zip-installer").start();
    }

    private void askCreateProject() {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setHint("Например, MyApp");
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setPadding(dp(20), dp(8), dp(20), 0);
        wrapper.addView(input, new LinearLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(this)
                .setTitle("Создать проект")
                .setMessage("Название: латинские буквы, цифры и _. Начинать с буквы.")
                .setView(wrapper)
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Создать", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        String name = input.getText().toString().trim();
                        try {
                            openProject(manager.createProject(name));
                            Toast.makeText(MainActivity.this, "Проект создан: " + name,
                                    Toast.LENGTH_SHORT).show();
                        } catch (Exception e) { showError("Ошибка создания", e); }
                    }
                }).show();
    }

    private void showExplorer(File project) throws java.io.IOException {
        showingSettings = false;
        settingsScreen = null;
        File safe = manager.findProject(project.getName());
        ProjectExplorerScreen next = new ProjectExplorerScreen(this, safe, this);
        explorerScreen = next;
        libraryScreen = null;
        showingLibrary = false;
        buildToolsScreen = null;
        showingBuildTools = false;
        explorerProjectName = safe.getName();
        showingProjects = true;
        setContentView(next.getView());
    }

    private void openProject(File project) {
        try { showExplorer(project); studio.opened(project);studio.enter(explorerScreen.getView()); }
        catch (Exception e) { showError("Ошибка открытия", e); }
    }

    @Override public void onExplorerBack() { showProjects(); }

    @Override public void onExplorerFileSelected(File file) {
        if (file == null || explorerProjectName == null) return;
        // Binary assets do not belong in the text editor.
        String lower = file.getName().toLowerCase(Locale.ROOT);
        if (lower.endsWith(".bin") || lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg")
                || lower.endsWith(".webp") || lower.endsWith(".gif")
                || lower.endsWith(".zip") || lower.endsWith(".apk")
                || lower.endsWith(".aab") || lower.endsWith(".jar")
                || lower.endsWith(".class") || lower.endsWith(".dex")
                || lower.endsWith(".so") || lower.endsWith(".pdf")
                || lower.endsWith(".mp4") || lower.endsWith(".mp3")) {
            new AlertDialog.Builder(this)
                    .setTitle(file.getName())
                    .setMessage("Этот файл не является текстовым. Редактор работает с Java, XML, TXT, Gradle и другими текстовыми файлами.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        try {
            File project = manager.findProject(explorerProjectName);
            String returnPath = explorerScreen == null ? "" : explorerScreen.getRelativePath();
            openMobileEditor(project, file, returnPath, null, 0);
        } catch (Exception error) {
            showError("Не удалось открыть редактор", error);
        }
    }

    /** Reuses the stage 18.1 file safety and editing logic. */
    private void openMobileEditor(File project, File file, String returnPath,
                                  String draft, int caret) throws IOException {
        File safeProject = manager.findProject(project.getName());
        DragonPhoneTabWorkspace next = new DragonPhoneTabWorkspace(
                this, safeProject, file, this);
        if (draft != null) next.restoreDraft(draft, caret);
        else if (caret > 0) next.restoreDraft(next.getDraft(), caret);

        if (mobileEditor != null) mobileEditor.release();
        mobileEditor = next;
        editorReturnPath = returnPath;
        explorerProjectName = safeProject.getName();
        showingProjects = true;
        showingBuildTools = false;
        showingSettings = false;
        showingLibrary = false;
        explorerScreen = null;
        buildToolsScreen = null;
        settingsScreen = null;
        libraryScreen = null;
        setContentView(studio.editor(safeProject,next));
    }

    @Override public void onEditorClose() {
        if (mobileEditor == null) return;
        String projectName = explorerProjectName;
        String returnPath = editorReturnPath;
        mobileEditor.release();
        mobileEditor = null;
        editorReturnPath = null;
        deleteEditorDraftCache();
        try {
            if (projectName == null) throw new IOException("Проект редактора не найден");
            showExplorer(manager.findProject(projectName));
            if (explorerScreen != null && returnPath != null) {
                explorerScreen.restoreRelativePath(returnPath);
            }
        } catch (Exception error) {
            showProjects();
            showError("Ошибка возврата в проект", error);
        }
    }

    /** Draft snapshots live in app-private cache, never in the project or a ZIP backup. */
    private void saveEditorDraft(Bundle state) {
        if (mobileEditor == null || !mobileEditor.hasUnsavedChanges()) {
            deleteEditorDraftCache();
            return;
        }
        String draft = mobileEditor.getDraft();
        // Small drafts fit safely into the Android state bundle.
        if (draft.length() <= 16000) {
            state.putString("mobile_editor_draft", draft);
            deleteEditorDraftCache();
            return;
        }
        File snapshot = null;
        try {
            snapshot = File.createTempFile("dragon-mobile-draft-", ".txt", getCacheDir());
            try (FileOutputStream output = new FileOutputStream(snapshot)) {
                output.write(draft.getBytes(StandardCharsets.UTF_8));
                output.getFD().sync();
            }
            deleteEditorDraftCache();
            editorDraftCacheName = snapshot.getName();
            state.putString("mobile_editor_draft_cache", editorDraftCacheName);
        } catch (IOException error) {
            if (snapshot != null) snapshot.delete();
            // A fallback for devices that restrict the cache directory.
            state.putString("mobile_editor_draft", draft);
        }
    }

    private String loadEditorDraft(String name) throws IOException {
        if (!isSafeDraftName(name)) throw new IOException("Некорректный черновик редактора");
        File snapshot = new File(getCacheDir(), name);
        if (!snapshot.isFile() || snapshot.length() > 4L * 1024 * 1024) {
            throw new IOException("Сохранённый черновик недоступен");
        }
        return new String(Files.readAllBytes(snapshot.toPath()), StandardCharsets.UTF_8);
    }

    private boolean isSafeDraftName(String name) {
        return name != null && name.startsWith("dragon-mobile-draft-")
                && name.endsWith(".txt") && name.indexOf('/') < 0
                && name.indexOf('\\') < 0 && name.indexOf("..") < 0;
    }

    private void deleteEditorDraftCache() {
        if (isSafeDraftName(editorDraftCacheName)) {
            new File(getCacheDir(), editorDraftCacheName).delete();
        }
        editorDraftCacheName = null;
    }

    @Override protected void onDestroy() {
        if (mobileEditor != null) mobileEditor.release();
        super.onDestroy();
    }

    @Override public void onCheckProject(File project) {
        try {
            File safe = manager.findProject(project.getName());
            File manifest = new File(safe, "app/src/main/AndroidManifest.xml");
            File javaDir = new File(safe, "app/src/main/java");
            File gradle = new File(safe, "app/build.gradle");
            String report = "Проект: " + safe.getName()
                    + "\n\nAndroidManifest.xml: " + (manifest.isFile() ? "найден" : "не найден")
                    + "\nИсходники Java: " + (javaDir.isDirectory() ? "папка найдена" : "папка не найдена")
                    + "\napp/build.gradle: " + (gradle.isFile() ? "найден" : "не найден")
                    + "\n\nЭто предварительная проверка структуры, не компиляция.";
            new AlertDialog.Builder(this).setTitle("Проверка проекта")
                    .setMessage(report).setPositiveButton("OK", null).show();
        } catch (Exception e) { showError("Ошибка проверки проекта", e); }
    }

    @Override public void onCodeLibrary(File project) {
        try {
            File safe = manager.findProject(project.getName());
            new AlertDialog.Builder(this)
                    .setTitle("Библиотека кода и Gradle")
                    .setMessage("Выбран проект: " + safe.getName()
                            + "\n\nБиблиотеку кода и шаблоны Gradle подключим отдельным модулем.")
                    .setPositiveButton("OK", null).show();
        } catch (Exception e) { showError("Ошибка библиотеки", e); }
    }

    @Override public void onBuildProject(File project) {
        try { showBuildTools(manager.findProject(project.getName())); }
        catch (Exception e) { showError("Ошибка открытия сборки", e); }
    }

    void showBuildTools(File project) throws java.io.IOException {
        showingSettings = false;
        settingsScreen = null;
        File safe = manager.findProject(project.getName());
        BuildToolsScreen next = new BuildToolsScreen(this, safe, this);
        buildToolsScreen = next;
        libraryScreen = null;
        showingLibrary = false;
        showingBuildTools = true;
        explorerProjectName = safe.getName();
        showingProjects = true;
        explorerScreen = null;
        setContentView(next.getView());
    }

    @Override public void onBuildToolsBack() {
        if (explorerProjectName == null) { showProjects(); return; }
        try { showExplorer(manager.findProject(explorerProjectName)); }
        catch (Exception e) { showProjects(); showError("Ошибка возврата в проект", e); }
    }

    @Override public void onChooseAndroidJar(File project) {
        chooseBuildTool(project, PICK_ANDROID_JAR);
    }

    @Override public void onChooseToolchainZip(File project) {
        chooseBuildTool(project, PICK_TOOLCHAIN_ZIP);
    }

    private void chooseBuildTool(File project, int requestCode) {
        try {
            manager.findProject(project.getName());
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType(requestCode == PICK_TOOLCHAIN_ZIP ? "application/zip" : "*/*");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(intent, requestCode);
        } catch (Exception e) { showError("Ошибка выбора инструмента", e); }
    }

    private void askDeleteProject(final File project) {
        new AlertDialog.Builder(this)
                .setTitle("В корзину?")
                .setMessage("«" + project.getName()
                        + "» можно будет вернуть из раздела «Мои проекты».")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Удалить", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        try {
                            if(!DragonStudio.running.compareAndSet(false,true)){DragonCenter.busy(MainActivity.this);return;}
                            try{DragonStore.move(getFilesDir(),project,false);}finally{DragonStudio.running.set(false);}
                            refreshProjects();
                            Toast.makeText(MainActivity.this, "Проект перемещён в корзину",
                                    Toast.LENGTH_SHORT).show();
                        } catch (Exception e) { showError("Ошибка удаления", e); }
                    }
                }).show();
    }

    private void showError(String title, Exception error) {
        new AlertDialog.Builder(this).setTitle(title)
                .setMessage(error.getMessage() == null ? error.toString() : error.getMessage())
                .setPositiveButton("OK", null).show();
    }

    @Override public boolean dispatchKeyShortcutEvent(android.view.KeyEvent e){
        if(mobileEditor!=null && e.isCtrlPressed() && DragonTabletLayout.isTabletWindow(this)){
            if(e.getKeyCode()==android.view.KeyEvent.KEYCODE_S){mobileEditor.ready();return true;}
            if(e.getKeyCode()==android.view.KeyEvent.KEYCODE_B){
                if(mobileEditor.ready())try{studio.openBuild(manager.findProject(explorerProjectName),mobileEditor,false);}
                catch(Exception ex){studio.error(ex);}return true;
            }
        }
        return super.dispatchKeyShortcutEvent(e);
    }
}
