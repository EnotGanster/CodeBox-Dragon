package com.example.codeboxtest;

import android.content.Context;
import android.content.res.AssetManager;
import android.content.res.Resources;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Stage 14.3: prepares runtime-loaded DEX/JAR files for Android 14+ DCL rules.
 *
 * - New archives are made read-only AFTER FileOutputStream is opened, BEFORE
 *   the first byte is written. The already-open descriptor can still write.
 * - Existing archives are made read-only only if the bytes match a known
 *   SHA-256, or the same archive embedded in Dragon's signed APK.
 * - Never deletes or changes a file that fails a trust check.
 * - Does not change the target SDK or the existing APK/AAB build pipeline.
 */
public final class DragonDexReadOnly {
    private static final String D8_SHA256 =
            "6b42d99005a39a2daf5b2ae541d30131f86070ca8662de0d373175502e70b229";
    private static final long D8_BYTES = 63259665L;

    private DragonDexReadOnly() { }

    public static boolean isRuntimeDex(String fileName) {
        return "ecj-dex.jar".equals(fileName)
                || "d8.jar".equals(fileName)
                || "bundletool.jar".equals(fileName);
    }

    /** Call only after opening FileOutputStream, before writing any bytes. */
    public static void sealNewArchiveBeforeWrite(File file, String name)
            throws IOException {
        if (!isRuntimeDex(name)) return;
        if (file == null || !file.isFile() || Files.isSymbolicLink(file.toPath())) {
            throw new IOException("Небезопасный временный DEX: " + name);
        }
        if (!file.setReadOnly()) {
            throw new IOException("Не удалось защитить новый DEX до записи: " + name);
        }
    }

    /**
     * Migrate existing files safely. Returns false without changing the file
     * if the archive cannot be authenticated against a trusted source.
     */
    public static boolean sealExistingTrusted(Context context, File file, String name)
            throws IOException {
        if (!isRuntimeDex(name)) return true;
        if (context == null || file == null || !file.isFile()
                || Files.isSymbolicLink(file.toPath())) return false;
        // Security: even for pre-existing read-only archives, inspect the DEX header.
        if (!hasDexHeader(file)) return false;
        if (!file.canWrite()) return true;

        boolean trusted;
        if ("bundletool.jar".equals(name)) {
            trusted = DragonBundletoolIntegrity.isTrusted(file);
        } else if ("d8.jar".equals(name)) {
            trusted = file.length() == D8_BYTES && D8_SHA256.equals(sha256(file));
        } else {
            trusted = matchesEmbeddedEcj(context.getApplicationContext() == null
                    ? context : context.getApplicationContext(), file);
        }
        if (!trusted) return false;
        if (!file.setReadOnly()) {
            throw new IOException("Не удалось защитить проверенный DEX: " + name);
        }
        return !file.canWrite();
    }

    private static boolean matchesEmbeddedEcj(Context context, File installed)
            throws IOException {
        if (context == null || installed.length() <= 1024
                || installed.length() > 180L * 1024L * 1024L) return false;
        AssetManager assets = context.getAssets();
        Resources resources = context.getResources();
        int resId = resources.getIdentifier("dragon_tool_ecj_dex", "raw",
                context.getPackageName());
        InputStream source = null;
        try {
            if (resId != 0) {
                source = resources.openRawResource(resId);
            } else {
                String[] names = assets.list("toolchain");
                boolean found = false;
                if (names != null) for (String candidate : names) {
                    if ("ecj-dex.jar".equals(candidate)) found = true;
                }
                if (!found) return false;
                source = assets.open("toolchain/ecj-dex.jar", AssetManager.ACCESS_STREAMING);
            }
            if (source == null) return false;
            try (InputStream fromApk = source) {
                return MessageDigest.isEqual(sha256Bytes(fromApk), sha256Bytes(installed));
            }
        } catch (RuntimeException error) {
            // Unexpected/missing resource: do not change the existing file.
            return false;
        }
    }

    private static boolean hasDexHeader(File archive) {
        try (ZipFile zip = new ZipFile(archive)) {
            ZipEntry entry = zip.getEntry("classes.dex");
            if (entry == null || entry.isDirectory()) return false;
            try (InputStream in = zip.getInputStream(entry)) {
                byte[] bytes = new byte[4];
                for (int n = 0; n < 4;) {
                    int count = in.read(bytes, n, 4 - n);
                    if (count <= 0) return false;
                    n += count;
                }
                return bytes[0] == 'd' && bytes[1] == 'e'
                        && bytes[2] == 'x' && bytes[3] == '\n';
            }
        } catch (IOException exception) {
            return false;
        }
    }

    private static String sha256(File file) throws IOException {
        char[] alphabet = "0123456789abcdef".toCharArray();
        byte[] bytes = sha256Bytes(file);
        char[] result = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            result[i * 2] = alphabet[(bytes[i] & 255) >>> 4];
            result[i * 2 + 1] = alphabet[bytes[i] & 15];
        }
        return new String(result);
    }

    private static byte[] sha256Bytes(File file) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            return sha256Bytes(in);
        }
    }

    private static byte[] sha256Bytes(InputStream input) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException error) {
            throw new IOException("SHA-256 недоступен", error);
        }
        byte[] buffer = new byte[32768];
        int count;
        while ((count = input.read(buffer)) >= 0) {
            if (count > 0) digest.update(buffer, 0, count);
        }
        return digest.digest();
    }
}
