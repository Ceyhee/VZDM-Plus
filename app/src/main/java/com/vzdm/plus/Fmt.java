package com.vzdm.plus;

import java.util.Calendar;
import java.util.Locale;

public final class Fmt {
    private static final String[] MONTHS_ID = {
            "Jan", "Feb", "Mar", "Apr", "Mei", "Jun",
            "Jul", "Agu", "Sep", "Okt", "Nov", "Des"
    };

    private Fmt() {
    }

    public static String dateTimeShort(long epochMs) {
        if (epochMs <= 0L) {
            return "-";
        }
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(epochMs);
        int day = c.get(Calendar.DAY_OF_MONTH);
        String mon = MONTHS_ID[c.get(Calendar.MONTH)];
        int hour = c.get(Calendar.HOUR_OF_DAY);
        int min = c.get(Calendar.MINUTE);
        Calendar now = Calendar.getInstance();
        if (c.get(Calendar.YEAR) != now.get(Calendar.YEAR)) {
            return String.format(Locale.US, "%d %s %d · %02d:%02d", day, mon, c.get(Calendar.YEAR), hour, min);
        }
        return String.format(Locale.US, "%d %s · %02d:%02d", day, mon, hour, min);
    }

    public static String dateTimeFull(long epochMs) {
        if (epochMs <= 0L) {
            return "-";
        }
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(epochMs);
        return String.format(Locale.US, "%d %s %d, %02d:%02d:%02d",
                c.get(Calendar.DAY_OF_MONTH),
                MONTHS_ID[c.get(Calendar.MONTH)],
                c.get(Calendar.YEAR),
                c.get(Calendar.HOUR_OF_DAY),
                c.get(Calendar.MINUTE),
                c.get(Calendar.SECOND));
    }

    public static String bytes(long bytes) {
        if (bytes < 0) {
            return "?";
        }
        if (bytes < 1024L) {
            return bytes + " B";
        }
        double value = bytes;
        String[] units = {"KB", "MB", "GB", "TB"};
        int unitIdx = -1;
        while (value >= 1024.0d && unitIdx < units.length - 1) {
            value /= 1024.0d;
            unitIdx++;
        }
        return String.format(Locale.US, value >= 100.0d ? "%.0f %s" : "%.1f %s", value, units[unitIdx]);
    }

    public static String eta(long seconds) {
        if (seconds < 0) {
            return "--:--";
        }
        if (seconds >= 3600) {
            return String.format(Locale.US, "%d:%02d:%02d",
                    seconds / 3600, (seconds % 3600) / 60, seconds % 60);
        }
        return String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60);
    }

    public static String duration(double seconds) {
        if (seconds <= 0) {
            return "-";
        }
        return eta(Math.round(seconds));
    }

    public static String bitrate(long bps) {
        if (bps <= 0) {
            return "";
        }
        if (bps >= 1_000_000L) {
            return String.format(Locale.US, "%.1f Mbps", bps / 1_000_000.0d);
        }
        return String.format(Locale.US, "%d Kbps", bps / 1000L);
    }

    public static String extension(String fileName) {
        if (fileName == null) {
            return "FILE";
        }
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) {
            return "FILE";
        }
        String ext = fileName.substring(dot + 1).toUpperCase(Locale.US);
        return ext.length() > 5 ? ext.substring(0, 5) : ext;
    }

    public static String speed(long bps) {
        if (bps <= 0) {
            return "0 KB/s";
        }
        return bytes(bps) + "/s";
    }

    public static String categoryFor(String fileName, String mimeType) {
        String ext = "";
        if (fileName != null) {
            int dot = fileName.lastIndexOf('.');
            if (dot >= 0 && dot < fileName.length() - 1) {
                ext = fileName.substring(dot + 1).toLowerCase(Locale.US);
            }
        }
        String mime = mimeType != null ? mimeType.toLowerCase(Locale.US) : "";
        if (mime.startsWith("video/") || ext.equals("mp4") || ext.equals("mkv") || ext.equals("webm")
                || ext.equals("mov") || ext.equals("avi") || ext.equals("flv") || ext.equals("m4v")
                || ext.equals("3gp") || ext.equals("ts") || ext.equals("m3u8")) {
            return "Video";
        }
        if (mime.startsWith("audio/") || ext.equals("mp3") || ext.equals("m4a") || ext.equals("aac")
                || ext.equals("flac") || ext.equals("ogg") || ext.equals("opus") || ext.equals("wav")) {
            return "Audio";
        }
        if (mime.startsWith("image/") || ext.equals("jpg") || ext.equals("jpeg") || ext.equals("png")
                || ext.equals("gif") || ext.equals("webp") || ext.equals("avif") || ext.equals("svg")) {
            return "Gambar";
        }
        if (ext.equals("apk") || ext.equals("xapk") || ext.equals("apks")
                || mime.equals("application/vnd.android.package-archive")) {
            return "Aplikasi";
        }
        if (ext.equals("zip") || ext.equals("rar") || ext.equals("7z") || ext.equals("tar")
                || ext.equals("gz") || ext.equals("bz2") || ext.equals("xz") || ext.equals("zst")
                || ext.equals("iso")) {
            return "Arsip";
        }
        if (ext.equals("pdf") || ext.equals("epub") || ext.equals("doc") || ext.equals("docx")
                || ext.equals("xls") || ext.equals("xlsx") || ext.equals("ppt") || ext.equals("pptx")
                || ext.equals("txt") || ext.equals("csv")) {
            return "Dokumen";
        }
        return "Lainnya";
    }
}
