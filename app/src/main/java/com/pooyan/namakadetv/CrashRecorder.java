package com.pooyan.namakadetv;

import android.content.Context;
import android.content.SharedPreferences;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Local-only crash diagnostics recorder.
 * Persists ONLY sanitized metadata (UTC time, version, thread, exception class, and top stack frames).
 * Deliberately strips exception messages so URLs, tokens, paths, or user inputs are never persisted.
 */
final class CrashRecorder {
    private static final String PREF = "pooyan_crash_report";
    private static final String KEY_REPORT = "last_crash";
    private static final int MAX_FRAMES = 12;
    private static final AtomicBoolean INSTALLED = new AtomicBoolean(false);

    private CrashRecorder() {}

    static void install(Context context) {
        if (context == null || !INSTALLED.compareAndSet(false, true)) return;
        final Context app = context.getApplicationContext();
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            try {
                String report = formatSanitized(throwable, BuildConfig.VERSION_NAME,
                        thread == null ? "unknown" : thread.getName(), System.currentTimeMillis());
                app.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                        .putString(KEY_REPORT, report).commit();
            } catch (Throwable ignored) { }
            if (previous != null) previous.uncaughtException(thread, throwable);
        });
    }

    static String formatSanitized(Throwable throwable, String versionName, String threadName, long timestampMs) {
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US);
        fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
        String safeThread = threadName == null ? "unknown" : threadName.replaceAll("[^A-Za-z0-9._-]", "_");
        if (safeThread.length() > 40) safeThread = safeThread.substring(0, 40);
        StringBuilder out = new StringBuilder();
        out.append("نسخه: ").append(versionName == null ? "?" : versionName)
                .append(" · زمان: ").append(fmt.format(new Date(Math.max(0L, timestampMs))))
                .append("\nرشته: ").append(safeThread);
        Throwable current = throwable;
        int depth = 0;
        while (current != null && depth < 3) {
            out.append(depth == 0 ? "\nخطا: " : "\nعلت: ").append(current.getClass().getName());
            StackTraceElement[] frames = current.getStackTrace();
            if (frames != null) {
                int added = 0;
                for (StackTraceElement frame : frames) {
                    if (frame == null) continue;
                    String cls = frame.getClassName();
                    if (added >= MAX_FRAMES) break;
                    if (added < 4 || cls.startsWith("com.pooyan.") || cls.startsWith("androidx.media3.")) {
                        out.append("\n  at ").append(cls).append('.').append(frame.getMethodName())
                                .append(':').append(frame.getLineNumber());
                        added++;
                    }
                }
            }
            current = current.getCause();
            depth++;
        }
        String result = out.toString();
        return result.length() > 3000 ? result.substring(0, 3000) : result;
    }

    static String read(Context context) {
        if (context == null) return "";
        return context.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .getString(KEY_REPORT, "");
    }

    static void clear(Context context) {
        if (context == null) return;
        context.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .edit().remove(KEY_REPORT).apply();
    }
}
