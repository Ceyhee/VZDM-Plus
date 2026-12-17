package com.vzdm.plus;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Lightweight async Favicon & Media Thumbnail loader with memory LruCache and disk cache.
 * Supports site favicons for Homepage Shortcuts/Folders, poster/og:image thumbnails,
 * and MediaMetadataRetriever video frame previews for detected streams.
 */
public final class FaviconCache {
    private static final int[] PALETTE = {
            Color.parseColor("#00A896"),
            Color.parseColor("#3B82F6"),
            Color.parseColor("#6366F1"),
            Color.parseColor("#8B5CF6"),
            Color.parseColor("#EC4899"),
            Color.parseColor("#EF4444"),
            Color.parseColor("#F97316"),
            Color.parseColor("#10B981"),
            Color.parseColor("#06B6D4")
    };

    private static final LruCache<String, Bitmap> memCache = new LruCache<>(120);
    private static final ExecutorService pool = Executors.newFixedThreadPool(4);
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final OkHttpClient http = buildHttpClient();

    private static OkHttpClient buildHttpClient() {
        OkHttpClient.Builder b = new OkHttpClient.Builder()
                .dns(HttpCore.sharedDns())
                .followRedirects(true)
                .followSslRedirects(true);
        HttpCore.applyPermissiveTls(b);
        return b.build();
    }

    private FaviconCache() {
    }

    public static int colorForHost(String host) {
        if (host == null || host.isEmpty()) return PALETTE[0];
        return PALETTE[Math.abs(host.hashCode()) % PALETTE.length];
    }

    public static String letterFor(String title, String url) {
        String s = (title != null && !title.trim().isEmpty()) ? title.trim() : BrowserStore.normalizeHost(url);
        if (s == null || s.isEmpty()) return "W";
        return s.substring(0, 1).toUpperCase(Locale.US);
    }

    public static void loadFavicon(Context ctx, String url, Consumer<Bitmap> onBitmap) {
        final String host = BrowserStore.normalizeHost(url);
        if (host.isEmpty()) return;
        final String key = "fav:" + host;
        Bitmap cached = memCache.get(key);
        if (cached != null && !cached.isRecycled()) {
            onBitmap.accept(cached);
            return;
        }
        final File cacheDir = new File(ctx.getFilesDir(), "favicons");
        final File diskFile = new File(cacheDir, Math.abs(host.hashCode()) + ".png");

        pool.execute(() -> {
            Bitmap bmp = null;
            if (diskFile.exists() && diskFile.length() > 32) {
                bmp = BitmapFactory.decodeFile(diskFile.getAbsolutePath());
            }
            if (bmp == null) {
                String[] urls = {
                        "https://www.google.com/s2/favicons?sz=128&domain=" + host,
                        "https://" + host + "/favicon.ico"
                };
                for (String u : urls) {
                    bmp = fetchBitmap(u, null);
                    if (bmp != null && bmp.getWidth() >= 16) {
                        try {
                            if (!cacheDir.exists()) cacheDir.mkdirs();
                            try (FileOutputStream fos = new FileOutputStream(diskFile)) {
                                bmp.compress(Bitmap.CompressFormat.PNG, 90, fos);
                            }
                        } catch (Exception ignored) {
                        }
                        break;
                    }
                }
            }
            if (bmp != null) {
                memCache.put(key, bmp);
                final Bitmap result = bmp;
                main.post(() -> onBitmap.accept(result));
            }
        });
    }

    private static final long MAX_PREVIEW_BYTES = 1_250_000L; // 1.25 MB safety cap so 4K originals aren't fetched for tiny previews

    public static void loadMediaThumbnail(
            String mediaUrl,
            String posterUrl,
            boolean isHls,
            boolean isVideo,
            Map<String, String> headers,
            Consumer<Bitmap> onBitmap
    ) {
        loadMediaThumbnail(null, mediaUrl, posterUrl, isHls, isVideo, true, headers, onBitmap);
    }

    public static void loadMediaThumbnail(
            Context ctx,
            String mediaUrl,
            String posterUrl,
            boolean isHls,
            boolean isVideo,
            boolean allowNetworkVideoFrame,
            Map<String, String> headers,
            Consumer<Bitmap> onBitmap
    ) {
        final String targetUrl = (posterUrl != null && !posterUrl.isEmpty()) ? posterUrl : mediaUrl;
        final String key = "thumb:" + targetUrl;
        Bitmap cached = memCache.get(key);
        if (cached != null && !cached.isRecycled()) {
            onBitmap.accept(cached);
            return;
        }
        final File diskDir = ctx != null ? new File(ctx.getCacheDir(), "media_thumbs") : null;
        final File diskFile = (diskDir != null && targetUrl != null)
                ? new File(diskDir, Math.abs(targetUrl.hashCode()) + ".jpg")
                : null;

        pool.execute(() -> {
            Bitmap bmp = null;
            if (diskFile != null && diskFile.exists() && diskFile.length() > 64) {
                try {
                    bmp = BitmapFactory.decodeFile(diskFile.getAbsolutePath());
                } catch (Exception ignored) {
                }
            }
            if (bmp == null && posterUrl != null && posterUrl.startsWith("http")) {
                bmp = fetchBitmap(posterUrl, headers, MAX_PREVIEW_BYTES);
            }
            // Only extract MP4 video frame over network when allowed (disabled in Hemat Kuota / mobile data)
            if (bmp == null && allowNetworkVideoFrame && isVideo && !isHls
                    && mediaUrl != null && mediaUrl.startsWith("http")) {
                MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                try {
                    HashMap<String, String> hdrs = new HashMap<>();
                    if (headers != null) hdrs.putAll(headers);
                    mmr.setDataSource(mediaUrl, hdrs);
                    Bitmap frame = mmr.getFrameAtTime(1_500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                    if (frame != null) {
                        bmp = scaleThumbnail(frame, 240);
                        if (bmp != frame) frame.recycle();
                    }
                } catch (Exception ignored) {
                } finally {
                    try {
                        mmr.release();
                    } catch (Exception ignored) {
                    }
                }
            }
            if (bmp != null) {
                memCache.put(key, bmp);
                if (diskFile != null && !diskFile.exists()) {
                    try {
                        if (!diskDir.exists()) diskDir.mkdirs();
                        try (FileOutputStream fos = new FileOutputStream(diskFile)) {
                            bmp.compress(Bitmap.CompressFormat.JPEG, 82, fos);
                        }
                    } catch (Exception ignored) {
                    }
                }
                final Bitmap result = bmp;
                main.post(() -> onBitmap.accept(result));
            }
        });
    }

    private static Bitmap fetchBitmap(String url, Map<String, String> headers) {
        return fetchBitmap(url, headers, MAX_PREVIEW_BYTES);
    }

    private static Bitmap fetchBitmap(String url, Map<String, String> headers, long maxBytes) {
        try {
            Request.Builder rb = new Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0 (Android 14; Mobile; rv:136.0) Gecko/136.0 Firefox/136.0")
                    .header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8");
            if (headers != null) {
                String ref = headers.get("Referer");
                if (ref != null && !ref.isEmpty()) rb.header("Referer", ref);
                String ck = headers.get("Cookie");
                if (ck != null && !ck.isEmpty()) rb.header("Cookie", ck);
            }
            try (Response resp = http.newCall(rb.build()).execute()) {
                if (!resp.isSuccessful() || resp.body() == null) return null;
                long cl = resp.body().contentLength();
                if (maxBytes > 0 && cl > maxBytes) {
                    return null; // Skip downloading huge multi-MB images just for thumbnail preview
                }
                try (InputStream is = resp.body().byteStream()) {
                    java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    long total = 0;
                    int n;
                    while ((n = is.read(buf)) > 0) {
                        total += n;
                        if (maxBytes > 0 && total > maxBytes) {
                            return null;
                        }
                        baos.write(buf, 0, n);
                    }
                    byte[] data = baos.toByteArray();
                    if (data.length == 0) return null;
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(data, 0, data.length, opts);
                    int sample = 1;
                    int maxDim = Math.max(opts.outWidth, opts.outHeight);
                    while (maxDim / sample > 480) {
                        sample *= 2;
                    }
                    opts.inJustDecodeBounds = false;
                    opts.inSampleSize = sample;
                    Bitmap raw = BitmapFactory.decodeByteArray(data, 0, data.length, opts);
                    if (raw == null) return null;
                    Bitmap scaled = scaleThumbnail(raw, 240);
                    if (scaled != raw) raw.recycle();
                    return scaled;
                }
            }
        } catch (Exception e) {
            return null;
        }
    }

    private static Bitmap scaleThumbnail(Bitmap src, int maxDim) {
        int w = src.getWidth();
        int h = src.getHeight();
        if (w <= maxDim && h <= maxDim) return src;
        float ratio = Math.min((float) maxDim / w, (float) maxDim / h);
        return Bitmap.createScaledBitmap(src, Math.max(1, Math.round(w * ratio)),
                Math.max(1, Math.round(h * ratio)), true);
    }
}
