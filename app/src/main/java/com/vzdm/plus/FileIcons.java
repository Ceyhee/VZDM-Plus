package com.vzdm.plus;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;

/**
 * Custom minimalist vector file-format icon engine.
 * Identifies file category from extension/MIME/HLS flag and renders a crisp geometric
 * 24x24 vector icon + harmonious semantic tint + subtle micro extension tag.
 */
public final class FileIcons {
    public enum Format {
        VIDEO,
        HLS,
        AUDIO,
        IMAGE,
        ARCHIVE,
        APK,
        PDF,
        DOCUMENT,
        SPREADSHEET,
        SLIDE,
        DISC,
        EXECUTABLE,
        DATA,
        CODE,
        GENERIC
    }

    private FileIcons() {
    }

    public static Format detect(String fileName, String mimeType, boolean isHls) {
        if (isHls) {
            return Format.HLS;
        }
        String ext = extractExt(fileName);
        String mime = mimeType != null ? mimeType.toLowerCase(Locale.US) : "";

        if (ext.equals("m3u8") || ext.equals("m3u") || mime.contains("mpegurl")) {
            return Format.HLS;
        }
        if (mime.startsWith("video/") || isIn(ext, "mp4", "mkv", "webm", "mov", "avi", "flv", "m4v", "3gp", "ts", "wmv", "m4s")) {
            return Format.VIDEO;
        }
        if (mime.startsWith("audio/") || isIn(ext, "mp3", "m4a", "aac", "flac", "ogg", "opus", "wav", "wma", "amr")) {
            return Format.AUDIO;
        }
        if (mime.startsWith("image/") || isIn(ext, "jpg", "jpeg", "png", "gif", "webp", "avif", "svg", "bmp", "ico", "heic")) {
            return Format.IMAGE;
        }
        if (isIn(ext, "apk", "xapk", "apks", "aab") || mime.equals("application/vnd.android.package-archive")) {
            return Format.APK;
        }
        if (isIn(ext, "zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "zst", "lz4", "cab")
                || mime.contains("zip") || mime.contains("rar") || mime.contains("7z")
                || mime.contains("gzip") || mime.contains("tar")) {
            return Format.ARCHIVE;
        }
        if (ext.equals("pdf") || mime.equals("application/pdf")) {
            return Format.PDF;
        }
        if (isIn(ext, "xls", "xlsx", "ods", "csv") || mime.contains("spreadsheet")) {
            return Format.SPREADSHEET;
        }
        if (isIn(ext, "ppt", "pptx", "odp", "key") || mime.contains("presentation")) {
            return Format.SLIDE;
        }
        if (isIn(ext, "doc", "docx", "odt", "rtf", "epub", "txt", "md", "srt", "vtt")
                || mime.contains("wordprocessing") || mime.equals("application/epub+zip") || mime.equals("text/plain")) {
            return Format.DOCUMENT;
        }
        if (isIn(ext, "iso", "img", "dmg") || mime.contains("iso9660") || mime.contains("diskimage")) {
            return Format.DISC;
        }
        if (isIn(ext, "exe", "msi", "deb", "rpm", "appimage", "sh", "bat", "pkg")) {
            return Format.EXECUTABLE;
        }
        if (isIn(ext, "json", "xml", "html", "htm", "css", "js", "ts", "py", "java", "kt", "c", "cpp", "h", "go", "rs", "sql", "yaml", "yml", "toml")) {
            return Format.CODE;
        }
        if (isIn(ext, "dat", "bin", "pak", "obb", "rom", "sav", "db", "sqlite")) {
            return Format.DATA;
        }
        return Format.GENERIC;
    }

    public static int colorFor(Context ctx, Format format) {
        boolean light = Ui.isLight(ctx);
        switch (format) {
            case VIDEO:       return Color.parseColor(light ? "#0284C7" : "#38BDF8");
            case HLS:         return Color.parseColor(light ? "#0891B2" : "#22D3EE");
            case AUDIO:       return Color.parseColor(light ? "#9333EA" : "#C084FC");
            case IMAGE:       return Color.parseColor(light ? "#DB2777" : "#F472B6");
            case ARCHIVE:     return Color.parseColor(light ? "#D97706" : "#FBBF24");
            case APK:         return Color.parseColor(light ? "#16A34A" : "#4ADE80");
            case PDF:         return Color.parseColor(light ? "#DC2626" : "#F87171");
            case DOCUMENT:    return Color.parseColor(light ? "#2563EB" : "#60A5FA");
            case SPREADSHEET: return Color.parseColor(light ? "#059669" : "#34D399");
            case SLIDE:       return Color.parseColor(light ? "#EA580C" : "#FB923C");
            case DISC:        return Color.parseColor(light ? "#4F46E5" : "#818CF8");
            case EXECUTABLE:  return Color.parseColor(light ? "#7C3AED" : "#A78BFA");
            case DATA:        return Color.parseColor(light ? "#475569" : "#94A3B8");
            case CODE:        return Color.parseColor(light ? "#0D9488" : "#2DD4BF");
            default:          return Ui.accent(ctx);
        }
    }

    public static String labelFor(Format format) {
        switch (format) {
            case VIDEO: return "Video";
            case HLS: return "HLS Stream";
            case AUDIO: return "Audio";
            case IMAGE: return "Gambar";
            case ARCHIVE: return "Arsip";
            case APK: return "Aplikasi";
            case PDF: return "PDF";
            case DOCUMENT: return "Dokumen";
            case SPREADSHEET: return "Tabel";
            case SLIDE: return "Slide";
            case DISC: return "Citra Disk";
            case EXECUTABLE: return "Program";
            case DATA: return "Data";
            case CODE: return "Kode";
            default: return "Berkas";
        }
    }

    public static Drawable drawable(Context ctx, Format format, int sizeDp, int color) {
        return new FormatDrawable(format, Ui.dp(ctx, sizeDp), color);
    }

    /**
     * Reusable sleek square tile displaying the format vector icon + compact extension micro-label.
     */
    public static final class Badge {
        public final LinearLayout root;
        private final ImageView iconView;
        private final TextView extView;
        private final int iconDp;

        public Badge(Context ctx, int tileSizeDp) {
            this.iconDp = tileSizeDp >= 48 ? 22 : 19;
            this.root = new LinearLayout(ctx);
            this.root.setOrientation(LinearLayout.VERTICAL);
            this.root.setGravity(Gravity.CENTER);
            this.root.setPadding(Ui.dp(ctx, 2), Ui.dp(ctx, 4), Ui.dp(ctx, 2), Ui.dp(ctx, 3));

            this.iconView = new ImageView(ctx);
            this.iconView.setScaleType(ImageView.ScaleType.CENTER);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Ui.dp(ctx, iconDp), Ui.dp(ctx, iconDp));
            ilp.gravity = Gravity.CENTER;
            this.root.addView(this.iconView, ilp);

            this.extView = new TextView(ctx);
            this.extView.setTextSize(8.5f);
            this.extView.setTypeface(Typeface.DEFAULT_BOLD);
            this.extView.setSingleLine(true);
            this.extView.setIncludeFontPadding(false);
            this.extView.setGravity(Gravity.CENTER);
            this.extView.setLetterSpacing(0.04f);
            LinearLayout.LayoutParams tlp = Ui.wrapParams();
            tlp.gravity = Gravity.CENTER;
            tlp.topMargin = Ui.dp(ctx, 2);
            this.root.addView(this.extView, tlp);
        }

        public void bind(Context ctx, String fileName, String mimeType, boolean isHls) {
            Format fmt = detect(fileName, mimeType, isHls);
            int color = colorFor(ctx, fmt);
            int bgAlpha = Ui.isLight(ctx) ? 24 : 28;
            int strokeAlpha = Ui.isLight(ctx) ? 45 : 52;
            this.root.setBackground(Ui.outlined(
                    Ui.withAlpha(color, bgAlpha),
                    Ui.withAlpha(color, strokeAlpha),
                    1,
                    Ui.smallRadius(ctx),
                    ctx));
            this.iconView.setImageDrawable(drawable(ctx, fmt, iconDp, color));

            String ext = extractExt(fileName).toUpperCase(Locale.US);
            if (ext.isEmpty()) {
                ext = isHls ? "HLS" : "";
            } else if (ext.length() > 4) {
                ext = ext.substring(0, 4);
            }
            if (ext.isEmpty()) {
                this.extView.setVisibility(TextView.GONE);
            } else {
                this.extView.setVisibility(TextView.VISIBLE);
                this.extView.setText(ext);
                this.extView.setTextColor(color);
            }
        }
    }

    private static String extractExt(String fileName) {
        if (fileName == null) return "";
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) return "";
        return fileName.substring(dot + 1).toLowerCase(Locale.US).trim();
    }

    private static boolean isIn(String val, String... candidates) {
        for (String c : candidates) {
            if (c.equals(val)) return true;
        }
        return false;
    }

    private static final class FormatDrawable extends Drawable {
        private final Format format;
        private final int sizePx;
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);

        FormatDrawable(Format format, int sizePx, int color) {
            this.format = format;
            this.sizePx = sizePx;
            this.stroke.setStyle(Paint.Style.STROKE);
            this.stroke.setStrokeCap(Paint.Cap.ROUND);
            this.stroke.setStrokeJoin(Paint.Join.ROUND);
            this.stroke.setColor(color);

            this.fill.setStyle(Paint.Style.FILL);
            this.fill.setColor(color);
        }

        @Override public int getIntrinsicWidth() { return sizePx; }
        @Override public int getIntrinsicHeight() { return sizePx; }

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            float w = b.width() > 0 ? b.width() : sizePx;
            float h = b.height() > 0 ? b.height() : sizePx;
            float s = Math.min(w, h) / 24.0f;
            float ox = b.left + (w - 24.0f * s) * 0.5f;
            float oy = b.top + (h - 24.0f * s) * 0.5f;

            c.save();
            c.translate(ox, oy);
            c.scale(s, s);
            this.stroke.setStrokeWidth(1.85f);

            switch (format) {
                case VIDEO:
                    drawVideo(c);
                    break;
                case HLS:
                    drawHls(c);
                    break;
                case AUDIO:
                    drawAudio(c);
                    break;
                case IMAGE:
                    drawImage(c);
                    break;
                case ARCHIVE:
                    drawArchive(c);
                    break;
                case APK:
                    drawApk(c);
                    break;
                case PDF:
                    drawPdf(c);
                    break;
                case DOCUMENT:
                    drawDocument(c);
                    break;
                case SPREADSHEET:
                    drawSpreadsheet(c);
                    break;
                case SLIDE:
                    drawSlide(c);
                    break;
                case DISC:
                    drawDisc(c);
                    break;
                case EXECUTABLE:
                    drawExecutable(c);
                    break;
                case DATA:
                    drawData(c);
                    break;
                case CODE:
                    drawCode(c);
                    break;
                case GENERIC:
                default:
                    drawPageBase(c);
                    break;
            }

            c.restore();
        }

        private void drawPageBase(Canvas c) {
            Path p = new Path();
            p.moveTo(6.2f, 3.5f);
            p.lineTo(13.8f, 3.5f);
            p.lineTo(18.5f, 8.2f);
            p.lineTo(18.5f, 19.2f);
            p.quadTo(18.5f, 20.5f, 17.2f, 20.5f);
            p.lineTo(6.8f, 20.5f);
            p.quadTo(5.5f, 20.5f, 5.5f, 19.2f);
            p.lineTo(5.5f, 4.8f);
            p.quadTo(5.5f, 3.5f, 6.8f, 3.5f);
            c.drawPath(p, stroke);

            Path fold = new Path();
            fold.moveTo(13.5f, 3.8f);
            fold.lineTo(13.5f, 8.4f);
            fold.lineTo(18.2f, 8.4f);
            c.drawPath(fold, stroke);
        }

        private void drawVideo(Canvas c) {
            c.drawRoundRect(new RectF(3.5f, 5.2f, 20.5f, 18.8f), 3.0f, 3.0f, stroke);
            Path play = new Path();
            play.moveTo(10.0f, 9.0f);
            play.lineTo(15.6f, 12.0f);
            play.lineTo(10.0f, 15.0f);
            play.close();
            c.drawPath(play, fill);
        }

        private void drawHls(Canvas c) {
            // Layered stream bars + play badge
            c.drawRoundRect(new RectF(3.5f, 4.5f, 16.5f, 14.5f), 2.5f, 2.5f, stroke);
            Path play = new Path();
            play.moveTo(8.5f, 7.2f);
            play.lineTo(12.6f, 9.5f);
            play.lineTo(8.5f, 11.8f);
            play.close();
            c.drawPath(play, fill);
            // Segmented stream bars beneath
            c.drawLine(4.2f, 18.2f, 8.2f, 18.2f, stroke);
            c.drawLine(10.4f, 18.2f, 14.4f, 18.2f, stroke);
            c.drawLine(16.6f, 18.2f, 20.2f, 18.2f, stroke);
            c.drawLine(19.5f, 7.0f, 19.5f, 14.2f, stroke);
        }

        private void drawAudio(Canvas c) {
            // Minimalist beamed eighth-note music icon
            c.drawLine(9.5f, 16.5f, 9.5f, 6.2f, stroke);
            c.drawLine(18.2f, 15.0f, 18.2f, 4.8f, stroke);
            c.drawLine(9.5f, 6.2f, 18.2f, 4.8f, stroke);
            c.drawLine(9.5f, 9.5f, 18.2f, 8.1f, stroke);
            c.drawCircle(7.2f, 16.8f, 2.4f, stroke);
            c.drawCircle(15.9f, 15.3f, 2.4f, stroke);
        }

        private void drawImage(Canvas c) {
            c.drawRoundRect(new RectF(3.8f, 4.5f, 20.2f, 19.5f), 2.8f, 2.8f, stroke);
            c.drawCircle(8.8f, 9.0f, 1.5f, fill);
            Path mtn = new Path();
            mtn.moveTo(4.6f, 17.5f);
            mtn.lineTo(9.8f, 12.6f);
            mtn.lineTo(13.0f, 15.4f);
            mtn.lineTo(16.2f, 11.4f);
            mtn.lineTo(19.6f, 17.2f);
            c.drawPath(mtn, stroke);
        }

        private void drawArchive(Canvas c) {
            c.drawRoundRect(new RectF(4.2f, 4.2f, 19.8f, 19.8f), 2.8f, 2.8f, stroke);
            c.drawLine(12.0f, 4.6f, 12.0f, 19.4f, stroke);
            // Zipper teeth
            c.drawLine(10.0f, 7.6f, 12.0f, 7.6f, stroke);
            c.drawLine(12.0f, 10.2f, 14.0f, 10.2f, stroke);
            c.drawLine(10.0f, 12.8f, 12.0f, 12.8f, stroke);
            c.drawRoundRect(new RectF(9.8f, 14.8f, 14.2f, 17.8f), 1.0f, 1.0f, fill);
        }

        private void drawApk(Canvas c) {
            // Minimalist geometric Android dome + package base
            c.drawArc(new RectF(6.2f, 6.2f, 17.8f, 16.6f), 180, 180, false, stroke);
            c.drawLine(6.2f, 11.4f, 17.8f, 11.4f, stroke);
            // Antennae
            c.drawLine(8.6f, 7.2f, 7.2f, 4.6f, stroke);
            c.drawLine(15.4f, 7.2f, 16.8f, 4.6f, stroke);
            // Eyes
            c.drawCircle(9.8f, 9.4f, 0.9f, fill);
            c.drawCircle(14.2f, 9.4f, 0.9f, fill);
            // Clean package body
            c.drawRoundRect(new RectF(6.2f, 13.4f, 17.8f, 19.4f), 2.0f, 2.0f, stroke);
        }

        private void drawPdf(Canvas c) {
            drawPageBase(c);
            // Clean highlight band + lines
            c.drawRoundRect(new RectF(8.2f, 11.6f, 15.8f, 14.2f), 1.0f, 1.0f, fill);
            c.drawLine(8.5f, 17.0f, 14.2f, 17.0f, stroke);
        }

        private void drawDocument(Canvas c) {
            drawPageBase(c);
            c.drawLine(8.6f, 11.8f, 15.4f, 11.8f, stroke);
            c.drawLine(8.6f, 14.8f, 15.4f, 14.8f, stroke);
            c.drawLine(8.6f, 17.6f, 12.8f, 17.6f, stroke);
        }

        private void drawSpreadsheet(Canvas c) {
            c.drawRoundRect(new RectF(4.2f, 4.5f, 19.8f, 19.5f), 2.5f, 2.5f, stroke);
            c.drawLine(4.5f, 9.5f, 19.5f, 9.5f, stroke);
            c.drawLine(4.5f, 14.5f, 19.5f, 14.5f, stroke);
            c.drawLine(10.0f, 9.5f, 10.0f, 19.2f, stroke);
        }

        private void drawSlide(Canvas c) {
            c.drawRoundRect(new RectF(3.8f, 4.8f, 20.2f, 15.8f), 2.5f, 2.5f, stroke);
            c.drawLine(12.0f, 15.8f, 12.0f, 19.5f, stroke);
            c.drawLine(8.5f, 19.5f, 15.5f, 19.5f, stroke);
            c.drawLine(7.5f, 9.2f, 12.0f, 9.2f, stroke);
            c.drawCircle(15.6f, 10.4f, 2.0f, stroke);
        }

        private void drawDisc(Canvas c) {
            c.drawCircle(12.0f, 12.0f, 8.2f, stroke);
            c.drawCircle(12.0f, 12.0f, 2.6f, stroke);
            c.drawCircle(12.0f, 12.0f, 0.8f, fill);
        }

        private void drawExecutable(Canvas c) {
            c.drawRoundRect(new RectF(3.8f, 4.8f, 20.2f, 19.2f), 2.6f, 2.6f, stroke);
            c.drawLine(4.0f, 9.0f, 20.0f, 9.0f, stroke);
            // Terminal prompt >_
            Path gt = new Path();
            gt.moveTo(7.8f, 12.0f);
            gt.lineTo(10.4f, 14.0f);
            gt.lineTo(7.8f, 16.0f);
            c.drawPath(gt, stroke);
            c.drawLine(12.2f, 16.0f, 16.0f, 16.0f, stroke);
        }

        private void drawData(Canvas c) {
            // Minimalist database cylinder (ideal for .dat/.bin/.db)
            c.drawOval(new RectF(5.2f, 4.5f, 18.8f, 9.2f), stroke);
            c.drawLine(5.2f, 6.9f, 5.2f, 17.2f, stroke);
            c.drawLine(18.8f, 6.9f, 18.8f, 17.2f, stroke);
            c.drawArc(new RectF(5.2f, 9.8f, 18.8f, 14.4f), 0, 180, false, stroke);
            c.drawArc(new RectF(5.2f, 14.8f, 18.8f, 19.5f), 0, 180, false, stroke);
        }

        private void drawCode(Canvas c) {
            Path left = new Path();
            left.moveTo(8.5f, 7.5f);
            left.lineTo(4.2f, 12.0f);
            left.lineTo(8.5f, 16.5f);
            c.drawPath(left, stroke);

            Path right = new Path();
            right.moveTo(15.5f, 7.5f);
            right.lineTo(19.8f, 12.0f);
            right.lineTo(15.5f, 16.5f);
            c.drawPath(right, stroke);

            c.drawLine(13.4f, 6.2f, 10.6f, 17.8f, stroke);
        }

        @Override public void setAlpha(int alpha) { stroke.setAlpha(alpha); fill.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { stroke.setColorFilter(cf); fill.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
