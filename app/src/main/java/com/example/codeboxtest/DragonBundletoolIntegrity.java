package com.example.codeboxtest;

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
 * Stage 14.2: validates the exact working Android DEX version of Bundletool.
 * An ordinary Bundletool Java JAR cannot substitute for this archive.
 * This class reads the file; it never executes an untrusted JAR.
 */
public final class DragonBundletoolIntegrity {
    public static final String EXPECTED_SHA256 =
            "8ed9cbff8b89d9d8026fb72753120c63a48691abdee82e92272ddba8f0fa8e5f";
    private static final long MAX_BYTES = 180L * 1024 * 1024;

    private DragonBundletoolIntegrity() { }

    public static void requireTrusted(File archive) throws IOException {
        if (archive == null || !archive.isFile()
                || Files.isSymbolicLink(archive.toPath())) {
            throw new IOException("Bundletool DEX отсутствует или является ссылкой");
        }
        if (archive.length() < 1024 || archive.length() > MAX_BYTES) {
            throw new IOException("Недопустимый размер Bundletool DEX: " + archive.length());
        }
        try (ZipFile zip = new ZipFile(archive)) {
            ZipEntry dex = zip.getEntry("classes.dex");
            if (dex == null || dex.isDirectory() || dex.getSize() == 0) {
                throw new IOException("Это не Android Bundletool DEX: отсутствует classes.dex");
            }
        }
        String actual = sha256(archive);
        if (!EXPECTED_SHA256.equals(actual)) {
            throw new IOException("SHA-256 Bundletool DEX не совпадает с проверенной версией: "
                    + actual);
        }
    }

    public static boolean isTrusted(File archive) {
        try {
            requireTrusted(archive);
            return true;
        } catch (IOException ignored) {
            return false;
        }
    }

    private static String sha256(File file) throws IOException {
        final MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException ex) {
            throw new IOException("SHA-256 недоступен", ex);
        }
        try (InputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[32768];
            int n;
            while ((n = in.read(buffer)) != -1) digest.update(buffer, 0, n);
        }
        byte[] hash = digest.digest();
        char[] output = new char[hash.length * 2];
        char[] hex = "0123456789abcdef".toCharArray();
        for (int i = 0; i < hash.length; i++) {
            output[i * 2] = hex[(hash[i] & 255) >>> 4];
            output[i * 2 + 1] = hex[hash[i] & 15];
        }
        return new String(output);
    }
}
