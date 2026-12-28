package com.example.codeboxtest;

import android.content.Context;
import android.content.res.AssetManager;
import dalvik.system.DexClassLoader;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.Certificate;

/**
 * Read-only checks for CodeBox Dragon settings. Every check may read files or
 * start an AAPT2 process: ALWAYS call it on a worker thread, never the UI thread.
 * Real APK/AAB end-to-end builds remain in BuildToolsScreen for a selected project.
 */
public final class DragonSettingsDiagnostics {
    public static final int OVERVIEW = 0;
    public static final int APK = 1;
    public static final int AAB = 2;
    public static final int SIGNING = 3;
    public static final int STARTUP = 4;
    public static final int COMPATIBILITY = 5;

    public static final int ERROR = 0;
    public static final int WARNING = 1;
    public static final int OK = 2;

    private static final String APK_ALIAS = DragonKeys.APK;
    private static final String AAB_ALIAS = DragonKeys.AAB;

    public static final class Result {
        public final int state;
        public final String title;
        public final String details;
        public Result(int state, String title, String details) {
            this.state = state;
            this.title = title;
            this.details = details;
        }
    }

    private DragonSettingsDiagnostics() { }

    public static Result inspect(Context context, int section) {
        if (context == null) return new Result(ERROR, "Нет контекста", "Context отсутствует");
        Context app = context.getApplicationContext();
        if (app == null) app = context;
        try {
            switch (section) {
                case APK: return apk(app);
                case AAB: return aab(app);
                case SIGNING: return signing(app);
                case STARTUP: return startup(app);
                case COMPATIBILITY: return compatibility(app);
                default: return overview(app);
            }
        } catch (Throwable error) {
            return new Result(ERROR, "Ошибка диагностики",
                    error.getClass().getSimpleName() + ": " + error.getMessage());
        }
    }

    private static Result overview(Context app) {
        Result apk = apk(app);
        Result aab = aab(app);
        Result signing = signing(app);
        Result startup = startup(app);
        Result compatibility = compatibility(app);
        int state = Math.min(apk.state, Math.min(aab.state,
                Math.min(signing.state, Math.min(startup.state, compatibility.state))));
        StringBuilder sb = new StringBuilder("CODEBOX DRAGON — АВТОПРОВЕРКА\n\n");
        appendBrief(sb, "APK / компиляторы", apk);
        appendBrief(sb, "AAB / Bundletool", aab);
        appendBrief(sb, "Подпись / сертификаты", signing);
        appendBrief(sb, "Первый запуск / установка", startup);
        appendBrief(sb, "Совместимость Android", compatibility);
        String fullApkState = DragonStartupCheck.state(app);
        sb.append("Полная APK-самопроверка: ").append(fullApkState).append('\n');
        sb.append("\nДля подробностей откройте соответствующий раздел.\n")
                .append("Автопроверка не заменяет полную сборку проекта и не подтверждает Google Play.");
        return new Result(state, state == OK ? "Проверки пройдены" :
                state == WARNING ? "Есть замечания" : "Найдены ошибки", sb.toString());
    }

    private static void appendBrief(StringBuilder sb, String label, Result r) {
        sb.append(r.state == OK ? "✓ " : r.state == WARNING ? "! " : "✗ ")
                .append(label).append(": ").append(r.title).append('\n');
    }

    private static Result apk(Context app) {
        ToolchainInspector.Report report = ToolchainInspector.inspect(app);
        boolean ready = report.androidJarPresent && report.aapt2Present
                && report.ecjPresent && report.d8Present;
        // AAPT2 was executed by ToolchainInspector, ECJ/D8 are verified as DEX archives.
        return new Result(ready ? OK : ERROR,
                ready ? "Инструменты APK готовы" : "Не все инструменты APK доступны",
                report.details + "\nПроверены файлы DEX и запуск AAPT2 version. "
                        + "Полный тест компиляции запускается отдельно из проекта.\n");
    }

    private static Result aab(Context app) {
        StringBuilder sb = new StringBuilder("BUNDLETOOL / AAB\n\n");
        File runtime = new File(new File(app.getFilesDir(), "build-tools"), "bundletool.jar");
        boolean trusted = DragonBundletoolIntegrity.isTrusted(runtime);
        sb.append("Установленный Bundletool DEX (SHA-256): ")
                .append(trusted ? "OK" : "НЕ ПРОВЕРЕН").append('\n');
        if (runtime.isFile()) sb.append("Размер: ").append(runtime.length()).append(" байт\n");
        sb.append("Ожидаемая SHA-256: ")
                .append(DragonBundletoolIntegrity.EXPECTED_SHA256).append('\n');
        int embedded = checkEmbeddedBundletool(app, sb);

        boolean loadable = false;
        if (trusted) {
            try {
                File cache = new File(app.getCodeCacheDir(), "dragon-settings-dex");
                if (!cache.isDirectory() && !cache.mkdirs()) throw new IOException("Нет каталога кэша DEX");
                DexClassLoader loader = new DexClassLoader(runtime.getAbsolutePath(),
                        cache.getAbsolutePath(), null, app.getClassLoader());
                loader.loadClass("com.android.tools.build.bundletool.commands.ValidateBundleCommand");
                loader.loadClass("com.android.tools.build.bundletool.commands.BuildApksCommand");
                loadable = true;
            } catch (Throwable error) {
                sb.append("Загрузка классов Bundletool: ОШИБКА (")
                        .append(error.getClass().getSimpleName()).append(")\n");
            }
        }
        if (loadable) sb.append("Загрузка ValidateBundleCommand/BuildApksCommand: OK\n");
        sb.append("Подпись AAB: JAR/CMS, самостоятельный механизм Dragon.\n")
          .append("Universal APK: Bundletool без подписи → DragonApkV2Signer.\n\n")
          .append("Это проверка runtime и доставки, а не выполнение validate на конкретном AAB.\n");
        int state = (!trusted || !loadable) ? ERROR : embedded == 2 ? OK : WARNING;
        return new Result(state,
                state == OK ? "Bundletool готов и встроен" :
                        state == WARNING ? "Bundletool работает, но встроенная копия не подтверждена" :
                        "Bundletool DEX не готов", sb.toString());
    }

    /** 2 = embedded and exact hash, 1 = embedded but bad/unknown, 0 = absent. */
    private static int checkEmbeddedBundletool(Context app, StringBuilder sb) {
        InputStream source = null;
        String where = "";
        try {
            int raw = DragonRaw.id(app, "dragon_tool_bundletool");
            if (raw != 0) {
                source = DragonRaw.open(app, raw);
                where = "res/raw/dragon_tool_bundletool.jar";
            } else {
                String[] assets = app.getAssets().list("toolchain");
                boolean found = false;
                if (assets != null) for (String name : assets) {
                    if ("bundletool.jar".equals(name)) { found = true; break; }
                }
                if (found) {
                    source = app.getAssets().open("toolchain/bundletool.jar", AssetManager.ACCESS_STREAMING);
                    where = "assets/toolchain/bundletool.jar";
                }
            }
            if (source == null) {
                sb.append("Встроенный Bundletool DEX: НЕТ\n")
                  .append("Для чистой установки нужен проверенный файл в res/raw или assets.\n");
                return 0;
            }
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            long length = 0;
            try (InputStream in = source) {
                byte[] buffer = new byte[32768];
                int n;
                while ((n = in.read(buffer)) != -1) {
                    length += n;
                    if (length > 180L * 1024 * 1024) throw new IOException("Встроенный DEX слишком большой");
                    digest.update(buffer, 0, n);
                }
            }
            source = null;
            String value = toHex(digest.digest());
            boolean ok = DragonBundletoolIntegrity.EXPECTED_SHA256.equals(value);
            sb.append("Встроен в APK (источник): ").append(where).append('\n')
              .append("Размер ресурса: ").append(length).append(" байт\n")
              .append("SHA-256 встроенного ресурса: ").append(ok ? "OK" : "НЕ СОВПАДАЕТ")
              .append('\n');
            return ok ? 2 : 1;
        } catch (Exception error) {
            sb.append("Ошибка проверки встроенного DEX: ").append(error.getMessage()).append('\n');
            return 1;
        } finally {
            if (source != null) try { source.close(); } catch (Exception ignored) { }
        }
    }

    private static String toHex(byte[] bytes) {
        final char[] chars = "0123456789abcdef".toCharArray();
        char[] out = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            int n = bytes[i] & 255;
            out[i * 2] = chars[n >>> 4];
            out[i * 2 + 1] = chars[n & 15];
        }
        return new String(out);
    }

    private static Result signing(Context app) {
        StringBuilder sb = new StringBuilder("ПОДПИСЬ / ANDROID KEYSTORE\n\n");
        try {
            KeyStore store = KeyStore.getInstance("AndroidKeyStore");
            store.load(null);
            boolean apk = appendKey(sb, store, "APK v2", APK_ALIAS);
            boolean aab = appendKey(sb, store, "AAB JAR/CMS", AAB_ALIAS);
            sb.append("\nПриватные ключи AndroidKeyStore не экспортируются.\n")
              .append("При переносе Dragon на другое устройство сертификат будет другим.\n")
              .append("Наличие ключей НЕ заменяет подпись и проверку готового APK/AAB.\n");
            if (!apk || !aab) sb.append(DragonKeys.lastFailure);
            int state = apk && aab ? OK : DragonKeys.lastFailure.isEmpty() ? WARNING : ERROR;
            return new Result(state, state == OK ? "Подписи APK и AAB проверены" :
                    "Проверьте подготовку ключей", sb.toString());
        } catch (Exception error) {
            sb.append("AndroidKeyStore: ").append(error.getMessage());
            return new Result(ERROR, "Ошибка AndroidKeyStore", sb.toString());
        }
    }

    private static boolean appendKey(StringBuilder sb, KeyStore store, String label, String alias)
            throws Exception {
        Certificate certificate = store.getCertificate(alias);
        boolean found = store.containsAlias(alias) && certificate != null;
        sb.append(label).append(": ").append(found ? "сертификат найден" : "ключ не создан").append('\n');
        if (found) {
            DragonKeys.verify(store, alias);
            sb.append("Пробная подпись проверена\n");
            sb.append("SHA-256 сертификата: ")
              .append(toHex(MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded())))
              .append('\n');
        }
        return found;
    }

    private static Result compatibility(Context app) {
        DragonCompatibilityInspector.Result found = DragonCompatibilityInspector.inspect(app);
        return new Result(found.status, found.title, found.details);
    }

    private static Result startup(Context app) {
        String status = DragonApplication.getToolchainStatus(app);
        String report = DragonApplication.getToolchainReport(app);
        String details = "АВТОПОДГОТОВКА ИНСТРУМЕНТОВ ПРИ ЗАПУСКЕ\n\nСтатус: " + status
                + "\n\n" + report + "\n\nПолная APK-самопроверка: "
                + DragonStartupCheck.state(app)
                + "\n\nЭто журнал фоновой установки инструментов, "
                + "а не подтверждение сборки APK или AAB.\n";
        int state = DragonApplication.STATUS_ERROR.equals(status) ? ERROR :
                DragonApplication.STATUS_JAVA_DEX_READY.equals(status) ? OK : WARNING;
        return new Result(state, state == OK ? "Автоподготовка завершена" :
                state == WARNING ? "Подготовка ещё выполняется или неполная" :
                        "Ошибка автоподготовки", details);
    }
}
