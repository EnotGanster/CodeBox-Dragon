package com.example.codeboxtest;

import android.content.Context;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import dalvik.system.DexClassLoader;

/**
 * Offline project-to-UNSIGNED-APK build pipeline for CodeBox Dragon.
 *
 * AAPT2 compile/link -> generated R.java + project Java (ECJ DEX) ->
 * project CLASS (D8 DEX) -> ZIP packaging. This class NEVER signs an APK.
 * It does not mutate the project or touch CodeBox 5's private storage.
 *
 * Call build() on a worker thread. The result APK is not installable before
 * a later, separately implemented and verified signing stage.
 */
public final class DragonApkBuilder {
    interface Observer { void update(String stage); }
    static final ThreadLocal<Observer> observer=new ThreadLocal<>();
    static void progress(String stage){if(observer.get()!=null)observer.get().update(stage);}
    private static final int MAX_DEPTH = 40;
    private static final int MAX_JAVA_SOURCES = 5000;
    private static final int MAX_FLAT_FILES = 10000;
    private static final int MAX_ZIP_ENTRIES = 25000;
    private static final long MAX_RESOURCE_BYTES = 250L * 1024 * 1024;
    private static final long MAX_ZIP_BYTES = 350L * 1024 * 1024;
    private static final long AAPT_TIMEOUT_SECONDS = 180L;
    private static final AtomicBoolean BUSY = new AtomicBoolean(false);

    private DragonApkBuilder() { }

    public static final class Result {
        public final boolean success;
        public final String stage;
        public final String details;
        public final File unsignedApk;

        Result(boolean success, String stage, String details, File unsignedApk) {
            this.success = success;
            this.stage = stage;
            this.details = details;
            this.unsignedApk = unsignedApk;
        }
    }

    /** Synchronous: the calling code MUST run this on a background thread. */
    public static Result build(Context context, File project) {
        return compileProject(context, project, false);
    }

    static Result compileProject(Context context, File project, boolean module) {
        return compileProject(context,project,module,0);
    }
    static Result compileProject(Context context, File project, boolean module,int versionCode) {
        if (!BUSY.compareAndSet(false, true)) {
            return new Result(false, "Проверка запуска",
                    "Сборка уже выполняется. Дождитесь завершения текущей операции.", null);
        }
        File work = null, gameTemp = null;
        File unsigned = null;
        String stage = "Проверка проекта";
        StringBuilder log = new StringBuilder(module ? "Dragon — AAB proto\n" : "CodeBox Dragon — автономная сборка APK (БЕЗ ПОДПИСИ)\n\n");
        try {
            if (context == null || project == null) {
                throw new IOException("Не выбран проект или Android Context");
            }
            Context app = context.getApplicationContext();
            if (app == null) app = context;
            File safeProject = checkedProject(app, project);
            String engine=GameEngine.detect(safeProject);
            log.append(GameEngine.hint(engine)).append('\n');
            if("Web".equals(engine)){
                if(module) throw new IOException("Web поддерживает только APK");
                gameTemp=Files.createTempDirectory(app.getCacheDir().toPath(),"web-game-").toFile();
                try(java.io.InputStream template=app.getAssets().open("GameActivity.txt")){
                    safeProject=GameEngine.prepare(safeProject,gameTemp,template);
                }
            }else if(!"Android".equals(engine)&&!"Kart".equals(engine)){
                throw new IOException(GameEngine.hint(engine));
            }
            if("Kart".equals(engine)){
                java.util.Properties cfg=new java.util.Properties();
                File prop=new File(safeProject,"kart.properties");
                requirePathInsideProject(safeProject,prop);
                try(java.io.FileInputStream in=new java.io.FileInputStream(prop)){cfg.load(in);}
                if(!"card017".equals(cfg.getProperty("template")))throw new IOException("Нужен шаблон card017");
                if(module) throw new IOException("Kart поддерживает только APK");
                File folder=new File(new File(app.getFilesDir(),"build-output"), safeProject.getName());
                if(!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Не создан каталог сборки");
                requirePathInsideProject(app.getFilesDir(),folder);
                File result=new File(folder,safeProject.getName()+"-unsigned.apk");
                KartPack.build(safeProject,result);
                return new Result(true,"Kart APK","Godot 4.8 · CARD-017 · скрипты и сцена из game упакованы. Проверка синтаксиса при запуске.\n",result);
            }
            File[] stale = app.getCacheDir().listFiles();
            if (stale != null) for (File f : stale) {
                if (f.getName().matches("dragon-apk-[0-9]+|compile-[a-f0-9-]{36}[.]txt")
                        && System.currentTimeMillis()-f.lastModified()>86400000L) deleteWorkingTree(f,0);
            }
            DragonMonitor.gate(app,log);
            if(app.getCacheDir().getUsableSpace()<256L*1024*1024){
                try{
                    long freed=DragonMaintenance.cache(app.getCacheDir(),safeProject.getName(),System.currentTimeMillis()-7*DragonMaintenance.DAY,true);
                    log.append("Освобождено кэша, КиБ · ").append(freed/1024).append('\n');
                }catch(IOException ignored){}
            }
            DragonStage cache = new DragonStage(app.getCacheDir(), safeProject.getName(), log);
            File manifest = new File(safeProject, "app/src/main/AndroidManifest.xml");
            File src = new File(safeProject, "app/src/main/java");
            File res = new File(safeProject, "app/src/main/res");
            if (!manifest.isFile() || Files.isSymbolicLink(manifest.toPath())) {
                throw new IOException("Отсутствует безопасный app/src/main/AndroidManifest.xml");
            }
            List<File> kotlin=new ArrayList<>();
            if(src.isDirectory()) findFiles(src,kotlin,".kt",0,MAX_JAVA_SOURCES);
            File ktDir=new File(safeProject,"app/src/main/kotlin");
            if(ktDir.exists()) findFiles(ktDir,kotlin,".kt",0,MAX_JAVA_SOURCES);
            if(!kotlin.isEmpty()) throw new IOException("Kotlin собирается через Gradle. На главном экране откройте GitHub → Ветки и сборка → assembleDebug для загруженного репозитория. Файл "+kotlin.get(0).getName());
            if (!src.isDirectory() || Files.isSymbolicLink(src.toPath())) {
                throw new IOException("Отсутствует каталог app/src/main/java");
            }
            if (res.exists() && (!res.isDirectory() || Files.isSymbolicLink(res.toPath()))) {
                throw new IOException("Недопустимый каталог app/src/main/res");
            }
            requirePathInsideProject(safeProject, manifest);
            requirePathInsideProject(safeProject, src);
            if (res.exists()) requirePathInsideProject(safeProject, res);
            DragonInputs inputs = new DragonInputs(safeProject,manifest,log);
            new DragonDependencies(safeProject,app.getFilesDir()).attach(inputs,log);
            File tools = new File(app.getFilesDir(), "build-tools");
            File aapt2 = DragonNativeAapt2Probe.requireExecutable(app);
            log.append("Путь AAPT2: ").append(aapt2).append("\n");
            File androidJar = new File(tools, "android.jar");
            File ecjDex = new File(tools, "ecj-dex.jar");
            File d8Jar = new File(tools, "d8.jar");
            requireFile(aapt2, "AAPT2");
            if (!aapt2.canExecute()) throw new IOException("AAPT2 не имеет права выполнения");
            requireFile(androidJar, "android.jar");
            requireFile(ecjDex, "ECJ DEX");
            requireFile(d8Jar, "D8 DEX");
            requireDexEntry(ecjDex, "ecj-dex.jar");
            requireDexEntry(d8Jar, "d8.jar");

            log.append("Проект: ").append(safeProject.getName()).append('\n');
            log.append("Android API: ").append(android.os.Build.VERSION.SDK_INT).append('\n');
            log.append("AAPT2: ").append(aapt2.length()).append(" байт\n");
            log.append("ECJ DEX: ").append(ecjDex.length()).append(" байт\n");
            log.append("D8: ").append(d8Jar.length()).append(" байт\n");
            log.append("minSdk для D8: ").append(inputs.min).append("\n\n");

            work = Files.createTempDirectory(app.getCacheDir().toPath(), "dragon-apk-").toFile();
            stage="Библиотеки AAR";
            List<File> localJars=new ArrayList<>(inputs.jars);
            DragonAar aar=new DragonAar(inputs,work,log);
            File flatsDir = directory(work, "flats");
            File generatedJavaDir = directory(work, "generated-java");
            File classesDir = directory(work, "classes");
            File dexDir = directory(work, "dex");
            File resourceApk = new File(work, "resources.apk");

            stage = "AAPT2 compile"; progress("Компиляция ресурсов…");
            log.append("=== 1. AAPT2 COMPILE ===\n");
            List<File> resourceFiles = new ArrayList<File>();
            if (res.isDirectory()) {
                findFiles(res, resourceFiles, null, 0, MAX_FLAT_FILES);
            }
            long resourceBytes = 0;
            for (File file : resourceFiles) {
                resourceBytes += file.length();
                if (resourceBytes > MAX_RESOURCE_BYTES) {
                    throw new IOException("Ресурсы проекта превышают 250 МБ");
                }
            }
            log.append("Ресурсов: ").append(resourceFiles.size()).append('\n');
            cache.mark("Проверка");
            cache.inputs("res", res, resourceFiles);
            String toolStamp=DragonPatch.hash(aapt2);
            String flatKey = cache.key("aapt2-2:"+toolStamp);
            if (!resourceFiles.isEmpty() && !cache.restore(".flat", flatKey, flatsDir)) {
                java.util.Map<String,List<File>> groups=new java.util.TreeMap<>();
                for(File resource:resourceFiles){
                    String group=resource.getParentFile().getName();
                    if(!resource.getParentFile().getParentFile().equals(res)||!group.matches("[A-Za-z0-9_+.-]+"))
                        throw new IOException("Папка ресурсов: "+resource);
                    groups.computeIfAbsent(group,k->new ArrayList<>()).add(resource);
                }
                for(String group:groups.keySet()){
                    File part=Files.createTempDirectory(work.toPath(),"flats").toFile();
                    DragonStage bucket=new DragonStage(app.getCacheDir(),safeProject.getName()+"/res/"+group,log);
                    bucket.inputs(group,res,groups.get(group));
                    String stamp=bucket.key("res-group-v2:"+toolStamp);
                    if(!bucket.restore(".flat",stamp,part)){
                        for(int start=0;start<groups.get(group).size();start+=48){
                            List<String> args=new ArrayList<>();
                            Collections.addAll(args,aapt2.getAbsolutePath(),"compile","-o",part.getAbsolutePath());
                            for(File f:groups.get(group).subList(start,Math.min(start+48,groups.get(group).size())))
                                args.add(f.getAbsolutePath());
                            execAapt(args,work,new File(work,"aapt-compile.log"),log);
                        }
                        bucket.save(".flat",stamp,part);
                    }
                    for(File f:part.listFiles())Files.move(f.toPath(),new File(flatsDir,f.getName()).toPath());
                }
                cache.save(".flat", flatKey, flatsDir);
            } else if (resourceFiles.isEmpty()) {
                log.append("Нет XML/других ресурсов: компиляция пропущена\n");
            }
            List<File> flats = new ArrayList<File>();
            findFiles(flatsDir, flats, ".flat", 0, MAX_FLAT_FILES);
            sortFiles(flats);
            log.append("Создано .flat: ").append(flats.size()).append("\n\n");

            cache.mark("AAPT2 compile");
            stage = "AAPT2 link"; progress("Связывание ресурсов…");
            log.append("=== 2. AAPT2 LINK ===\n");
            List<String> link = new ArrayList<String>();
            Collections.addAll(link, aapt2.getAbsolutePath(), "link", "-o",
                    resourceApk.getAbsolutePath(), "-I", androidJar.getAbsolutePath(),
                    "--manifest", manifest.getAbsolutePath(), "--java",
                    generatedJavaDir.getAbsolutePath());
            Collections.addAll(link,"--min-sdk-version",Integer.toString(inputs.min));
            if(inputs.target>0) Collections.addAll(link,"--target-sdk-version",Integer.toString(inputs.target));
            DragonVersion.link(link,versionCode);
            if (module) link.add("--proto-format");
            aar.link(link,aapt2,work,flats,log);
            {
                File assets = new File(safeProject, "app/src/main/assets");
                if (assets.exists()) {
                    requirePathInsideProject(safeProject, assets);
                    if (!assets.isDirectory()) throw new IOException("Недопустимая папка assets");
                    List<File> checked = new ArrayList<File>();
                    findFiles(assets, checked, null, 0, MAX_FLAT_FILES);
                    for (File asset : checked) {
                        resourceBytes += asset.length();
                        if (resourceBytes > MAX_RESOURCE_BYTES) throw new IOException("Ресурсы и assets превышают лимит");
                    }
                    Collections.addAll(link, "-A", assets.getAbsolutePath());
                }
            }
            execAapt(link, work, new File(work, "aapt-link.log"), log);
            if (!module) checkResourceApk(resourceApk);
            log.append("resources.apk: ").append(resourceApk.length()).append(" байт\n\n");

            cache.mark("AAPT2 link");
            stage = "Компиляция Java (ECJ)"; progress("Компиляция Java…");
            log.append("=== 3. ECJ: JAVA -> CLASS ===\n");
            List<File> sources = new ArrayList<File>();
            findFiles(src, sources, ".java", 0, MAX_JAVA_SOURCES);
            findFiles(generatedJavaDir, sources, ".java", 0, MAX_JAVA_SOURCES);
            if (sources.isEmpty()) throw new IOException("Не найдено ни одного Java-файла");
            sortFiles(sources);
            log.append("Исходников Java (включая R.java): ").append(sources.size()).append('\n');
            String toolKey=cache.key("java8-g-source-lambda-v2",androidJar,ecjDex,d8Jar);
            cache.inputs("generated",generatedJavaDir,sourcesUnder(generatedJavaDir,sources));
            cache.inputs("jars",safeProject,localJars);
            cache.inputs("aars",safeProject,inputs.aars);
            String javaKey=cache.key(toolKey);
            cache.inputs("java",src,sourcesUnder(src,sources));
            String dexKey=cache.key(javaKey+"-"+inputs.min+"-"+inputs.mode+"-r8-v2-"+inputs.roots);
            cache.mark("Проверка исходников и инструментов");
            if (!cache.restore(".dex",dexKey,dexDir)) {
                DragonMonitor.gate(app,log);
                final Context ctx=app;
                new DragonIncremental(cache,javaKey,src,sources,classesDir,log,(batch,out,report)->
                    compileJava(ctx,ecjDex,androidJar,out,batch,inputs,report,toolKey)).compile();
                List<File> classes = new ArrayList<File>();
                findFiles(classesDir, classes, ".class", 0, MAX_JAVA_SOURCES * 6);
                if (classes.isEmpty()) throw new IOException("ECJ не создал CLASS-файлы");
                sortFiles(classes);
                log.append("Файлов .class: ").append(classes.size()).append("\n\n");

                cache.mark("ECJ");
                stage = "Компиляция DEX ("+inputs.compiler()+")"; progress("Создание DEX…");
                log.append("=== 4. D8: CLASS -> DEX ===\n");
                DragonMonitor.gate(app,log);
                compileDex(app, tools, androidJar, dexDir, classes, inputs, log,toolKey);
                cache.mark(inputs.compiler());
                requireDexFile(new File(dexDir,"classes.dex"));
                cache.save(".dex",dexKey,dexDir);
            }
            File[] dexFiles=dexDir.listFiles();
            if(dexFiles==null || dexFiles.length==0 || dexFiles.length>1024) throw new IOException("Состав DEX");
            if(inputs.min<21 && dexFiles.length>1) throw new IOException("MultiDex до API 21 требует загрузчика");
            for(int i=1;i<=dexFiles.length;i++) {
                File part=new File(dexDir,i==1?"classes.dex":"classes"+i+".dex");
                requireDexFile(part);
                dexFiles[i-1]=part;
            }
            log.append("Файлов DEX: ").append(dexFiles.length).append('\n');
            File dex = dexFiles[0];
            requireDexFile(dex);
            log.append("classes.dex: ").append(dex.length()).append(" байт\n\n");

            stage = "Упаковка неподписанного APK"; progress("Упаковка APK…");
            log.append("=== 5. APK PACKAGING ===\n");
            File outputDir = new File(new File(app.getFilesDir(), "build-output"), safeProject.getName());
            if (!outputDir.isDirectory() && !outputDir.mkdirs()) {
                throw new IOException("Не удалось создать build-output/" + safeProject.getName());
            }
            if (Files.isSymbolicLink(outputDir.toPath())) {
                throw new IOException("Недопустимый путь результатов: символическая ссылка");
            }
            if (module) {
                stage = "Упаковка базового модуля"; progress("Подготовка модуля…");
                File result = DragonAabModuleBuilder.pack(resourceApk, dexDir, outputDir, inputs.libs);
                cache.mark("Модуль AAB");
                log.append("Готов базовый модуль: ").append(result.getName());
                return new Result(true, stage, log.toString(), result);
            }
            File pending = File.createTempFile(".dragon-unsigned-", ".apk", outputDir);
            try {
                packageUnsigned(resourceApk, dexFiles, inputs.libs, pending);
                verifyUnsigned(pending);
                try(ZipFile zip=new ZipFile(pending)) {
                    java.util.Map<String,Long> sizes=new java.util.TreeMap<>();
                    Enumeration<? extends ZipEntry> it=zip.entries();
                    while(it.hasMoreElements()) {
                        ZipEntry entry=it.nextElement();
                        String name=entry.getName();
                        String group=name.endsWith(".dex")?"DEX":name.contains("/")?name.substring(0,name.indexOf('/')):"прочее";
                        sizes.put(group,sizes.getOrDefault(group,0L)+entry.getCompressedSize());
                    }
                    log.append("Размеры записей APK в байтах: ").append(sizes).append('\n');
                }
                cache.mark("Упаковка и проверка APK");
                unsigned = new File(outputDir, safeProject.getName() + "-unsigned.apk");
                if (Files.isSymbolicLink(unsigned.toPath())) {
                    throw new IOException("Символическая ссылка в целевом APK");
                }
                Files.move(pending.toPath(), unsigned.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(pending.toPath());
            }
            log.append("Готовый файл: ").append(unsigned.getAbsolutePath()).append('\n');
            log.append("Размер: ").append(unsigned.length()).append(" байт\n\n");
            log.append("УСПЕХ: ресурсный APK + classes.dex упакованы.\n");
            log.append("Промежуточный APK без подписи. Для установки используйте подписанный результат.\n");
            log.append("Ожидается подпись и проверка результата.");
            return new Result(true, "Неподписанный APK создан", log.toString(), unsigned);
        } catch (InvocationTargetException error) {
            Throwable cause = error.getCause() == null ? error : error.getCause();
            log.append("\nОШИБКА [").append(stage).append("]: ").append(cause).append('\n');
            return new Result(false, stage, log.toString(), null);
        } catch (Exception | LinkageError error) {
            log.append("\nОШИБКА [").append(stage).append("]: ").append(error).append('\n');
            if (error.getCause() != null) log.append("Причина: ").append(error.getCause()).append('\n');
            return new Result(false, stage, log.toString(), null);
        } finally {
            if(gameTemp!=null)deleteWorkingTree(gameTemp,0);
            if (work != null) deleteWorkingTree(work, 0);
            DragonMonitor.limit.remove();
            BUSY.set(false);
        }
    }

    private static List<File> sourcesUnder(File dir,List<File> all) {
        List<File> selected=new ArrayList<>();
        for(File f:all) if(f.toPath().startsWith(dir.toPath())) selected.add(f);
        return selected;
    }

    private static File checkedProject(Context context, File input) throws IOException {
        File root = new File(context.getFilesDir(), "projects").getCanonicalFile();
        File project = input.getCanonicalFile();
        if (!root.equals(project.getParentFile()) || !project.isDirectory()
                || Files.isSymbolicLink(input.toPath())) {
            throw new IOException("Проект должен находиться непосредственно в каталоге Dragon/projects");
        }
        return project;
    }

    /** Reject symlinks in ancestors as well as traversal beyond the project. */
    private static void requirePathInsideProject(File root, File target) throws IOException {
        String prefix = root.getCanonicalPath() + File.separator;
        if (!target.getCanonicalPath().startsWith(prefix)) {
            throw new IOException("Путь за пределами проекта: " + target);
        }
        File cursor = target.getAbsoluteFile();
        while (cursor != null && !cursor.equals(root)) {
            if (Files.isSymbolicLink(cursor.toPath())) {
                throw new IOException("Символическая ссылка в пути: " + cursor);
            }
            cursor = cursor.getParentFile();
        }
    }

    private static void requireFile(File file, String name) throws IOException {
        if (!file.isFile() || file.length() == 0 || Files.isSymbolicLink(file.toPath())) {
            throw new IOException("Не найден инструмент: " + name + " (" + file + ")");
        }
    }

    private static void requireDexEntry(File file, String name) throws IOException {
        try (ZipFile zip = new ZipFile(file)) {
            ZipEntry dex = zip.getEntry("classes.dex");
            if (dex == null || dex.isDirectory() || dex.getSize() < 8) {
                throw new IOException(name + " не содержит рабочий classes.dex");
            }
        }
    }

    private static File directory(File parent, String name) throws IOException {
        File directory = new File(parent, name);
        if (!directory.mkdirs() && !directory.isDirectory()) {
            throw new IOException("Не удалось создать папку " + directory);
        }
        return directory;
    }

    private static void findFiles(File parent, List<File> output, String extension,
                                  int depth, int maxFiles) throws IOException {
        if (depth > MAX_DEPTH) throw new IOException("Слишком большая глубина каталогов");
        if (Files.isSymbolicLink(parent.toPath())) {
            throw new IOException("Символическая ссылка в проекте: " + parent);
        }
        if (parent.isDirectory()) {
            File[] files = parent.listFiles();
            if (files == null) throw new IOException("Каталог недоступен: " + parent);
            for (File file : files) findFiles(file, output, extension, depth + 1, maxFiles);
        } else if (parent.isFile() && (extension == null || parent.getName().endsWith(extension))) {
            if (output.size() >= maxFiles) {
                throw new IOException("Превышен предел файлов: " + maxFiles);
            }
            output.add(parent);
        }
    }

    private static void sortFiles(List<File> files) {
        Collections.sort(files, new Comparator<File>() {
            @Override public int compare(File a, File b) {
                return a.getAbsolutePath().compareTo(b.getAbsolutePath());
            }
        });
    }

    static void execAapt(List<String> args, File directory, File transcript,
                                 StringBuilder log) throws IOException, InterruptedException {
        ProcessBuilder builder = new ProcessBuilder(args);
        builder.directory(directory);
        builder.redirectErrorStream(true);
        builder.redirectOutput(transcript);
        Process process = builder.start();
        boolean finished;
        try {
            finished = process.waitFor(AAPT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                throw new IOException("AAPT2 превысил время ожидания (" + AAPT_TIMEOUT_SECONDS + " с)");
            }
        } catch (InterruptedException error) {
            process.destroyForcibly();
            throw error;
        }
        int code = process.exitValue();
        log.append("AAPT2 exit code: ").append(code).append('\n');
        appendLogFile(transcript, log, 12000);
        if (code != 0) throw new IOException("AAPT2 завершился с кодом " + code);
    }

    private static void appendLogFile(File file, StringBuilder dest, int maxChars) throws IOException {
        if (!file.isFile()) return;
        try (InputStream in = new BufferedInputStream(new FileInputStream(file))) {
            byte[] bytes = new byte[8192];
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            int n;
            while ((n = in.read(bytes)) != -1 && output.size() < maxChars) {
                output.write(bytes, 0, Math.min(n, maxChars - output.size()));
            }
            if (output.size() > 0) dest.append(new String(output.toByteArray(), StandardCharsets.UTF_8)).append('\n');
            if (file.length() > maxChars) dest.append("... лог обрезан ...\n");
        }
    }

    private static void checkResourceApk(File resourceApk) throws IOException {
        if (!resourceApk.isFile() || resourceApk.length() < 100) {
            throw new IOException("AAPT2 не создал resources.apk");
        }
        try (ZipFile zip = new ZipFile(resourceApk)) {
            if (zip.getEntry("AndroidManifest.xml") == null) {
                throw new IOException("В resources.apk отсутствует AndroidManifest.xml");
            }
            if (zip.getEntry("resources.arsc") == null) {
                throw new IOException("В resources.apk отсутствует resources.arsc");
            }
        }
    }

    private static String quote(File file) {
        return "\"" + file.getAbsolutePath().replace("\"", "") + "\"";
    }

    private static final java.util.Map<String,java.lang.ref.WeakReference<ClassLoader>> loaders=new java.util.HashMap<>();
    private static String loadedVersion="";
    private static synchronized ClassLoader compilerLoader(Context app,File archive,String version) {
        if(!loadedVersion.equals(version)) {loaders.clear();loadedVersion=version;}
        String path=archive.getAbsolutePath();
        java.lang.ref.WeakReference<ClassLoader> ref=loaders.get(path);
        ClassLoader loader=ref==null?null:ref.get();
        if(loader==null) {
            loader=new DexClassLoader(path,app.getCodeCacheDir().getAbsolutePath(),null,app.getClassLoader());
            loaders.put(path,new java.lang.ref.WeakReference<>(loader));
        }
        return loader;
    }

    private static void compileJava(Context app, File ecjArchive, File androidJar, File outputDir,
                                    List<File> sources, DragonInputs inputs, StringBuilder log,String toolKey)
            throws Exception {
        runEcj(compilerLoader(app,ecjArchive,toolKey),androidJar,outputDir,sources,inputs,log);
    }

    static void runEcj(ClassLoader loader,File androidJar,File outputDir,List<File> sources,
                       DragonInputs inputs,StringBuilder log) throws Exception {
        Class<?> batch = loader.loadClass("org.eclipse.jdt.core.compiler.batch.BatchCompiler");
        Method compile = null;
        for (Method method : batch.getMethods()) {
            Class<?>[] types = method.getParameterTypes();
            if (method.getName().equals("compile") && Modifier.isStatic(method.getModifiers())
                    && types.length == 4 && types[0] == String.class
                    && types[1] == PrintWriter.class && types[2] == PrintWriter.class) {
                compile = method;
                break;
            }
        }
        if (compile == null) throw new NoSuchMethodException("BatchCompiler.compile(...)");
        StringBuilder args = new StringBuilder("-source 8 -target 8 -g:lines,source -proc:none -encoding UTF-8 -classpath ");
        args.append('"').append(androidJar.getAbsolutePath());
        File symbols=DragonLambda.symbols(androidJar,outputDir.getParentFile());
        if(symbols!=null)args.append(File.pathSeparator).append(symbols.getAbsolutePath());
        args.append(File.pathSeparator).append(outputDir.getAbsolutePath());
        for(File jar:inputs.jars) args.append(File.pathSeparator).append(jar.getAbsolutePath());
        args.append('"').append(" -d ").append(quote(outputDir));
        int ordinal=0;
        for(File source:sources) {
            File normalized=DragonHealth.withoutBom(source,outputDir.getParentFile(),ordinal++);
            if(normalized!=source)log.append("UTF-8 BOM удалён в рабочей копии: ").append(source.getName()).append('\n');
            args.append(' ').append(quote(normalized));
        }
        DragonDiagnostics stdout = new DragonDiagnostics();
        DragonDiagnostics stderr = new DragonDiagnostics();
        PrintWriter out = new PrintWriter(stdout, true);
        PrintWriter err = new PrintWriter(stderr, true);
        Object ok = compile.invoke(null, args.toString(), out, err, null);
        out.flush();
        err.flush();
        stdout.appendTo(log,"ECJ stdout:\n");
        stderr.appendTo(log,"ECJ diagnostics:\n");
        log.append("ECJ result: ").append(ok).append('\n');
        if (!Boolean.TRUE.equals(ok)) throw new IOException("ECJ завершил компиляцию с ошибкой");
    }

    private static void compileDex(Context context, File tools, File androidJar, File outputDir,
                                   List<File> classes, DragonInputs inputs, StringBuilder log,String toolKey)
            throws Exception {
        ClassLoader loader = context.getClassLoader();
        String engine=inputs.compiler();
        Class<?> d8;
        try {
            d8 = loader.loadClass("com.android.tools.r8."+engine);
            log.append(engine).append(": встроенный класс приложения\n");
        } catch (ClassNotFoundException ignored) {
            File jar = new File(tools, "d8.jar");
            requireDexEntry(jar, "d8.jar");
            loader=compilerLoader(context,jar,toolKey);
            d8 = loader.loadClass("com.android.tools.r8."+engine);
            log.append(engine).append(": загружен из build-tools/d8.jar\n");
        }
        runDex(loader,d8,androidJar,outputDir,classes,inputs,log);
    }

    static void runDex(ClassLoader loader,Class<?> d8,File androidJar,File outputDir,
                       List<File> classes,DragonInputs inputs,StringBuilder log) throws Exception {
        Class<?> command = loader.loadClass("com.android.tools.r8."+inputs.compiler()+"Command");
        Class<?> origin = loader.loadClass("com.android.tools.r8.origin.Origin");
        ArrayList<String> args = new ArrayList<String>();
        Collections.addAll(args, "--min-api", Integer.toString(inputs.min),
                "--lib", androidJar.getAbsolutePath(),
                "--output", outputDir.getAbsolutePath());
        Runtime vm=Runtime.getRuntime();
        int workers=Math.max(1,Math.min(vm.availableProcessors(),vm.maxMemory()<384L*1024*1024?1:vm.maxMemory()<768L*1024*1024?2:4));
        Integer cap=DragonMonitor.limit.get();
        if(cap!=null) workers=Math.min(cap,workers);
        log.append("Потоков DEX: ").append(workers).append('\n');
        Collections.addAll(args,"--thread-count",Integer.toString(workers),
                           inputs.mode.equals("debug")?"--debug":"--release");
        if(inputs.mode.equals("r8")) {
            File rules=new File(outputDir.getParentFile(),"dragon-keep.pro");
            String keep=inputs.rules();
            Files.write(rules.toPath(),keep.getBytes(StandardCharsets.UTF_8));
            Collections.addAll(args,"--pg-conf",rules.getAbsolutePath());
        }
        for (File file : classes) args.add(file.getAbsolutePath());
        for(File jar:inputs.jars) args.add(jar.getAbsolutePath());
        Method parse = command.getMethod("parse", String[].class, origin);
        Object unknown = origin.getMethod("unknown").invoke(null);
        Object builder = parse.invoke(null, (Object) args.toArray(new String[0]), unknown);
        Object options = parse.getReturnType().getMethod("build").invoke(builder);
        d8.getMethod("run", command).invoke(null, options);
        log.append(inputs.compiler()).append(": успешно завершил компиляцию\n");
    }

    private static void requireDexFile(File dex) throws IOException {
        requireFile(dex, "classes.dex");
        try (InputStream in = new FileInputStream(dex)) {
            byte[] magic = new byte[8];
            if (in.read(magic) != 8 || magic[0] != 'd' || magic[1] != 'e'
                    || magic[2] != 'x' || magic[3] != '\n' || magic[7] != 0) {
                throw new IOException("Некорректная сигнатура classes.dex");
            }
        }
    }

    static void packageUnsigned(File resourceApk, File[] dexFiles, java.util.Map<String,File> libs, File result)
            throws IOException {
        try (ZipFile input = new ZipFile(resourceApk);
             CountingOutputStream count = new CountingOutputStream(
                     new BufferedOutputStream(new FileOutputStream(result)));
             ZipOutputStream out = new ZipOutputStream(count)) {
            Set<String> names = new HashSet<String>();
            Enumeration<? extends ZipEntry> entries = input.entries();
            int entryCount = 0;
            long totalBytes = 0;
            byte[] buffer = new byte[65536];
            while (entries.hasMoreElements()) {
                if (++entryCount > MAX_ZIP_ENTRIES) throw new IOException("Слишком много APK-записей");
                ZipEntry old = entries.nextElement();
                if (old.isDirectory()) continue;
                String name = old.getName();
                if (name.matches("classes[0-9]*[.]dex") || name.startsWith("lib/") || !safeZipPath(name) || !names.add(name)) {
                    throw new IOException("Небезопасный или повторный путь в ресурсе APK: " + name);
                }
                if (old.getSize() < 0 || old.getSize() > MAX_ZIP_BYTES || old.getCrc() < 0) {
                    throw new IOException("Некорректные метаданные ZIP: " + name);
                }
                totalBytes += old.getSize();
                if (totalBytes > MAX_ZIP_BYTES) throw new IOException("APK превысил ограничение 350 МБ");
                ZipEntry next = new ZipEntry(name);
                if (old.getTime() > 0) next.setTime(old.getTime());
                if (old.getMethod() == ZipEntry.STORED || "resources.arsc".equals(name)) {
                    next.setMethod(ZipEntry.STORED);
                    next.setSize(old.getSize());
                    next.setCompressedSize(old.getSize());
                    next.setCrc(old.getCrc());
                    align(next, count.bytes(),4);
                } else {
                    next.setMethod(ZipEntry.DEFLATED);
                }
                out.putNextEntry(next);
                try (InputStream stream = input.getInputStream(old)) {
                    int n;
                    long written = 0;
                    while ((n = stream.read(buffer)) != -1) {
                        out.write(buffer, 0, n);
                        written += n;
                        if (written > MAX_ZIP_BYTES) throw new IOException("Слишком большая запись " + name);
                    }
                }
                out.closeEntry();
            }
            java.util.Map<String,File> payload=new java.util.LinkedHashMap<>(libs);
            for(File dex:dexFiles) payload.put(dex.getName(),dex);
            for(java.util.Map.Entry<String,File> item:payload.entrySet()) {
                File file=item.getValue();
                String name=item.getKey();
                if(!safeZipPath(name) || !names.add(name) || ++entryCount>MAX_ZIP_ENTRIES ||
                   (totalBytes+=file.length())>MAX_ZIP_BYTES) throw new IOException("Лимит или дубликат: "+name);
                ZipEntry entry=new ZipEntry(name);
                if(name.startsWith("lib/")) {
                    java.util.zip.CRC32 crc=new java.util.zip.CRC32();
                    try(InputStream stream=new FileInputStream(file)) {
                        int n;
                        while((n=stream.read(buffer))!=-1) crc.update(buffer,0,n);
                    }
                    entry.setMethod(ZipEntry.STORED);
                    entry.setSize(file.length());
                    entry.setCompressedSize(file.length());
                    entry.setCrc(crc.getValue());
                    align(entry,count.bytes(),16384);
                }
                out.putNextEntry(entry);
                try(InputStream stream=new FileInputStream(file)) {
                    int n;
                    while((n=stream.read(buffer))!=-1) out.write(buffer,0,n);
                }
                out.closeEntry();
            }
        }
    }

    /** Use Android zipalign's documented 0xD935 extra-field ID for stored entries. */
    private static void align(ZipEntry entry, long offset,int alignment) {
        byte[] fileName = entry.getName().getBytes(StandardCharsets.UTF_8);
        // ZIP local file header: 30 bytes + UTF-8 name + this extra field.
        int padding=(int)((alignment-((offset+30+fileName.length+6)%alignment))%alignment);
        byte[] extra=new byte[6+padding];
        extra[0]=0x35;
        extra[1]=(byte)0xd9;
        extra[2]=(byte)(padding+2);
        extra[3]=(byte)((padding+2)>>>8);
        extra[4]=(byte)alignment;
        extra[5]=(byte)(alignment>>>8);
        entry.setExtra(extra);
    }

    private static boolean safeZipPath(String name) {
        if (name == null || name.length() == 0 || name.startsWith("/") || name.contains("\\")
                || name.contains(":") || name.indexOf('\0') >= 0) return false;
        String[] segments = name.split("/", -1);
        for (String part : segments) {
            if (part.isEmpty() || part.equals("..") || part.equals(".")) return false;
        }
        return true;
    }

    private static void verifyUnsigned(File file) throws IOException {
        try (ZipFile zip = new ZipFile(file)) {
            if (zip.getEntry("AndroidManifest.xml") == null
                    || zip.getEntry("resources.arsc") == null
                    || zip.getEntry("classes.dex") == null) {
                throw new IOException("В APK нет обязательных элементов: manifest, resources, dex");
            }
            try (InputStream dex = zip.getInputStream(zip.getEntry("classes.dex"))) {
                byte[] magic = new byte[4];
                if (dex.read(magic) != 4 || magic[0] != 'd' || magic[1] != 'e'
                        || magic[2] != 'x' || magic[3] != '\n') {
                    throw new IOException("classes.dex внутри APK повреждён");
                }
            }
        }
    }

    private static void deleteWorkingTree(File file, int depth) {
        if (depth > MAX_DEPTH || file == null || Files.isSymbolicLink(file.toPath())) return;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) for (File child : children) deleteWorkingTree(child, depth + 1);
        }
        file.delete();
    }

    private static final class CountingOutputStream extends OutputStream {
        private final OutputStream output;
        private long length;
        CountingOutputStream(OutputStream output) { this.output = output; }
        long bytes() { return length; }
        @Override public void write(int value) throws IOException {
            output.write(value);
            length++;
        }
        @Override public void write(byte[] bytes, int offset, int amount) throws IOException {
            output.write(bytes, offset, amount);
            length += amount;
        }
        @Override public void flush() throws IOException { output.flush(); }
        @Override public void close() throws IOException { output.close(); }
    }
}
