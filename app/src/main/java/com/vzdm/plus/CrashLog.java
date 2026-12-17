package com.vzdm.plus;

import android.content.Context;
import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public final class CrashLog {
    private CrashLog() {
    }

    private static File file(Context context) {
        return new File(context.getFilesDir(), "last-crash.txt");
    }

    public static void install(Context context) {
        final Context app = context.getApplicationContext();
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            record(app, throwable);
            if (prev != null) {
                prev.uncaughtException(thread, throwable);
            }
        });
    }

    public static String readAndClear(Context context) {
        try {
            File f = file(context);
            if (!f.exists()) {
                return null;
            }
            String text = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            f.delete();
            return text;
        } catch (Exception e) {
            return null;
        }
    }

    public static void record(Context context, Throwable th) {
        try {
            StringWriter sw = new StringWriter();
            th.printStackTrace(new PrintWriter(sw));
            try (FileWriter fw = new FileWriter(file(context))) {
                fw.write(sw.toString());
            }
        } catch (Exception ignored) {
        }
    }
}
