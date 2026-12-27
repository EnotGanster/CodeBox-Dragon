package com.example.codeboxtest;

import android.content.Context;

import java.io.File;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * One-command APK pipeline: AAPT2 -> ECJ -> D8 -> ZIP -> APK v2 signature.
 *
 * The proven builder and signer are kept in their dedicated classes. This
 * coordinator never modifies user projects, nor does it use CodeBox 5.
 * Call buildAndSign() only from a background thread.
 */
public final class DragonApkBuildFlow {
    private static final AtomicBoolean RUNNING = new AtomicBoolean(false);

    private DragonApkBuildFlow() { }

    public static final class Result {
        public final boolean success;
        public final File signedApk;
        public final String details;

        private Result(boolean success, File signedApk, String details) {
            this.success = success;
            this.signedApk = signedApk;
            this.details = details;
        }
    }

    public static Result buildAndSign(Context context, File project) {
        if (!RUNNING.compareAndSet(false, true)) {
            return new Result(false, null,
                    "CodeBox Dragon — сборка APK\n\nУже выполняется другая полная сборка.");
        }
        StringBuilder report = new StringBuilder("CodeBox Dragon — ПОЛНАЯ СБОРКА APK\n\n");
        try {
            if (context == null || project == null) {
                return fail(report, "Не выбран проект или Android Context");
            }
            report.append("Проект: ").append(project.getName()).append("\n");
            report.append("Режим: автономный APK / подпись v2\n\n");

            // Step 1: builder returns a real file only on successful completion.
            DragonApkBuilder.Result built = DragonApkBuilder.build(context, project);
            report.append("========== СБОРКА APK ==========\n")
                    .append(built.details).append("\n\n");
            if (!built.success || built.unsignedApk == null || !built.unsignedApk.isFile()) {
                return fail(report, "Сборка остановлена на этапе: " + built.stage
                        + ". Подпись и экспорт не запускались.");
            }

            // Step 2: the signer creates and cryptographically verifies the v2
            // block, using the same persistent AndroidKeyStore key as before.
            DragonApkBuilder.progress("Подпись APK…");
            DragonApkV2Signer.Result signed = DragonApkV2Signer.sign(
                    context, built.unsignedApk);
            report.append("========== ПОДПИСЬ И ПРОВЕРКА APK ==========\n")
                    .append(signed.details).append("\n\n");
            if (!signed.success || signed.signedApk == null || !signed.signedApk.isFile()) {
                return fail(report, "Подпись APK не прошла. Новый APK нельзя устанавливать.");
            }
            report.append("========== ГОТОВО ==========\n")
                    .append("Подписанный APK: ").append(signed.signedApk.getAbsolutePath())
                    .append("\nРазмер: ").append(signed.signedApk.length())
                    .append(" байт\n")
                    .append("УСПЕХ: сборка, подпись и проверка выполнены внутри CodeBox Dragon.\n")
                    .append("Экспорт и установка выполняются отдельно с согласия пользователя.");
            return new Result(true, signed.signedApk, report.toString());
        } catch (Exception | LinkageError e) {
            return fail(report, "Неожиданная ошибка: " + e);
        } finally {
            RUNNING.set(false);
        }
    }

    private static Result fail(StringBuilder report, String reason) {
        report.append("\nОШИБКА: ").append(reason);
        return new Result(false, null, report.toString());
    }
}
