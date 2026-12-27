package com.example.codeboxtest;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.res.Configuration;
import android.os.Build;
import android.system.Os;
import android.system.OsConstants;

import java.io.File;
import java.nio.file.Files;

/**
 * Stage 14.3: read-only compatibility audit for Android 12–16 and large screens.
 * This is NOT a proof of compatibility on devices that were not tested.
 * Does not modify SDK target, permissions, files, signing keys or user projects.
 */
public final class DragonCompatibilityInspector {
    public static final class Result {
        public final int status; // DragonSettingsDiagnostics.OK/WARNING/ERROR
        public final String title;
        public final String details;
        public Result(int status, String title, String details) {
            this.status = status;
            this.title = title;
            this.details = details;
        }
    }

    private DragonCompatibilityInspector() { }

    public static Result inspect(Context context) {
        if (context == null) return new Result(DragonSettingsDiagnostics.ERROR,
                "Нет Context", "Ошибка: контекст приложения отсутствует");
        Context app = context.getApplicationContext();
        if (app == null) app = context;
        int sdk = Build.VERSION.SDK_INT;
        ApplicationInfo ai = app.getApplicationInfo();
        int target = ai == null ? 0 : ai.targetSdkVersion;
        Configuration cfg = app.getResources().getConfiguration();
        int width = cfg == null ? 0 : cfg.screenWidthDp;
        int height = cfg == null ? 0 : cfg.screenHeightDp;
        int smallest = cfg == null ? 0 : cfg.smallestScreenWidthDp;
        int available = width;
        if (available <= 0) {
            android.util.DisplayMetrics dm = app.getResources().getDisplayMetrics();
            if (dm.density > 0) available = (int) (dm.widthPixels / dm.density);
        }
        boolean wide = available >= 720;
        int warnings = 0;
        int errors = 0;
        StringBuilder sb = new StringBuilder("CODEBOX DRAGON — СОВМЕСТИМОСТЬ ANDROID\n\n");
        sb.append("Android API устройства: ").append(sdk).append('\n');
        sb.append("targetSdkVersion Dragon: ").append(target).append('\n');
        sb.append("minSdkVersion: проверяется по конфигурации проекта, не выводится из версии устройства\n");
        sb.append("ABI устройства: ");
        if (Build.SUPPORTED_ABIS != null) {
            for (int i = 0; i < Build.SUPPORTED_ABIS.length; i++) {
                if (i != 0) sb.append(", ");
                sb.append(Build.SUPPORTED_ABIS[i]);
            }
        }
        sb.append("\n\n=== ЭКРАН И ПЛАНШЕТ ===\n")
          .append("Доступная ширина: ").append(available).append(" dp\n")
          .append("Ширина по Configuration: ").append(width).append(" dp\n")
          .append("Высота: ").append(height).append(" dp\n")
          .append("smallestScreenWidthDp: ").append(smallest).append(" dp\n")
          .append("Макет настроек: ").append(wide ? "широкий, 2 колонки" : "компактный, 1 колонка")
          .append("\n");
        if (available <= 0) {
            warnings++;
            sb.append("! Размер окна не получен: адаптация требует визуальной проверки\n");
        }
        sb.append("Адаптация остальных экранов IDE проверяется отдельно.\n\n");

        sb.append("=== AAPT2 И ЗАПУСК ELF ===\n");
        File root = new File(app.getFilesDir(), "build-tools");
        DragonNativeAapt2Probe.Result aapt2 = DragonNativeAapt2Probe.inspect(app);
        sb.append(aapt2.details);
        if (aapt2.selected == null) {
            errors++;
            sb.append("✗ Для текущего targetSdk нет подтверждённого исполняемого AAPT2.\n");
        } else if (!aapt2.canUseForFutureTarget) {
            warnings++;
            sb.append("! Для будущего targetSdk 29+ нативная поставка ещё не готова.\n");
        }
        if (aapt2.selected != null) {
            DragonElfCompatibility.Result elf = DragonElfCompatibility.inspect(aapt2.selected);
            sb.append("ELF: ").append(elf.details).append('\n');
            if (!elf.inspected || !elf.supports16KAlignment) {
                warnings++;
                sb.append("! Выравнивание AAPT2 для 16 КБ не подтверждено.\n");
            }
        }

        sb.append("\n=== DEX / ДИНАМИЧЕСКАЯ ЗАГРУЗКА ===\n");
        String[] dexNames = {"ecj-dex.jar", "d8.jar", "bundletool.jar"};
        int protectedDex = 0;
        for (String name : dexNames) {
            File file = new File(root, name);
            if (!isSafeFile(file)) {
                warnings++;
                sb.append("! ").append(name).append(": отсутствует или небезопасный путь\n");
            } else {
                boolean writable = file.canWrite();
                if (!writable) protectedDex++;
                sb.append(writable ? "! " : "✓ ").append(name)
                  .append(": ").append(writable ? "доступен для записи" : "только чтение")
                  .append(" (файловая система)\n");
                if (writable && target >= 34) {
                    errors++;
                    sb.append("✗ При targetSdk 34+ DEX/JAR для динамической загрузки "
                            + "должен быть помечен только для чтения до загрузки.\n");
                } else if (writable) {
                    warnings++;
                    sb.append("! Перед переходом на targetSdk 34+ нужна безопасная "
                            + "установка read-only с проверкой целостности.\n");
                }
            }
        }
        sb.append("DEX только для чтения: ").append(protectedDex).append(" из 3.\n");
        if (protectedDex == 3) {
            sb.append("✓ Права файлов подготовлены к ограничениям DCL для targetSdk 34+.\n");
        } else {
            sb.append("! При запуске Dragon проверенные встроенные DEX должны быть "
                    + "защищены автоматически. Посмотрите журнал автозагрузки.\n");
        }
        sb.append("Проверка прав не подтверждает целостность архива или "
                + "реальную загрузку DEX.\n");

        sb.append("\n=== СТРАНИЦЫ ПАМЯТИ И 16 КБ ===\n");
        long page = pageSize();
        sb.append("Размер страницы на устройстве: ")
                .append(page > 0 ? String.valueOf(page) + " байт" : "не определён")
                .append('\n');
        if (page == 16384) sb.append("Устройство работает с размером страницы 16 КБ.\n");
        else if (page == 4096) sb.append("Устройство работает с размером страницы 4 КБ.\n");
        else { warnings++; sb.append("! Необычный или неизвестный размер страницы.\n"); }
        sb.append("Проверка PT_LOAD для AAPT2 НЕ проверяет ZIP alignment и "
                + "все нативные библиотеки APK. Нужен тест на устройстве с 16 КБ.\n");

        sb.append("\n=== СИСТЕМНАЯ УСТАНОВКА APK ===\n");
        if (sdk >= 26) {
            try {
                boolean enabled = app.getPackageManager().canRequestPackageInstalls();
                sb.append("Разрешение на установку из этого источника: ")
                        .append(enabled ? "разрешено" : "не разрешено").append('\n');
                if (!enabled) sb.append("Разрешение запрашивается пользователем при установке APK.\n");
            } catch (Exception e) {
                warnings++;
                sb.append("! Статус разрешения не определён: ").append(e).append('\n');
            }
        }
        sb.append("\nВывод касается этого устройства и текущего targetSdk. "
                + "Android 13–16 и планшеты нужно проверять на реальных устройствах.\n")
          .append("Диагностика не меняет файлы, разрешения, ключи или targetSdk.\n");

        int status = errors > 0 ? DragonSettingsDiagnostics.ERROR :
                warnings > 0 ? DragonSettingsDiagnostics.WARNING : DragonSettingsDiagnostics.OK;
        return new Result(status,
                errors > 0 ? "Есть несовместимые механизмы" :
                        warnings > 0 ? "Есть ограничения для новых Android" :
                                "Основные условия совместимости выполнены",
                sb.toString());
    }

    private static boolean isSafeFile(File file) {
        try {
            return file != null && file.isFile() && file.length() > 0
                    && !Files.isSymbolicLink(file.toPath());
        } catch (Exception ignored) {
            return false;
        }
    }

    private static long pageSize() {
        try {
            return Os.sysconf(OsConstants._SC_PAGESIZE);
        } catch (Throwable ignored) {
            return -1;
        }
    }
}
