package com.example.codeboxtest;

import android.content.Context;
import com.android.apksig.ApkSigner;
import com.android.apksig.ApkVerifier;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.zip.*;

/** Legacy entry point. New APKs are signed for all three platform generations. */
public final class DragonApkV2Signer {
    private static final String KEY_ALIAS = DragonKeys.APK;
    private static final long MAX_APK = 350L * 1024L * 1024L;

    private DragonApkV2Signer() { }

    public static final class Result {
        public final boolean success;
        public final File signedApk;
        public final String details;

        Result(boolean success, File signedApk, String details) {
            this.success = success;
            this.signedApk = signedApk;
            this.details = details;
        }
    }

    /** Signs a Dragon-generated *-unsigned.apk, then verifies all v2 data. */
    public static synchronized Result sign(Context context, File unsignedApk) {
        StringBuilder log = new StringBuilder("CodeBox Dragon — APK Signature Scheme v1/v2/v3\n\n");
        if (context == null || unsignedApk == null) {
            return new Result(false, null, log.append("ОШИБКА: отсутствует Context или APK").toString());
        }
        File temp = null;
        try {
            Context app = context.getApplicationContext();
            if (app == null) app = context;
            File root = new File(app.getFilesDir(), "build-output").getCanonicalFile();
            File parent = unsignedApk.getParentFile();
            if (parent == null) throw new IOException("Путь APK не задан");
            File directory = parent.getCanonicalFile();
            if (!root.equals(directory.getParentFile()) || !directory.isDirectory()
                    || Files.isSymbolicLink(parent.toPath())) {
                throw new IOException("Подпись разрешена только в Dragon/build-output/<проект>");
            }
            if (!unsignedApk.getCanonicalFile().equals(unsignedApk.getAbsoluteFile())
                    || Files.isSymbolicLink(unsignedApk.toPath())) {
                throw new IOException("Небезопасный путь исходного APK");
            }
            String name = unsignedApk.getName();
            if (!name.endsWith("-unsigned.apk")) throw new IOException("Ожидается *-unsigned.apk");
            checkApkEntries(unsignedApk, true);
            File signed = new File(directory,
                    name.substring(0, name.length() - "-unsigned.apk".length()) + "-signed.apk");
            if (Files.isSymbolicLink(signed.toPath())) throw new IOException("Символическая ссылка в имени результата");

            log.append("Вход: ").append(unsignedApk.getAbsolutePath()).append('\n');
            log.append("Размер: ").append(unsignedApk.length()).append(" байт\n");
            log.append("Схема: APK Signature Scheme v1/v2/v3\n");
            log.append("Алгоритм: RSA PKCS#1 v1.5 / SHA-256\n");
            DragonSigning selected=DragonSigning.select(app,directory.getName(),KEY_ALIAS,log);
            PrivateKey privateKey=selected.key;
            X509Certificate cert=selected.cert;
            temp = File.createTempFile(".dragon-v2-", ".apk", directory);
            signWithKey(unsignedApk, temp, privateKey, cert);
            try{DragonPackages.remember(app.getFilesDir(),directory.getName(),signed);}
            catch(Exception ex){log.append("Предыдущая версия не сохранена в архиве · ").append(ex).append('\n');}
            Files.move(temp.toPath(), signed.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            temp = null;
            log.append("Проверка подписи v1/v2/v3: УСПЕХ\n");
            log.append("SHA-256 сертификата: ").append(selected.fingerprint).append('\n');
            log.append("\nГотовый файл: ").append(signed.getAbsolutePath()).append('\n');
            log.append("Размер: ").append(signed.length()).append(" байт\n");
            log.append("\nУСПЕХ: подписанный APK создан и криптографически проверен.\n");
            log.append("Для окончательной проверки установки используйте Android Package Installer.\n");
            log.append("ВАЖНО: не удаляйте данные Dragon — ключ подписи может быть утрачен.");
            return new Result(true, signed, log.toString());
        } catch (Exception | LinkageError e) {
            log.append("\nОШИБКА: ").append(e.toString());
            if (e.getCause() != null) log.append("\nПричина: ").append(e.getCause());
            return new Result(false, null, log.toString());
        } finally {
            if (temp != null) temp.delete();
        }
    }

    static void signWithKey(File unsigned, File destination, PrivateKey key,
                            X509Certificate cert) throws Exception {
        ApkSigner.SignerConfig signer = new ApkSigner.SignerConfig.Builder(
                "DRAGON", new com.android.apksig.KeyConfig.Jca(key), Collections.singletonList(cert)).build();
        new ApkSigner.Builder(Collections.singletonList(signer))
                .setInputApk(unsigned).setOutputApk(destination)
                .setMinSdkVersion(21).setV1SigningEnabled(true)
                .setV2SigningEnabled(true).setV3SigningEnabled(true)
                .setV4SigningEnabled(false).setLibraryPageAlignmentBytes(16384)
                .build().sign();
        checkApkEntries(destination, false);
        ApkVerifier.Result verified = new ApkVerifier.Builder(destination)
                .setMinCheckedPlatformVersion(21).build().verify();
        if (!verified.isVerified() || !verified.isVerifiedUsingV1Scheme()
                || !verified.isVerifiedUsingV2Scheme() || !verified.isVerifiedUsingV3Scheme()
                || !verified.getSignerCertificates().equals(Collections.singletonList(cert)))
            throw new IOException("Проверка подписей APK не прошла: " + verified.getErrors());
    }

    static void verifySigned(File signed) throws Exception {
        checkApkEntries(signed, true);
        ApkVerifier.Result verified = new ApkVerifier.Builder(signed)
                .setMinCheckedPlatformVersion(24).build().verify();
        if (!verified.isVerified() || !verified.isVerifiedUsingV2Scheme())
            throw new IOException("Ошибка проверки APK: " + verified.getErrors());
    }

    static void checkApkEntries(File apk, boolean checkCrc) throws IOException {
        if (!apk.isFile() || apk.length() < 100 || apk.length() > MAX_APK
                || Files.isSymbolicLink(apk.toPath())) {
            throw new IOException("Исходный APK отсутствует, повреждён или превышает 350 МБ");
        }
        Set<String> names = new HashSet<String>();
        try (ZipFile zip = new ZipFile(apk)) {
            if (zip.getEntry("AndroidManifest.xml") == null || zip.getEntry("AndroidManifest.xml").getSize() <= 0 ||
                    zip.getEntry("classes.dex") == null) {
                throw new IOException("APK должен содержать AndroidManifest.xml и classes.dex");
            }
            java.util.Enumeration<? extends ZipEntry> entries = zip.entries();
            byte[] buffer = new byte[32768];
            java.util.zip.CRC32 crc = new java.util.zip.CRC32();
            long remaining = 600L * 1024 * 1024;
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                if (name == null || !names.add(name) || name.startsWith("/") || name.indexOf('\\') >= 0
                        || name.indexOf('\0') >= 0 || name.contains(":") || name.contains("../") || name.endsWith("/..") || name.equals("..")) {
                    throw new IOException("Некорректный путь APK: " + name);
                }
                if (!checkCrc || entry.isDirectory()) continue;
                long size = entry.getSize();
                if (size < 0 || size > remaining) throw new IOException("Превышен лимит распаковки APK (600 МиБ)");
                remaining -= size;
                crc.reset();
                try (InputStream stream = zip.getInputStream(entry)) {
                    int n;
                    while ((n = stream.read(buffer)) != -1) {
                        size -= n;
                        if (size < 0) throw new IOException("Неверный размер APK: " + name);
                        crc.update(buffer, 0, n);
                    }
                }
                if (size != 0 || crc.getValue() != entry.getCrc())
                    throw new IOException("Повреждена запись APK: " + name);
            }
            try (InputStream in = zip.getInputStream(zip.getEntry("classes.dex"))) {
                byte[] magic = new byte[4];
                new java.io.DataInputStream(in).readFully(magic);
                if (magic[0] != 'd' || magic[1] != 'e'
                        || magic[2] != 'x' || magic[3] != '\n') {
                    throw new IOException("В APK отсутствует корректный classes.dex");
                }
            }
        }
    }
}
