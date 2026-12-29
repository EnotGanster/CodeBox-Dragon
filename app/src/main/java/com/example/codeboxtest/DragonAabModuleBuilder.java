package com.example.codeboxtest;

import android.content.Context;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Preview 08: build the base module using the same ECJ/D8 pipeline as APK. */
public final class DragonAabModuleBuilder {
    private DragonAabModuleBuilder() {}
    public static final class Result {
        public final boolean success;
        public final String details, stage;
        public final File baseModuleZip;
        private Result(DragonApkBuilder.Result r) {
            success = r.success;
            details = r.details;
            stage = r.stage;
            baseModuleZip = r.unsignedApk;
        }
    }
    public static Result prepare(Context context, File project) {
        return new Result(DragonApkBuilder.compileProject(context, project, true));
    }

    // Only internal packaging accepts the hidden probe. Project import and export stay restricted.
    static boolean validOutputName(String name) {
        return name.matches("[A-Za-z][A-Za-z0-9_]{0,49}") ||
               name.matches("[.]dragon-check-[a-f0-9]{32}");
    }

    static File pack(File proto, File dexDir, File out, Map<String,File> libs) throws IOException {
        if (!DragonAabModuleBuilder.validOutputName(out.getName()) ||
                !out.getCanonicalFile().equals(out.getAbsoluteFile()))
            throw new IOException("Недопустимый путь модуля");
        File target = new File(out, out.getName() + "-base-module.zip");
        if (Files.isSymbolicLink(target.toPath())) throw new IOException("Ссылка вместо модуля");
        File tmp = File.createTempFile(".base-", ".tmp", out);
        Set<String> names = new HashSet<String>();
        long left = 450L * 1024 * 1024;
        try {
            try (ZipFile input = new ZipFile(proto);
                 ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))) {
                Enumeration<? extends ZipEntry> items = input.entries();
                while (items.hasMoreElements()) {
                    ZipEntry e = items.nextElement();
                    if (e.isDirectory()) continue;
                    String n = e.getName();
                    if ("AndroidManifest.xml".equals(n)) n = "manifest/AndroidManifest.xml";
                    else if (!"resources.pb".equals(n) && !n.startsWith("res/") && !n.startsWith("assets/"))
                        throw new IOException("Неизвестная запись AAPT2: " + n);
                    if ((n.equals("manifest/AndroidManifest.xml") || n.equals("resources.pb")) && e.getSize() <= 0)
                        throw new IOException("Пустая запись: " + n);
                    try (InputStream in = input.getInputStream(e)) {
                        left = add(zip, names, n, in, left, e.getCrc());
                    }
                }
                if (!names.contains("manifest/AndroidManifest.xml") || !names.contains("resources.pb"))
                    throw new IOException("Нужны манифест и resources.pb от AAPT2 --proto-format");
                for(Map.Entry<String,File> lib:libs.entrySet()) {
                    try(InputStream in=new FileInputStream(lib.getValue())) {
                        left=add(zip,names,lib.getKey(),in,left,-1);
                    }
                }
                File[] files = dexDir.listFiles();
                if (files == null || files.length == 0) throw new IOException("Нет DEX");
                for (int i = 1; i <= files.length; i++) {
                    String name = i == 1 ? "classes.dex" : "classes" + i + ".dex";
                    File f = new File(dexDir, name);
                    if (!f.isFile() || Files.isSymbolicLink(f.toPath()) || f.length() < 112)
                        throw new IOException("Нет корректного " + name);
                    try (BufferedInputStream in = new BufferedInputStream(new FileInputStream(f))) {
                        in.mark(8);
                        if (new DataInputStream(in).readInt() != 0x6465780a) throw new IOException("Ошибка DEX");
                        in.reset();
                        left = add(zip, names, "dex/" + name, in, left, -1);
                    }
                }
            }
            if (tmp.length() > 450L * 1024 * 1024) throw new IOException("Превышен размер ZIP");
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return target;
        } finally { Files.deleteIfExists(tmp.toPath()); }
    }
    private static long add(ZipOutputStream zip, Set<String> names, String name,
                            InputStream in, long left, long expected) throws IOException {
        if (name.length() > 512 || name.indexOf('\\') >= 0 || name.indexOf(':') >= 0
                || names.size() >= 25000 || !names.add(name)) throw new IOException("Недопустимая запись: " + name);
        for (String part : name.split("/", -1))
            if (part.isEmpty() || part.equals(".") || part.equals("..")) throw new IOException("Ошибка пути");
        zip.putNextEntry(new ZipEntry(name));
        CRC32 crc = new CRC32();
        byte[] buf = new byte[32768];
        int n;
        while ((n = in.read(buf)) != -1) {
            if ((left -= n) < 0) throw new IOException("Модуль больше 450 МиБ");
            crc.update(buf, 0, n);
            zip.write(buf, 0, n);
        }
        if (expected >= 0 && crc.getValue() != expected) throw new IOException("Ошибка CRC: " + name);
        zip.closeEntry();
        return left;
    }
}
