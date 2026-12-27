package com.example.codeboxtest;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import javax.security.auth.x500.X500Principal;

/**
 * Signs already-built, zipaligned APKs using APK Signature Scheme v2.
 * Android 7.0+ only (CodeBox Dragon builds with minSdk >= 26).
 *
 * The private RSA key is generated and retained by AndroidKeyStore. No
 * signing secret is written to disk. Losing Dragon's app/Keystore data
 * loses the ability to update APKs signed by that key.
 *
 * Invoke on a background thread, never the main/UI thread.
 * This is for local test builds, NOT a production app-store release key.
 */
public final class DragonApkV2Signer {
    private static final String KEY_ALIAS = "CodeBox_Dragon_Local_APK_v1";
    private static final int ALGORITHM_ID = 0x0103; // RSA PKCS#1 v1.5 + SHA-256
    private static final int V2_ID = 0x7109871a;
    private static final int CHUNK = 1024 * 1024;
    private static final long MAX_APK = 350L * 1024L * 1024L;
    private static final byte[] MAGIC = "APK Sig Block 42".getBytes(java.nio.charset.StandardCharsets.US_ASCII);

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
        StringBuilder log = new StringBuilder("CodeBox Dragon — APK Signature Scheme v2\n\n");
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
            checkApkEntries(unsignedApk);
            ZipParts parts = locateZip(unsignedApk);
            File signed = new File(directory,
                    name.substring(0, name.length() - "-unsigned.apk".length()) + "-signed.apk");
            if (Files.isSymbolicLink(signed.toPath())) throw new IOException("Символическая ссылка в имени результата");

            log.append("Вход: ").append(unsignedApk.getAbsolutePath()).append('\n');
            log.append("Размер: ").append(unsignedApk.length()).append(" байт\n");
            log.append("Схема: APK Signature Scheme v2\n");
            log.append("Алгоритм: RSA PKCS#1 v1.5 / SHA-256\n");
            log.append("Хранилище ключа: AndroidKeyStore\n");
            log.append("Псевдоним: ").append(KEY_ALIAS).append("\n\n");

            KeyStore store = KeyStore.getInstance("AndroidKeyStore");
            store.load(null);
            if (!store.containsAlias(KEY_ALIAS)) {
                long now = System.currentTimeMillis();
                KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA", "AndroidKeyStore");
                KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(KEY_ALIAS,
                        KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                        .setKeySize(2048)
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                        .setCertificateSubject(new X500Principal("CN=CodeBox Dragon Local Signing"))
                        .setCertificateSerialNumber(BigInteger.valueOf(now))
                        .setCertificateNotBefore(new Date(now - 86400000L))
                        .setCertificateNotAfter(new Date(now + 25L * 365 * 86400000L))
                        .build();
                gen.initialize(spec);
                gen.generateKeyPair();
                log.append("Создан новый ключ подписи.\n");
            } else {
                log.append("Используется ранее созданный ключ подписи.\n");
            }
            PrivateKey privateKey = (PrivateKey) store.getKey(KEY_ALIAS, null);
            java.security.cert.Certificate certificate = store.getCertificate(KEY_ALIAS);
            if (privateKey == null || !(certificate instanceof X509Certificate)) {
                throw new IOException("Ключ или X.509 сертификат не найден в AndroidKeyStore");
            }
            X509Certificate cert = (X509Certificate) certificate;
            if (!"RSA".equalsIgnoreCase(cert.getPublicKey().getAlgorithm())) {
                throw new IOException("Неожиданный тип ключа AndroidKeyStore");
            }
            temp = File.createTempFile(".dragon-v2-", ".apk", directory);
            signWithKey(unsignedApk, temp, privateKey, cert, parts);
            verifySigned(temp);
            Files.move(temp.toPath(), signed.toPath(), StandardCopyOption.REPLACE_EXISTING);
            temp = null;
            log.append("Проверка подписи v2: УСПЕХ\n");
            log.append("SHA-256 сертификата: ").append(hex(MessageDigest.getInstance("SHA-256")
                    .digest(cert.getEncoded()))).append('\n');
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

    /** Isolated to allow independent known-key compatibility tests. */
    static void signWithKey(File unsigned, File destination, PrivateKey key,
                            X509Certificate cert, ZipParts parts) throws Exception {
        byte[] digest = contentDigest(unsigned, parts.centralOffset,
                parts.centralOffset, parts.eocdOffset);
        byte[] signedData = concat(
                lp(lp(concat(le32(ALGORITHM_ID), lp(digest)))),
                lp(lp(cert.getEncoded())),
                lp(new byte[0]));

        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(key);
        signature.update(signedData);
        byte[] signatureBytes = signature.sign();
        byte[] publicKey = cert.getPublicKey().getEncoded();
        byte[] signer = concat(lp(signedData),
                lp(lp(concat(le32(ALGORITHM_ID), lp(signatureBytes)))), lp(publicKey));
        byte[] v2 = lp(lp(signer));
        byte[] pair = concat(le64(4L + v2.length), le32(V2_ID), v2);
        long sigBlockSize = pair.length + 24L;
        byte[] signingBlock = concat(le64(sigBlockSize), pair, le64(sigBlockSize), MAGIC);
        long newCentralOffset = parts.centralOffset + signingBlock.length;
        if (newCentralOffset > 0xffffffffL) throw new IOException("APK слишком большой для ZIP32");

        try (RandomAccessFile in = new RandomAccessFile(unsigned, "r");
             FileOutputStream out = new FileOutputStream(destination)) {
            copyPart(in, out, 0, parts.centralOffset);
            out.write(signingBlock);
            copyPart(in, out, parts.centralOffset, parts.eocdOffset - parts.centralOffset);
            byte[] eocd = new byte[(int)(parts.fileLength - parts.eocdOffset)];
            in.seek(parts.eocdOffset);
            in.readFully(eocd);
            put32(eocd, 16, newCentralOffset);
            out.write(eocd);
            out.getFD().sync();
        }
    }

    /** Verifies RSA signature AND integrity digest of all covered APK bytes. */
    static void verifySigned(File signed) throws Exception {
        checkApkEntries(signed);
        ZipParts z = locateZip(signed);
        byte[] footer = new byte[24];
        if (z.centralOffset < 32) throw new IOException("APK Signing Block не найден");
        try (RandomAccessFile file = new RandomAccessFile(signed, "r")) {
            file.seek(z.centralOffset - 24);
            file.readFully(footer);
            if (!Arrays.equals(MAGIC, Arrays.copyOfRange(footer, 8, 24))) {
                throw new IOException("Нет APK Signing Block magic");
            }
            long blockSize = get64(footer, 0);
            if (blockSize < 32 || blockSize > 1024L * 1024L) {
                throw new IOException("Некорректный размер блока подписи");
            }
            long blockStart = z.centralOffset - blockSize - 8;
            if (blockStart < 0) throw new IOException("Некорректный адрес подписи");
            byte[] bytes = new byte[(int)(blockSize + 8)];
            file.seek(blockStart);
            file.readFully(bytes);
            ByteBuffer block = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
            if (block.getLong() != blockSize) throw new IOException("Несовпадение полей размера подписи");
            long pairLen = block.getLong();
            if (pairLen < 4 || pairLen > bytes.length - 40) throw new IOException("Размер v2-записи неверен");
            if (block.getInt() != V2_ID) throw new IOException("Отсутствует запись APK v2");
            byte[] v2 = new byte[(int) pairLen - 4];
            block.get(v2);
            if (block.position() != bytes.length - 24) throw new IOException("Неожиданные поля в APK Signing Block");
            if (block.getLong() != blockSize) throw new IOException("Неверный размер footer");
            byte[] blockMagic = new byte[16];
            block.get(blockMagic);
            if (!Arrays.equals(blockMagic, MAGIC)) throw new IOException("Повреждён magic подписи");

            ByteBuffer outer = wrap(v2);
            ByteBuffer signers = sliceLp(outer);
            ByteBuffer signer = sliceLp(signers);
            if (signers.hasRemaining() || outer.hasRemaining()) throw new IOException("Несовместимое количество подписантов");
            byte[] signedDataBytes = takeLp(signer);
            ByteBuffer signatureList = sliceLp(signer);
            ByteBuffer signatureRecord = sliceLp(signatureList);
            if (signatureRecord.getInt() != ALGORITHM_ID) throw new IOException("Неверный алгоритм подписи");
            byte[] signatureBytes = takeLp(signatureRecord);
            if (signatureRecord.hasRemaining() || signatureList.hasRemaining()) throw new IOException("Лишние подписи");
            byte[] publicKeyBytes = takeLp(signer);
            if (signer.hasRemaining()) throw new IOException("Повреждены данные подписанта");

            ByteBuffer signedData = wrap(signedDataBytes);
            ByteBuffer digests = sliceLp(signedData);
            ByteBuffer digestRecord = sliceLp(digests);
            if (digestRecord.getInt() != ALGORITHM_ID) throw new IOException("Алгоритм digest не совпадает");
            byte[] expectedDigest = takeLp(digestRecord);
            if (expectedDigest.length != 32 || digests.hasRemaining() || digestRecord.hasRemaining()) {
                throw new IOException("Неверное содержимое SHA-256 digest");
            }
            ByteBuffer certificates = sliceLp(signedData);
            byte[] certificateBytes = takeLp(certificates);
            if (certificates.hasRemaining() || sliceLp(signedData).hasRemaining()
                    || signedData.hasRemaining()) throw new IOException("Некорректные атрибуты подписи");
            X509Certificate cert = (X509Certificate) CertificateFactory.getInstance("X.509")
                    .generateCertificate(new java.io.ByteArrayInputStream(certificateBytes));
            PublicKey publicKey = cert.getPublicKey();
            if (!Arrays.equals(publicKey.getEncoded(), publicKeyBytes)) {
                throw new IOException("Публичный ключ не совпадает с сертификатом");
            }
            Signature verifier = Signature.getInstance("SHA256withRSA");
            verifier.initVerify(publicKey);
            verifier.update(signedDataBytes);
            if (!verifier.verify(signatureBytes)) throw new IOException("Неверная криптографическая подпись");

            byte[] actualDigest = contentDigest(signed, blockStart, z.centralOffset, z.eocdOffset);
            if (!MessageDigest.isEqual(expectedDigest, actualDigest)) {
                throw new IOException("Нарушена целостность APK: digest не совпадает");
            }
        }
    }

    /** Digest over entries, central directory, and EOCD with patched CD offset. */
    private static byte[] contentDigest(File apk, long signingBlockStart,
                                        long centralOffset, long eocdOffset) throws Exception {
        long eocdLength = apk.length() - eocdOffset;
        if (eocdLength > 65557 || eocdLength < 22) throw new IOException("EOCD размер вне диапазона");
        byte[] eocd = new byte[(int) eocdLength];
        try (RandomAccessFile file = new RandomAccessFile(apk, "r")) {
            file.seek(eocdOffset);
            file.readFully(eocd);
            put32(eocd, 16, signingBlockStart);
            long chunks = countChunks(signingBlockStart) +
                    countChunks(eocdOffset - centralOffset) + countChunks(eocd.length);
            if (chunks < 1 || chunks > 1_000_000) throw new IOException("Слишком много SHA-256 блоков");
            MessageDigest top = MessageDigest.getInstance("SHA-256");
            top.update((byte) 0x5a);
            top.update(le32(chunks));
            hashPart(file, 0L, signingBlockStart, top);
            hashPart(file, centralOffset, eocdOffset - centralOffset, top);
            for (int offset = 0; offset < eocd.length; offset += CHUNK) {
                int length = Math.min(CHUNK, eocd.length - offset);
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                md.update((byte)0xa5);
                md.update(le32(length));
                md.update(eocd, offset, length);
                top.update(md.digest());
            }
            return top.digest();
        }
    }

    private static void hashPart(RandomAccessFile file, long offset, long length,
                                 MessageDigest top) throws Exception {
        byte[] buffer = new byte[65536];
        file.seek(offset);
        while (length > 0) {
            int chunkLength = (int)Math.min(CHUNK, length);
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update((byte)0xa5);
            md.update(le32(chunkLength));
            int remaining = chunkLength;
            while (remaining > 0) {
                int n = Math.min(buffer.length, remaining);
                file.readFully(buffer, 0, n);
                md.update(buffer, 0, n);
                remaining -= n;
            }
            top.update(md.digest());
            length -= chunkLength;
        }
    }

    private static long countChunks(long bytes) { return (bytes + CHUNK - 1) / CHUNK; }

    private static void checkApkEntries(File apk) throws IOException {
        if (!apk.isFile() || apk.length() < 100 || apk.length() > MAX_APK
                || Files.isSymbolicLink(apk.toPath())) {
            throw new IOException("Исходный APK отсутствует, повреждён или превышает 350 МБ");
        }
        Set<String> names = new HashSet<String>();
        try (ZipFile zip = new ZipFile(apk)) {
            if (zip.getEntry("AndroidManifest.xml") == null ||
                    zip.getEntry("classes.dex") == null) {
                throw new IOException("APK должен содержать AndroidManifest.xml и classes.dex");
            }
            java.util.Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                if (name == null || !names.add(name) || name.startsWith("/") || name.indexOf('\\') >= 0
                        || name.indexOf('\0') >= 0 || name.contains(":") || name.contains("../")) {
                    throw new IOException("Некорректный путь APK: " + name);
                }
            }
            try (InputStream in = zip.getInputStream(zip.getEntry("classes.dex"))) {
                byte[] magic = new byte[4];
                if (in.read(magic) != 4 || magic[0] != 'd' || magic[1] != 'e'
                        || magic[2] != 'x' || magic[3] != '\n') {
                    throw new IOException("В APK отсутствует корректный classes.dex");
                }
            }
        }
    }

    /** ZIP32 EOCD search; ZIP64 and multi-disk are intentionally unsupported. */
    private static ZipParts locateZip(File file) throws IOException {
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            long length = in.length();
            int window = (int)Math.min(length, 65557L);
            byte[] end = new byte[window];
            in.seek(length - window);
            in.readFully(end);
            for (int i = window - 22; i >= 0; i--) {
                if (get32(end, i) != 0x06054b50L) continue;
                int comment = get16(end, i + 20);
                if (i + 22 + comment != window) continue;
                if (get16(end, i + 4) != 0 || get16(end, i + 6) != 0 ||
                        get16(end, i + 8) != get16(end, i + 10)) {
                    throw new IOException("APK ZIP с несколькими дисками не поддерживается");
                }
                long offset = get32(end, i + 16);
                long size = get32(end, i + 12);
                long eocd = length - window + i;
                if (offset == 0xffffffffL || size == 0xffffffffL || offset + size != eocd) {
                    throw new IOException("Некорректный ZIP Central Directory или ZIP64");
                }
                return new ZipParts(length, offset, eocd);
            }
            throw new IOException("ZIP End of Central Directory не найден");
        }
    }

    static final class ZipParts {
        final long fileLength, centralOffset, eocdOffset;
        ZipParts(long fileLength, long centralOffset, long eocdOffset) {
            this.fileLength = fileLength;
            this.centralOffset = centralOffset;
            this.eocdOffset = eocdOffset;
        }
    }

    private static void copyPart(RandomAccessFile in, OutputStream out, long offset, long length)
            throws IOException {
        byte[] buf = new byte[65536];
        in.seek(offset);
        while (length > 0) {
            int n = (int)Math.min(buf.length, length);
            in.readFully(buf, 0, n);
            out.write(buf, 0, n);
            length -= n;
        }
    }

    private static ByteBuffer wrap(byte[] a) { return ByteBuffer.wrap(a).order(ByteOrder.LITTLE_ENDIAN); }
    private static ByteBuffer sliceLp(ByteBuffer src) throws IOException {
        if (src.remaining() < 4) throw new IOException("Неполное поле длины подписи");
        long length = Integer.toUnsignedLong(src.getInt());
        if (length > src.remaining() || length > 1024 * 1024) throw new IOException("Поле подписи слишком большое");
        ByteBuffer result = src.slice().order(ByteOrder.LITTLE_ENDIAN);
        result.limit((int)length);
        src.position(src.position() + (int)length);
        return result;
    }
    private static byte[] takeLp(ByteBuffer src) throws IOException {
        ByteBuffer part = sliceLp(src);
        byte[] data = new byte[part.remaining()];
        part.get(data);
        return data;
    }
    private static byte[] lp(byte[] bytes) throws IOException {
        if (bytes.length > 1024 * 1024) throw new IOException("Подпись превышает предел");
        return concat(le32(bytes.length), bytes);
    }
    private static byte[] concat(byte[]... inputs) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] a : inputs) out.write(a, 0, a.length);
        return out.toByteArray();
    }
    private static byte[] le32(long number) {
        return new byte[] {(byte)number, (byte)(number >>> 8),
                (byte)(number >>> 16), (byte)(number >>> 24)};
    }
    private static byte[] le64(long number) {
        return new byte[] {(byte)number, (byte)(number >>> 8), (byte)(number >>> 16),
                (byte)(number >>> 24), (byte)(number >>> 32), (byte)(number >>> 40),
                (byte)(number >>> 48), (byte)(number >>> 56)};
    }
    private static int get16(byte[] bytes, int offset) {
        return (bytes[offset] & 255) | ((bytes[offset + 1] & 255) << 8);
    }
    private static long get32(byte[] bytes, int offset) {
        return (get16(bytes, offset) & 0xffffL) | ((long)get16(bytes, offset + 2) << 16);
    }
    private static long get64(byte[] bytes, int offset) {
        return get32(bytes, offset) | (get32(bytes, offset + 4) << 32);
    }
    private static void put32(byte[] bytes, int offset, long value) {
        byte[] encoded = le32(value);
        System.arraycopy(encoded, 0, bytes, offset, 4);
    }
    private static String hex(byte[] bytes) {
        char[] chars = "0123456789abcdef".toCharArray();
        char[] result = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            int v = bytes[i] & 255;
            result[i * 2] = chars[v >>> 4];
            result[i * 2 + 1] = chars[v & 15];
        }
        return new String(result);
    }
}
