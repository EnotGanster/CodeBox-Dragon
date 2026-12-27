package com.example.codeboxtest;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import javax.security.auth.x500.X500Principal;

/**
 * Offline Android App Bundle JAR/CMS (v1 JAR) signing.
 * APK Signature Scheme v2 is NOT used for AAB.
 * JAR verification is performed on the finished archive before publication.
 * This class does NOT replace mandatory bundletool format validation.
 */
public final class DragonAabJarSigner {
    private static final String KEY_ALIAS = "CodeBox_Dragon_Local_AAB_v1";
    private static final String MF = "META-INF/MANIFEST.MF";
    private static final String SF = "META-INF/DRAGON.SF";
    private static final String RSA = "META-INF/DRAGON.RSA";
    private static final long MAX_INPUT_BYTES = 450L * 1024 * 1024;
    private static final long MAX_EXPANDED_BYTES = 600L * 1024 * 1024;
    private static final int MAX_ENTRIES = 25000;

    private DragonAabJarSigner() { }

    public static final class Result {
        public final boolean success;
        public final File signedBundle;
        public final String details;
        Result(boolean ok, File file, String report) {
            success = ok;
            signedBundle = file;
            details = report;
        }
    }

    /** Called from a worker thread; the Android Keystore key is never exported. */
    public static synchronized Result sign(Context context, File unsignedAab) {
        StringBuilder log = new StringBuilder("CODEBOX DRAGON — ПОДПИСЬ AAB JAR/CMS\n\n");
        File pending = null;
        try {
            if (context == null || unsignedAab == null) throw new IOException("Нет Context или AAB");
            Context app = context.getApplicationContext();
            if (app == null) app = context;
            File outputRoot = new File(app.getFilesDir(), "build-output").getCanonicalFile();
            File absolute = unsignedAab.getAbsoluteFile();
            File folder = absolute.getParentFile();
            if (folder == null || !folder.getCanonicalFile().getParentFile().equals(outputRoot)
                    || Files.isSymbolicLink(folder.toPath())
                    || !folder.getName().matches("[A-Za-z][A-Za-z0-9_]{0,49}")
                    || Files.isSymbolicLink(absolute.toPath())
                    || !absolute.equals(absolute.getCanonicalFile())
                    || !absolute.getName().equals(folder.getName() + "-unsigned.aab")) {
                throw new IOException("AAB должен находиться в build-output/<имя проекта>");
            }
            if (!absolute.isFile() || absolute.length() < 100
                    || absolute.length() > MAX_INPUT_BYTES) throw new IOException("Неверный размер AAB");
            File output = new File(folder, folder.getName() + "-signed.aab");
            if (Files.isSymbolicLink(output.toPath())) throw new IOException("Ссылка вместо файла результата");

            log.append("Проект: ").append(folder.getName()).append('\n');
            log.append("Вход: ").append(absolute.length()).append(" байт\n");
            log.append("Подпись: JAR v1 / CMS SignedData, SHA256withRSA\n");
            log.append("Ключ: AndroidKeyStore / ").append(KEY_ALIAS).append("\n\n");

            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            if (!ks.containsAlias(KEY_ALIAS)) {
                long now = System.currentTimeMillis();
                KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA", "AndroidKeyStore");
                KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(KEY_ALIAS,
                        KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                        .setKeySize(2048)
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                        .setCertificateSubject(new X500Principal("CN=CodeBox Dragon AAB Testing"))
                        .setCertificateSerialNumber(BigInteger.valueOf(now))
                        .setCertificateNotBefore(new java.util.Date(now - 86400000L))
                        .setCertificateNotAfter(new java.util.Date(now + 25L * 365L * 86400000L))
                        .build();
                generator.initialize(spec);
                generator.generateKeyPair();
                log.append("Создан отдельный AAB-ключ подписи\n");
            } else {
                log.append("Использован существующий AAB-ключ подписи\n");
            }
            PrivateKey key = (PrivateKey) ks.getKey(KEY_ALIAS, null);
            Certificate stored = ks.getCertificate(KEY_ALIAS);
            if (key == null || !(stored instanceof X509Certificate)) {
                throw new IOException("Ключ или X.509 сертификат недоступен");
            }
            X509Certificate cert = (X509Certificate) stored;
            pending = File.createTempFile(".dragon-aab-sign-", ".tmp", folder);
            int signedEntries = signWithKey(absolute, pending, key, cert);
            verifySigned(pending, cert);
            Files.move(pending.toPath(), output.toPath(), StandardCopyOption.REPLACE_EXISTING);
            pending = null;
            log.append("Подписанных записей: ").append(signedEntries).append('\n');
            log.append("Проверка JAR/CMS: УСПЕХ\n");
            log.append("SHA-256 сертификата: ").append(hex(sha256(cert.getEncoded()))).append('\n');
            log.append("Файл: ").append(output.getAbsolutePath()).append('\n');
            log.append("Размер: ").append(output.length()).append(" байт\n");
            log.append("\nПОДПИСЬ ПОДТВЕРЖДЕНА. Официальная проверка Bundletool ")
               .append("ещё обязательна. Не загружайте AAB в Google Play до её прохождения.\n")
               .append("Сохраняйте данные Dragon: ключ AndroidKeyStore нельзя экспортировать.");
            return new Result(true, output, log.toString());
        } catch (Exception | LinkageError error) {
            log.append("ОШИБКА: ").append(error);
            if (error.getCause() != null) log.append("\nПричина: ").append(error.getCause());
            return new Result(false, null, log.toString());
        } finally {
            if (pending != null) pending.delete();
        }
    }

    /** Package-private so we can test against OpenJDK jarsigner with a test key. */
    static int signWithKey(File unsigned, File destination, PrivateKey key,
                           X509Certificate cert) throws Exception {
        List<SourceEntry> entries = new ArrayList<SourceEntry>();
        Set<String> paths = new HashSet<String>();
        long combined = 0;
        boolean config = false, manifest = false, resources = false, dex = false;
        byte[] buffer = new byte[32768];
        try (ZipFile zip = new ZipFile(unsigned)) {
            Enumeration<? extends ZipEntry> all = zip.entries();
            while (all.hasMoreElements()) {
                ZipEntry item = all.nextElement();
                if (item.isDirectory()) continue;
                String name = item.getName();
                if (!allowedName(name) || !paths.add(name)) {
                    throw new IOException("Повторный или запрещённый путь: " + name);
                }
                if (entries.size() >= MAX_ENTRIES || item.getSize() < 0
                        || item.getSize() > MAX_EXPANDED_BYTES
                        || combined > MAX_EXPANDED_BYTES - item.getSize()) {
                    throw new IOException("Превышен предел ZIP");
                }
                combined += item.getSize();
                if (name.equals("BundleConfig.pb")) config = true;
                if (name.equals("base/manifest/AndroidManifest.xml")) manifest = true;
                if (name.equals("base/resources.pb")) resources = true;
                if (name.equals("base/dex/classes.dex")) dex = true;
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                long count = 0;
                try (InputStream in = zip.getInputStream(item)) {
                    int n;
                    while ((n = in.read(buffer)) != -1) {
                        count += n;
                        if (count > item.getSize()) throw new IOException("Размер ZIP изменился");
                        digest.update(buffer, 0, n);
                    }
                }
                if (count != item.getSize()) throw new IOException("ZIP повреждён: " + name);
                entries.add(new SourceEntry(name, digest.digest()));
            }
            if (!config || !manifest || !resources || !dex) {
                throw new IOException("Нет обязательных элементов AAB");
            }
            Collections.sort(entries, new java.util.Comparator<SourceEntry>() {
                @Override public int compare(SourceEntry a, SourceEntry b) {
                    return a.name.compareTo(b.name);
                }
            });
            ByteArrayOutputStream mf = new ByteArrayOutputStream();
            writeHeader(mf, "Manifest-Version", "1.0");
            writeHeader(mf, "Created-By", "CodeBox Dragon");
            crlf(mf);
            List<byte[]> sections = new ArrayList<byte[]>();
            for (SourceEntry e : entries) {
                ByteArrayOutputStream section = new ByteArrayOutputStream();
                writeHeader(section, "Name", e.name);
                writeHeader(section, "SHA-256-Digest", java.util.Base64.getEncoder().encodeToString(e.digest));
                crlf(section);
                byte[] sectionBytes = section.toByteArray();
                sections.add(sectionBytes);
                mf.write(sectionBytes);
            }
            byte[] manifestBytes = mf.toByteArray();
            ByteArrayOutputStream sf = new ByteArrayOutputStream();
            writeHeader(sf, "Signature-Version", "1.0");
            writeHeader(sf, "Created-By", "CodeBox Dragon");
            writeHeader(sf, "SHA-256-Digest-Manifest",
                    java.util.Base64.getEncoder().encodeToString(sha256(manifestBytes)));
            crlf(sf);
            for (int i = 0; i < entries.size(); i++) {
                writeHeader(sf, "Name", entries.get(i).name);
                writeHeader(sf, "SHA-256-Digest",
                        java.util.Base64.getEncoder().encodeToString(sha256(sections.get(i))));
                crlf(sf);
            }
            byte[] sfBytes = sf.toByteArray();
            Signature signer = Signature.getInstance("SHA256withRSA");
            signer.initSign(key);
            signer.update(sfBytes);
            byte[] cms = cmsSignedData(cert, signer.sign());
            try (ZipOutputStream result = new ZipOutputStream(new FileOutputStream(destination))) {
                // META-INF must precede file data for JarInputStream verification.
                put(result, MF, manifestBytes);
                put(result, SF, sfBytes);
                put(result, RSA, cms);
                for (SourceEntry e : entries) {
                    ZipEntry original = zip.getEntry(e.name);
                    ZipEntry out = new ZipEntry(e.name);
                    result.putNextEntry(out);
                    MessageDigest check = MessageDigest.getInstance("SHA-256");
                    try (InputStream in = zip.getInputStream(original)) {
                        int n;
                        while ((n = in.read(buffer)) != -1) {
                            result.write(buffer, 0, n);
                            check.update(buffer, 0, n);
                        }
                    }
                    result.closeEntry();
                    if (!Arrays.equals(e.digest, check.digest())) {
                        throw new IOException("Содержимое AAB изменилось во время подписи: " + e.name);
                    }
                }
            }
            return entries.size();
        }
    }

    /** Uses platform JAR verifier; reads all signed entries to validate content digests. */
    static void verifySigned(File signed, X509Certificate expected) throws Exception {
        boolean config = false, manifest = false, resources = false, dex = false;
        int signedCount = 0;
        Set<String> names = new HashSet<String>();
        byte[] buffer = new byte[32768];
        try (JarFile jar = new JarFile(signed, true)) {
            Enumeration<JarEntry> all = jar.entries();
            while (all.hasMoreElements()) {
                JarEntry entry = all.nextElement();
                if (entry.isDirectory()) continue;
                if (!names.add(entry.getName())) throw new IOException("Повторные записи в AAB");
                try (InputStream in = jar.getInputStream(entry)) {
                    while (in.read(buffer) != -1) { /* triggers signed JAR verifier */ }
                }
                String name = entry.getName();
                if (name.startsWith("META-INF/")) {
                    if (!name.equals(MF) && !name.equals(SF) && !name.equals(RSA)) {
                        throw new IOException("Лишний META-INF файл: " + name);
                    }
                    continue;
                }
                if (!allowedName(name)) throw new IOException("Лишний путь в AAB: " + name);
                Certificate[] certificates = entry.getCertificates();
                if (certificates == null || certificates.length == 0) {
                    throw new IOException("Запись AAB не подтверждена подписью: " + name);
                }
                boolean matched = false;
                for (Certificate c : certificates) {
                    if (Arrays.equals(c.getEncoded(), expected.getEncoded())) matched = true;
                }
                if (!matched) throw new IOException("Посторонний сертификат подписи: " + name);
                signedCount++;
                if (name.equals("BundleConfig.pb")) config = true;
                if (name.equals("base/manifest/AndroidManifest.xml")) manifest = true;
                if (name.equals("base/resources.pb")) resources = true;
                if (name.equals("base/dex/classes.dex")) dex = true;
            }
        }
        if (signedCount == 0 || !config || !manifest || !resources || !dex
                || !names.contains(MF) || !names.contains(SF) || !names.contains(RSA)) {
            throw new IOException("Не все элементы AAB подписаны");
        }
    }

    private static boolean allowedName(String name) {
        if (name == null || name.length() > 512 || name.startsWith("/")
                || name.contains("\\") || name.contains(":") || name.contains("\u0000")) return false;
        for (String part : name.split("/", -1)) {
            if (part.isEmpty() || part.equals(".") || part.equals("..")) return false;
        }
        return name.equals("BundleConfig.pb")
                || name.startsWith("base/manifest/")
                || name.equals("base/resources.pb")
                || name.startsWith("base/dex/")
                || name.startsWith("base/res/")
                || name.startsWith("base/assets/")
                || name.startsWith("base/lib/")
                || name.startsWith("base/root/");
    }

    private static void put(ZipOutputStream zip, String name, byte[] data) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(data);
        zip.closeEntry();
    }

    private static final class SourceEntry {
        final String name;
        final byte[] digest;
        SourceEntry(String name, byte[] digest) { this.name = name; this.digest = digest; }
    }

    /** JAR manifest headers are UTF-8 and no physical line may exceed 72 bytes. */
    private static void writeHeader(ByteArrayOutputStream out, String name, String value)
            throws IOException {
        byte[] bytes = (name + ": " + value).getBytes(StandardCharsets.UTF_8);
        int pos = 0;
        boolean continued = false;
        while (pos < bytes.length) {
            if (continued) out.write(' ');
            int n = Math.min(continued ? 69 : 70, bytes.length - pos);
            out.write(bytes, pos, n);
            pos += n;
            crlf(out);
            continued = true;
        }
    }

    private static void crlf(ByteArrayOutputStream out) {
        out.write('\r');
        out.write('\n');
    }

    private static byte[] sha256(byte[] bytes) throws Exception {
        return MessageDigest.getInstance("SHA-256").digest(bytes);
    }
    private static String hex(byte[] bytes) {
        StringBuilder s = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) s.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
        return s.toString();
    }

    /** Detached PKCS#7/CMS SignedData over META-INF/DRAGON.SF (no signedAttrs). */
    private static byte[] cmsSignedData(X509Certificate cert, byte[] signature) throws Exception {
        byte[] oidData = oid(1, 2, 840, 113549, 1, 7, 1);
        byte[] oidSigned = oid(1, 2, 840, 113549, 1, 7, 2);
        byte[] digest = alg(oid(2, 16, 840, 1, 101, 3, 4, 2, 1));
        byte[] rsa = alg(oid(1, 2, 840, 113549, 1, 1, 1));
        byte[] issuerSerial = seq(cert.getIssuerX500Principal().getEncoded(),
                integer(cert.getSerialNumber()));
        byte[] signerInfo = seq(integer(BigInteger.ONE), issuerSerial, digest, rsa,
                der(0x04, signature));
        byte[] signedData = seq(integer(BigInteger.ONE), set(digest), seq(oidData),
                der(0xA0, cert.getEncoded()), set(signerInfo));
        return seq(oidSigned, der(0xA0, signedData));
    }
    private static byte[] alg(byte[] identifier) { return seq(identifier, der(0x05, new byte[0])); }
    private static byte[] seq(byte[]... elements) { return der(0x30, concat(elements)); }
    private static byte[] set(byte[]... elements) { return der(0x31, concat(elements)); }
    private static byte[] integer(BigInteger value) { return der(0x02, value.toByteArray()); }
    private static byte[] oid(long... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write((int) (parts[0] * 40 + parts[1]));
        for (int i = 2; i < parts.length; i++) {
            long p = parts[i];
            int bytes = 1;
            long v = p;
            while ((v >>= 7) != 0) bytes++;
            for (int j = bytes - 1; j >= 0; j--) {
                int b = (int) ((p >>> (j * 7)) & 0x7F);
                out.write(j == 0 ? b : b | 0x80);
            }
        }
        return der(0x06, out.toByteArray());
    }
    private static byte[] der(int tag, byte[] content) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(tag);
        int n = content.length;
        if (n < 128) out.write(n);
        else {
            int count = 0, v = n;
            while (v != 0) { count++; v >>>= 8; }
            out.write(0x80 | count);
            for (int i = count - 1; i >= 0; i--) out.write((n >>> (8 * i)) & 255);
        }
        out.write(content, 0, content.length);
        return out.toByteArray();
    }
    private static byte[] concat(byte[]... values) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] value : values) out.write(value, 0, value.length);
        return out.toByteArray();
    }
}
