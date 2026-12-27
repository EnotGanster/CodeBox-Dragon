package com.example.codeboxtest;

import android.content.Context;
import dalvik.system.DexClassLoader;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.security.KeyStore;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * CodeBox Dragon: genuine Bundletool 1.18.2 validation, running from an
 * Android DEX runtime installed in build-tools/bundletool.jar.
 *
 * Does not build, sign, rewrite or delete any user AAB. Use off the UI thread.
 * A successful validation is a bundle format check, not Google Play approval.
 */
public final class DragonBundletoolValidator {
    private static final String RUNTIME_NAME = "bundletool.jar";
    private static final String KEY_ALIAS = "CodeBox_Dragon_Local_AAB_v1";
    private static final long MAX_BUNDLE_BYTES = 500L * 1024L * 1024L;
    private static final long MAX_RUNTIME_BYTES = 100L * 1024L * 1024L;
    private static final int DEX_COUNT = 12;
    private static final String RUNTIME_SHA256 =
            "8ed9cbff8b89d9d8026fb72753120c63a48691abdee82e92272ddba8f0fa8e5f";

    public static final class Result {
        public final boolean success;
        public final String details;
        Result(boolean success, String details) {
            this.success = success;
            this.details = details;
        }
    }

    private DragonBundletoolValidator() { }

    /** Validates the signed AAB of a single project, without touching its contents. */
    public static synchronized Result validate(Context context, File project) {
        StringBuilder log = new StringBuilder("CODEBOX DRAGON — BUNDLETOOL VALIDATION\n\n");
        try {
            if (context == null || project == null) throw new IOException("Не задан проект");
            Context app = context.getApplicationContext();
            if (app == null) app = context;
            String name = project.getName();
            if (!name.matches("[A-Za-z][A-Za-z0-9_]{0,49}")) {
                throw new IOException("Некорректное имя проекта");
            }
            File outputBase = new File(app.getFilesDir(), "build-output").getCanonicalFile();
            File projectOutput = new File(outputBase, name);
            if (Files.isSymbolicLink(projectOutput.toPath())
                    || !projectOutput.getCanonicalFile().getParentFile().equals(outputBase)) {
                throw new IOException("Небезопасный каталог результата");
            }
            File bundle = new File(projectOutput, name + "-signed.aab");
            if (Files.isSymbolicLink(bundle.toPath())
                    || !bundle.getCanonicalFile().getParentFile().equals(projectOutput.getCanonicalFile())) {
                throw new IOException("Недопустимый путь AAB");
            }
            if (!bundle.isFile() || bundle.length() < 500 || bundle.length() > MAX_BUNDLE_BYTES) {
                throw new IOException("Не найден подписанный AAB. Сначала нажмите «СОБРАТЬ AAB».");
            }
            log.append("Проект: ").append(name).append('\n');
            log.append("AAB: ").append(bundle.getAbsolutePath()).append('\n');
            log.append("Размер: ").append(bundle.length()).append(" байт\n");

            // Independently verify every signed data entry before Bundletool sees it.
            verifyJarSignature(app, bundle);
            log.append("JAR/CMS подпись: OK\n\n");

            File runtime = new File(new File(app.getFilesDir(), "build-tools"), RUNTIME_NAME);
            if (!runtime.isFile() || runtime.length() < 1000000
                    || runtime.length() > MAX_RUNTIME_BYTES || Files.isSymbolicLink(runtime.toPath())) {
                throw new IOException("Android-версия Bundletool не установлена. "
                        + "В Настройках выберите ZIP инструментов с bundletool.jar.");
            }
            verifyDexRuntime(runtime);
            log.append("Bundletool DEX: ").append(runtime.length()).append(" байт\n");
            log.append("Версия исходного Bundletool: 1.18.2\n");
            log.append("DEX: ").append(DEX_COUNT).append(" файлов\n");
            log.append("Контрольная сумма runtime: OK\n\n");

            // Bundletool's public command API avoids BundleToolMain.main():
            // its CLI entry point may call System.exit(), which would kill Dragon.
            File dexCache = new File(app.getCodeCacheDir(), "dragon-bundletool");
            if (!dexCache.isDirectory() && !dexCache.mkdirs()) {
                throw new IOException("Не создан каталог кэша загрузчика");
            }
            DexClassLoader loader = new DexClassLoader(runtime.getAbsolutePath(),
                    dexCache.getAbsolutePath(), null, app.getClassLoader());
            Class<?> commandType = loader.loadClass(
                    "com.android.tools.build.bundletool.commands.ValidateBundleCommand");
            Class<?> builderType = loader.loadClass(
                    "com.android.tools.build.bundletool.commands.ValidateBundleCommand$Builder");
            Object builder = commandType.getMethod("builder").invoke(null);
            Path path = bundle.toPath();
            builderType.getMethod("setBundlePath", Path.class).invoke(builder, path);
            builderType.getMethod("setPrintOutput", boolean.class).invoke(builder, false);
            Object command = builderType.getMethod("build").invoke(builder);
            log.append("=== ОФИЦИАЛЬНЫЙ BUNDLETOOL VALIDATE ===\n");
            long started = System.currentTimeMillis();
            commandType.getMethod("execute").invoke(command);
            log.append("Выполнено за ").append(System.currentTimeMillis() - started).append(" мс\n");
            log.append("Bundletool validate: OK\n");
            log.append("\nУСПЕХ: настоящий Bundletool принял AAB.\n");
            log.append("Это проверка формата, НЕ подтверждение соответствия правилам Google Play.");
            return new Result(true, log.toString());
        } catch (Throwable problem) {
            Throwable cause = problem;
            for (int depth = 0; depth < 8; depth++) {
                if (cause instanceof InvocationTargetException
                        && ((InvocationTargetException) cause).getTargetException() != null) {
                    cause = ((InvocationTargetException) cause).getTargetException();
                } else if (cause.getCause() != null && cause.getCause() != cause) {
                    cause = cause.getCause();
                } else {
                    break;
                }
            }
            log.append("\nОШИБКА: ").append(cause.getClass().getName());
            if (cause.getMessage() != null) log.append(": ").append(cause.getMessage());
            log.append("\nBundletool validate: НЕ ПОДТВЕРЖДЁН\n");
            if (cause instanceof NoClassDefFoundError || cause instanceof VerifyError
                    || cause instanceof LinkageError) {
                log.append("Совместимость DEX Bundletool с Android требует исправления.\n");
            }
            return new Result(false, log.toString());
        }
    }

    private static void verifyDexRuntime(File runtime) throws Exception {
        String actual = sha256(runtime);
        if (!RUNTIME_SHA256.equals(actual)) {
            throw new IOException("Неизвестная версия Bundletool DEX. SHA-256: " + actual);
        }
        try (ZipFile zip = new ZipFile(runtime)) {
            for (int i = 1; i <= DEX_COUNT; i++) {
                String name = i == 1 ? "classes.dex" : "classes" + i + ".dex";
                ZipEntry entry = zip.getEntry(name);
                if (entry == null || entry.getSize() < 100) {
                    throw new IOException("В Bundletool отсутствует " + name);
                }
                try (InputStream input = zip.getInputStream(entry)) {
                    byte[] magic = new byte[8];
                    int read = 0;
                    while (read < 8) {
                        int n = input.read(magic, read, 8 - read);
                        if (n < 0) throw new IOException("Повреждён " + name);
                        read += n;
                    }
                    if (magic[0] != 'd' || magic[1] != 'e' || magic[2] != 'x'
                            || magic[3] != '\n' || magic[7] != 0) {
                        throw new IOException("Неверная сигнатура " + name);
                    }
                }
            }
        }
    }

    private static void verifyJarSignature(Context context, File bundle) throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        Certificate certificate = ks.getCertificate(KEY_ALIAS);
        if (!(certificate instanceof X509Certificate)) {
            throw new IOException("Не найден сертификат AAB в AndroidKeyStore");
        }
        byte[] expected = certificate.getEncoded();
        Set<String> required = new HashSet<String>(Arrays.asList(
                "BundleConfig.pb", "base/manifest/AndroidManifest.xml", "base/resources.pb",
                "base/dex/classes.dex"));
        byte[] buffer = new byte[16384];
        try (JarFile jar = new JarFile(bundle, true)) {
            Enumeration<JarEntry> all = jar.entries();
            int signed = 0;
            while (all.hasMoreElements()) {
                JarEntry entry = all.nextElement();
                String name = entry.getName();
                if (entry.isDirectory() || name.startsWith("META-INF/")) continue;
                try (InputStream input = jar.getInputStream(entry)) {
                    while (input.read(buffer) != -1) { /* JAR verifier checks stream */ }
                }
                Certificate[] certs = entry.getCertificates();
                boolean match = false;
                if (certs != null) {
                    for (Certificate c : certs) {
                        if (MessageDigest.isEqual(expected, c.getEncoded())) match = true;
                    }
                }
                if (!match) throw new IOException("Нет верной подписи записи AAB: " + name);
                required.remove(name);
                if (++signed > 25000) throw new IOException("Слишком много записей AAB");
            }
        }
        if (!required.isEmpty()) throw new IOException("В AAB отсутствуют обязательные файлы: " + required);
    }

    private static String sha256(File f) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] buffer = new byte[32768];
        try (InputStream input = new FileInputStream(f)) {
            int n;
            while ((n = input.read(buffer)) != -1) digest.update(buffer, 0, n);
        }
        char[] hex = "0123456789abcdef".toCharArray();
        byte[] sum = digest.digest();
        char[] out = new char[sum.length * 2];
        for (int i = 0; i < sum.length; i++) {
            int c = sum[i] & 255;
            out[2 * i] = hex[c >>> 4];
            out[2 * i + 1] = hex[c & 15];
        }
        return new String(out);
    }
}
