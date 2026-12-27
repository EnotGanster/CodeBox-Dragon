package com.example.codeboxtest;

import android.content.Context;
import dalvik.system.DexClassLoader;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.Key;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Stage 13: real Bundletool build-apks UNIVERSAL on Android.
 *
 * Runs on a worker thread. Bundletool assembles the UNSIGNED universal APK,
 * then the proven DragonApkV2Signer signs it with the existing AndroidKeyStore
 * key. This avoids incompatibilities between bundletool/apksig signing
 * algorithm selection and the restricted hardware-backed key. Verifies the
 * resulting APK independently with Bundletool's embedded apksig verifier.
 * Neither the AAB nor the proven Dragon APK builder is modified.
 */
public final class DragonBundletoolApksBuilder {
    private static final String APK_KEY_ALIAS = "CodeBox_Dragon_Local_APK_v1";
    private static final String RUNTIME_SHA256 =
            "8ed9cbff8b89d9d8026fb72753120c63a48691abdee82e92272ddba8f0fa8e5f";
    private static final long MAX_APKS_BYTES = 500L * 1024L * 1024L;
    private static final long MAX_APK_BYTES = 450L * 1024L * 1024L;
    private static final long MAX_BUNDLE_BYTES = 400L * 1024L * 1024L;

    public static final class Result {
        public final boolean success;
        public final File apkSet;
        public final File universalApk;
        public final String details;
        Result(boolean success, File apkSet, File universalApk, String details) {
            this.success = success;
            this.apkSet = apkSet;
            this.universalApk = universalApk;
            this.details = details;
        }
    }

    private DragonBundletoolApksBuilder() { }

    public static synchronized Result build(Context context, File project) {
        StringBuilder log = new StringBuilder("CODEBOX DRAGON — BUNDLETOOL BUILD-APKS\n\n");
        File temporaryApks = null;
        File temporaryApk = null;
        File signedTemporaryApk = null;
        try {
            if (context == null || project == null) throw new IOException("Не указан проект");
            Context app = context.getApplicationContext();
            if (app == null) app = context;
            String name = project.getName();
            if (!name.matches("[A-Za-z][A-Za-z0-9_]{0,49}")) {
                throw new IOException("Неверное имя проекта");
            }
            File projectRoot = new File(new File(app.getFilesDir(), "projects"), name);
            if (!project.getCanonicalFile().equals(projectRoot.getCanonicalFile())
                    || Files.isSymbolicLink(project.toPath())) {
                throw new IOException("Некорректный путь проекта");
            }
            File outputRoot = new File(app.getFilesDir(), "build-output").getCanonicalFile();
            File dir = new File(outputRoot, name);
            if (Files.isSymbolicLink(dir.toPath())
                    || !dir.getCanonicalFile().getParentFile().equals(outputRoot)
                    || !dir.isDirectory()) {
                throw new IOException("Каталог результата не найден или небезопасен");
            }
            File bundle = new File(dir, name + "-signed.aab");
            if (Files.isSymbolicLink(bundle.toPath()) || !bundle.isFile()
                    || bundle.length() < 500 || bundle.length() > MAX_BUNDLE_BYTES) {
                throw new IOException("Подписанный AAB не найден. Сначала соберите AAB.");
            }
            log.append("Проект: ").append(name).append('\n');
            log.append("AAB: ").append(bundle.length()).append(" байт\n");

            // This previously passed on the user's Android 12 phone:
            // real Bundletool validate + independent JAR/CMS certificate check.
            DragonBundletoolValidator.Result validation =
                    DragonBundletoolValidator.validate(app, project);
            if (!validation.success) {
                throw new IOException("Проверка AAB не пройдена:\n" + validation.details);
            }
            log.append("Bundletool validate: OK\n");

            File runtime = new File(new File(app.getFilesDir(), "build-tools"), "bundletool.jar");
            if (!runtime.isFile() || Files.isSymbolicLink(runtime.toPath())
                    || !RUNTIME_SHA256.equals(sha256(runtime))) {
                throw new IOException("Нужен проверенный Bundletool DEX из этапа 12");
            }
            File nativeAapt2 = null;
            if (app.getApplicationInfo() != null
                    && app.getApplicationInfo().nativeLibraryDir != null) {
                nativeAapt2 = new File(app.getApplicationInfo().nativeLibraryDir, "libaapt2.so");
            }
            File aapt2 = new File(new File(app.getFilesDir(), "build-tools"), "aapt2");
            if (!aapt2.isFile() || !aapt2.canExecute()) {
                if (nativeAapt2 != null && nativeAapt2.isFile() && nativeAapt2.canExecute()) {
                    aapt2 = nativeAapt2;
                } else {
                    throw new IOException("AAPT2 не найден или не исполняется");
                }
            }
            log.append("AAPT2: ").append(aapt2.getAbsolutePath()).append('\n');

            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            Key key = ks.getKey(APK_KEY_ALIAS, null);
            Certificate cert = ks.getCertificate(APK_KEY_ALIAS);
            if (!(key instanceof PrivateKey) || !(cert instanceof X509Certificate)) {
                throw new IOException("Ключ подписи APK отсутствует. Сначала соберите обычный APK в Dragon.");
            }
            X509Certificate signingCert = (X509Certificate) cert;
            log.append("Ключ подписи: ").append(APK_KEY_ALIAS).append('\n');
            log.append("Сертификат: ").append(hex(MessageDigest.getInstance("SHA-256")
                    .digest(signingCert.getEncoded()))).append("\n\n");

            File cache = new File(app.getCodeCacheDir(), "dragon-bundletool");
            if (!cache.isDirectory() && !cache.mkdirs()) {
                throw new IOException("Не удалось подготовить каталог DexClassLoader");
            }
            DexClassLoader loader = new DexClassLoader(runtime.getAbsolutePath(),
                    cache.getAbsolutePath(), null, app.getClassLoader());

            temporaryApks = File.createTempFile(".dragon-apks-", ".apks", dir);
            // This suffix is required by DragonApkV2Signer.sign().
            // Temporary files stay in the project's private build-output dir.
            temporaryApk = File.createTempFile(".dragon-universal-", "-unsigned.apk", dir);
            if (!temporaryApks.delete()) throw new IOException("Не удалось удалить временную заготовку APKS");

            log.append("=== BUNDLETOOL BUILD-APKS (UNIVERSAL) ===\n");
            Class<?> aaptType = loader.loadClass(
                    "com.android.tools.build.bundletool.androidtools.Aapt2Command");
            Object aaptCommand = aaptType.getMethod("createFromExecutablePath", Path.class)
                    .invoke(null, aapt2.toPath());
            // IMPORTANT: Never pass an AndroidKeyStore PrivateKey to Bundletool's
            // SigningConfiguration. On this Android 12 device it throws
            // android.security.KeyStoreException(-65530), even though Dragon's
            // SHA256withRSA/v2 signer works with the exact same key.
            // Bundletool performs only AAB -> unsigned universal.apk here.
            log.append("Bundletool: без подписи; подпись выполнит Dragon v2\n");

            Class<?> buildType = loader.loadClass(
                    "com.android.tools.build.bundletool.commands.BuildApksCommand");
            Class<?> builderType = loader.loadClass(
                    "com.android.tools.build.bundletool.commands.BuildApksCommand$Builder");
            Class<?> modeType = loader.loadClass(
                    "com.android.tools.build.bundletool.commands.BuildApksCommand$ApkBuildMode");
            Class<?> formatType = loader.loadClass(
                    "com.android.tools.build.bundletool.commands.BuildApksCommand$OutputFormat");
            Object builder = buildType.getMethod("builder").invoke(null);
            builderType.getMethod("setBundlePath", Path.class).invoke(builder, bundle.toPath());
            builderType.getMethod("setOutputFile", Path.class)
                    .invoke(builder, temporaryApks.toPath());
            builderType.getMethod("setOverwriteOutput", boolean.class).invoke(builder, true);
            builderType.getMethod("setApkBuildMode", modeType)
                    .invoke(builder, modeType.getField("UNIVERSAL").get(null));
            builderType.getMethod("setOutputFormat", formatType)
                    .invoke(builder, formatType.getField("APK_SET").get(null));
            builderType.getMethod("setAapt2Command", aaptType).invoke(builder, aaptCommand);
            Object command = builderType.getMethod("build").invoke(builder);
            long begin = System.currentTimeMillis();
            buildType.getMethod("execute").invoke(command);
            log.append("Bundletool build-apks (без подписи): OK (длительность ")
                    .append(System.currentTimeMillis() - begin).append(" мс)\n");

            if (!temporaryApks.isFile() || temporaryApks.length() < 300
                    || temporaryApks.length() > MAX_APKS_BYTES) {
                throw new IOException("Bundletool не создал корректный .apks");
            }
            try (ZipFile apks = new ZipFile(temporaryApks)) {
                ZipEntry universal = apks.getEntry("universal.apk");
                if (universal == null || universal.isDirectory()) {
                    throw new IOException("В .apks отсутствует universal.apk");
                }
                try (InputStream in = apks.getInputStream(universal);
                     FileOutputStream out = new FileOutputStream(temporaryApk, false)) {
                    copyBounded(in, out, MAX_APK_BYTES);
                    out.getFD().sync();
                }
            }
            log.append("APKS: ").append(temporaryApks.length()).append(" байт\n");
            log.append("Universal APK: ").append(temporaryApk.length()).append(" байт\n");
            try (ZipFile apk = new ZipFile(temporaryApk)) {
                if (apk.getEntry("AndroidManifest.xml") == null
                        || apk.getEntry("classes.dex") == null) {
                    throw new IOException("В universal.apk отсутствует манифест или DEX");
                }
            }

            // Sign ONLY the extracted APK with the already proven Dragon signer.
            // AndroidKeyStore's private key remains in the system keystore;
            // no export, alias rotation, new key, or external signing binary.
            log.append("\n=== ПОДПИСЬ UNIVERSAL.APK (DRAGON v2) ===\n");
            DragonApkV2Signer.Result signing =
                    DragonApkV2Signer.sign(app, temporaryApk);
            if (!signing.success || signing.signedApk == null
                    || !signing.signedApk.isFile()) {
                throw new IOException("Dragon v2 не смог подписать universal.apk:\n"
                        + signing.details);
            }
            signedTemporaryApk = signing.signedApk;
            log.append("DragonApkV2Signer: OK\n");
            log.append("Подписанный universal.apk: ")
                    .append(signedTemporaryApk.length()).append(" байт\n");
            if (signedTemporaryApk.length() <= 0
                    || signedTemporaryApk.length() > MAX_APK_BYTES) {
                throw new IOException("Неверный размер подписанного universal.apk");
            }

            // Independent standard APK signature verification using the real
            // apksig library shipped with this same Bundletool DEX runtime.
            Class<?> verifierType = loader.loadClass("com.android.apksig.ApkVerifier");
            Class<?> verifierBuilder = loader.loadClass("com.android.apksig.ApkVerifier$Builder");
            Object vbuilder = verifierBuilder.getConstructor(File.class)
                    .newInstance(signedTemporaryApk);
            // Dragon targets Android 8+ (minSdk 26). This APK intentionally
            // uses signature scheme v2 only; apksig's default check can demand
            // v1 if a test manifest omits <uses-sdk> and thus defaults to API 1.
            // Verify the supported range instead of rejecting a valid Android
            // 12 APK for missing legacy Android 6 signatures.
            verifierBuilder.getMethod("setMinCheckedPlatformVersion", int.class)
                    .invoke(vbuilder, 26);
            Object verifier = verifierBuilder.getMethod("build").invoke(vbuilder);
            Object verifyResult = verifierType.getMethod("verify").invoke(verifier);
            Class<?> resultType = loader.loadClass("com.android.apksig.ApkVerifier$Result");
            if (!Boolean.TRUE.equals(resultType.getMethod("isVerified").invoke(verifyResult))) {
                throw new IOException("apksig не подтвердил подпись universal.apk: "
                        + resultType.getMethod("getErrors").invoke(verifyResult));
            }
            boolean v2 = Boolean.TRUE.equals(
                    resultType.getMethod("isVerifiedUsingV2Scheme").invoke(verifyResult));
            @SuppressWarnings("unchecked")
            List<X509Certificate> signerCerts = (List<X509Certificate>)
                    resultType.getMethod("getSignerCertificates").invoke(verifyResult);
            boolean signerMatches = false;
            if (signerCerts != null) {
                for (X509Certificate present : signerCerts) {
                    if (MessageDigest.isEqual(present.getEncoded(), signingCert.getEncoded())) {
                        signerMatches = true;
                    }
                }
            }
            if (!v2) throw new IOException("APK не имеет проверенной подписи v2");
            if (!signerMatches) throw new IOException("Сертификат APK не совпадает с ключом Dragon");
            log.append("apksig verification: OK (Android API 26+)\n");
            log.append("Подпись v2: ").append(v2 ? "ДА" : "НЕТ").append('\n');
            log.append("Сертификат AndroidKeyStore: СОВПАДАЕТ\n");

            // The .apks file still contains Bundletool's UNSIGNED universal.apk.
            // Never mislabel this archive as signed: only the standalone
            // exported universal APK is signed and installation-ready.
            File finalApks = new File(dir, name + "-bundletool-unsigned.apks");
            File finalApk = new File(dir, name + "-bundletool-universal.apk");
            checkOutput(dir, finalApks);
            checkOutput(dir, finalApk);
            moveReplacing(signedTemporaryApk, finalApk);
            signedTemporaryApk = null;
            moveReplacing(temporaryApks, finalApks);
            temporaryApks = null;
            // The extracted unsigned input is just an internal temporary file.
            if (!temporaryApk.delete()) {
                log.append("Предупреждение: временный unsigned APK будет очищен позже\n");
            }
            temporaryApk = null;
            log.append("\nГОТОВО: Bundletool создал APK, Dragon подписал его v2.\n");
            log.append("APKS (НЕ ПОДПИСАН, НЕ УСТАНАВЛИВАТЬ): ")
                    .append(finalApks.getAbsolutePath()).append('\n');
            log.append("APK (ПОДПИСАН): ")
                    .append(finalApk.getAbsolutePath()).append('\n');
            log.append("Тест выполнен на устройстве; установка и запуск этого APK ещё не проверены.");
            return new Result(true, finalApks, finalApk, log.toString());
        } catch (Throwable failure) {
            Throwable cause = failure;
            for (int i = 0; i < 10; i++) {
                if (cause instanceof InvocationTargetException
                        && ((InvocationTargetException) cause).getTargetException() != null) {
                    cause = ((InvocationTargetException) cause).getTargetException();
                } else if (cause.getCause() != null && cause.getCause() != cause) {
                    cause = cause.getCause();
                } else break;
            }
            log.append("\nОШИБКА: ").append(cause.getClass().getName());
            if (cause.getMessage() != null) log.append(": ").append(cause.getMessage());
            log.append("\nBundletool build-apks: НЕ ПОДТВЕРЖДЁН\n");
            return new Result(false, null, null, log.toString());
        } finally {
            if (temporaryApks != null) temporaryApks.delete();
            if (temporaryApk != null) temporaryApk.delete();
            if (signedTemporaryApk != null) signedTemporaryApk.delete();
        }
    }

    private static void checkOutput(File parent, File target) throws IOException {
        if (Files.isSymbolicLink(target.toPath())
                || !target.getCanonicalFile().getParentFile().equals(parent.getCanonicalFile())) {
            throw new IOException("Небезопасный путь результата: " + target.getName());
        }
    }

    private static void moveReplacing(File from, File to) throws IOException {
        try {
            Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (java.nio.file.AtomicMoveNotSupportedException ignored) {
            Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void copyBounded(InputStream in, FileOutputStream out, long max)
            throws IOException {
        byte[] buffer = new byte[32768];
        long total = 0;
        int n;
        while ((n = in.read(buffer)) != -1) {
            total += n;
            if (total > max) throw new IOException("Превышен предел размера universal.apk");
            out.write(buffer, 0, n);
        }
    }

    private static String sha256(File file) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[32768];
            int count;
            while ((count = in.read(buffer)) != -1) md.update(buffer, 0, count);
        }
        return hex(md.digest());
    }

    private static String hex(byte[] bytes) {
        char[] digits = "0123456789abcdef".toCharArray();
        char[] chars = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            int b = bytes[i] & 255;
            chars[2 * i] = digits[b >>> 4];
            chars[2 * i + 1] = digits[b & 15];
        }
        return new String(chars);
    }
}
