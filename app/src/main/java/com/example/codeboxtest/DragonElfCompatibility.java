package com.example.codeboxtest;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;

/**
 * Read-only ELF program-header inspector for Android native binaries.
 * Only checks PT_LOAD alignment; APK ZIP alignment and runtime compatibility
 * must still be tested independently on a 16 KB page-size device.
 */
public final class DragonElfCompatibility {
    public static final class Result {
        public final boolean elf;
        public final boolean inspected;
        public final boolean supports16KAlignment;
        public final long minLoadAlignment;
        public final int segments;
        public final String details;

        Result(boolean elf, boolean inspected, boolean supports16KAlignment,
               long minLoadAlignment, int segments, String details) {
            this.elf = elf;
            this.inspected = inspected;
            this.supports16KAlignment = supports16KAlignment;
            this.minLoadAlignment = minLoadAlignment;
            this.segments = segments;
            this.details = details;
        }
    }

    private DragonElfCompatibility() { }

    public static Result inspect(File executable) {
        if (executable == null || !executable.isFile()) {
            return new Result(false, false, false, 0, 0, "Файл ELF не найден");
        }
        try {
            if (Files.isSymbolicLink(executable.toPath())) {
                return new Result(false, false, false, 0, 0, "Символическая ссылка запрещена");
            }
            try (RandomAccessFile f = new RandomAccessFile(executable, "r")) {
                long size = f.length();
                if (size < 64) return new Result(false, false, false, 0, 0, "Слишком короткий файл");
                if (f.readUnsignedByte() != 0x7f || f.readUnsignedByte() != 'E'
                        || f.readUnsignedByte() != 'L' || f.readUnsignedByte() != 'F') {
                    return new Result(false, false, false, 0, 0, "Не ELF-файл");
                }
                f.seek(4);
                int cls = f.readUnsignedByte();
                int data = f.readUnsignedByte();
                if ((cls != 1 && cls != 2) || (data != 1 && data != 2)) {
                    return new Result(true, false, false, 0, 0, "Неизвестный формат ELF");
                }
                boolean is64 = cls == 2;
                boolean little = data == 1;
                long offset = unsigned(f, is64 ? 32 : 28, is64 ? 8 : 4, little);
                int entrySize = (int) unsigned(f, is64 ? 54 : 42, 2, little);
                int entryCount = (int) unsigned(f, is64 ? 56 : 44, 2, little);
                int minEntry = is64 ? 56 : 32;
                if (entrySize < minEntry || entryCount < 1 || entryCount > 4096 || offset <= 0
                        || offset > size || ((long) entrySize) * entryCount > size - offset) {
                    return new Result(true, false, false, 0, 0,
                            "Некорректная или расширенная таблица ELF; требуется отдельная проверка");
                }
                long min = Long.MAX_VALUE;
                int loads = 0;
                for (int i = 0; i < entryCount; i++) {
                    long start = offset + ((long) i) * entrySize;
                    long type = unsigned(f, start, 4, little);
                    if (type == 1) { // PT_LOAD
                        long align = unsigned(f, start + (is64 ? 48 : 28), is64 ? 8 : 4, little);
                        if (align < min) min = align;
                        loads++;
                    }
                }
                if (loads == 0) return new Result(true, false, false, 0, 0, "Нет сегментов PT_LOAD");
                boolean aligned = min >= 16384 && min % 16384 == 0;
                return new Result(true, true, aligned, min, loads,
                        "ELF " + (is64 ? "64-bit" : "32-bit") + ", PT_LOAD: " + loads
                                + ", минимальный p_align: " + min + " байт; "
                                + (aligned ? "выравнивание PT_LOAD совместимо с 16 КБ"
                                : "выравнивание PT_LOAD НЕ подтверждает поддержку 16 КБ"));
            }
        } catch (IOException | SecurityException ex) {
            return new Result(false, false, false, 0, 0,
                    "Не удалось прочитать ELF: " + ex.getClass().getSimpleName() + ": " + ex.getMessage());
        }
    }

    private static long unsigned(RandomAccessFile f, long offset, int bytes, boolean little)
            throws IOException {
        f.seek(offset);
        long value = 0;
        for (int i = 0; i < bytes; i++) {
            int b = f.readUnsignedByte();
            if (little) value |= (long) b << (8 * i);
            else value = (value << 8) | b;
        }
        return value;
    }
}
