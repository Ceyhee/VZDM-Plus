package com.vzdm.plus;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Resolves thumbnail/resized image URLs to their highest-resolution HD / Original (ORI) variants,
 * detects direct image URLs vs HTML pages, and saves inline data:image/* URIs directly to storage.
 */
public final class ImageHdResolver {
    private static final Pattern IMG_EXT_RE = Pattern.compile(
            "\\.(jpe?g|png|webp|avif|gif|bmp|jfif|heic|heif|tiff?)(\\?|$|#)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern WP_RESIZE_RE = Pattern.compile(
            "-\\d{2,4}x\\d{2,4}(?=\\.(jpe?g|png|webp|gif|avif)(\\?|$|#))",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern WIKIMEDIA_THUMB_RE = Pattern.compile(
            "^(https?://upload\\.wikimedia\\.org/wikipedia/[^/]+)/thumb/([^/]+/[^/]+/[^/]+)/[^/?#]+$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern PINIMG_RE = Pattern.compile(
            "^(https?://i\\.pinimg\\.com)/(?:\\d+x|736x|564x|474x|236x|170x|75x75_RS|originals)/(.+)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern GOOGLE_SIZE_EQ_RE = Pattern.compile(
            "=[sw]\\d+[^/?#]*$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern GOOGLE_SIZE_PATH_RE = Pattern.compile(
            "/(?:s|w|h)\\d{2,4}(?:-[a-z0-9]+)*/(?=[^/]+$)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern IMGUR_THUMB_RE = Pattern.compile(
            "^(https?://i\\.imgur\\.com/[A-Za-z0-9]{7})[sbtmlh](\\.(?:jpe?g|png|gif|webp))(\\?.*)?$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern FANDOM_SCALE_RE = Pattern.compile(
            "(/revision/latest)/scale-to-width-down/\\d+.*$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern TUMBLR_SIZE_RE = Pattern.compile(
            "_(?:75sq|100|250|400|500|540|640|1280)(\\.(?:jpe?g|png|webp|gif))(\\?.*)?$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern TWIMG_NAME_RE = Pattern.compile(
            "([?&])name=[^&#]+",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern TWIMG_COLON_RE = Pattern.compile(
            ":(thumb|small|medium|large|360x360|900x900|4096x4096|orig)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern REDDIT_PREVIEW_RE = Pattern.compile(
            "^https?://(?:preview|external-preview)\\.redd\\.it/([^?#]+\\.(?:jpe?g|png|webp|gif))\\?.*$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DISCORD_MEDIA_RE = Pattern.compile(
            "^https?://media\\.discordapp\\.net/(attachments/[^?#]+\\.(?:jpe?g|png|webp|gif|avif)).*$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern QUERY_RESIZE_PARAMS = Pattern.compile(
            "([?&])(?:w|width|h|height|q|quality|resize|fit|crop|auto|dpr|size)=[^&#]*",
            Pattern.CASE_INSENSITIVE);

    private ImageHdResolver() {
    }

    public static final class Resolved {
        public final String hdUrl;
        public final String originalSrc;
        public final boolean upgraded;
        public final String tag;

        public Resolved(String hdUrl, String originalSrc, boolean upgraded, String tag) {
            this.hdUrl = hdUrl;
            this.originalSrc = originalSrc;
            this.upgraded = upgraded;
            this.tag = tag;
        }
    }

    public static boolean looksLikeImageUrl(String url) {
        if (url == null) return false;
        String u = url.trim();
        if (u.isEmpty()) return false;
        if (u.startsWith("data:image/")) return true;
        if (!u.startsWith("http://") && !u.startsWith("https://")) return false;
        if (IMG_EXT_RE.matcher(u).find()) return true;
        String lower = u.toLowerCase(Locale.US);
        return lower.contains("pbs.twimg.com/media/")
                || lower.contains("format=jpg")
                || lower.contains("format=png")
                || lower.contains("format=webp")
                || lower.contains("lh3.googleusercontent.com/")
                || lower.contains("images.unsplash.com/photo-")
                || lower.contains("i.pinimg.com/")
                || lower.contains("i.pximg.net/")
                || lower.contains("i.redd.it/")
                || lower.contains("preview.redd.it/");
    }

    public static String extFromUrlOrMime(String url, String mime) {
        if (mime != null) {
            String m = mime.toLowerCase(Locale.US);
            if (m.contains("png")) return "png";
            if (m.contains("webp")) return "webp";
            if (m.contains("avif")) return "avif";
            if (m.contains("gif")) return "gif";
            if (m.contains("bmp")) return "bmp";
            if (m.contains("jpeg") || m.contains("jpg")) return "jpg";
        }
        if (url != null) {
            String lower = url.toLowerCase(Locale.US);
            if (lower.contains("format=png") || lower.matches(".*\\.png(\\?|$|#).*")) return "png";
            if (lower.contains("format=webp") || lower.matches(".*\\.webp(\\?|$|#).*")) return "webp";
            if (lower.contains("format=avif") || lower.matches(".*\\.avif(\\?|$|#).*")) return "avif";
            if (lower.contains("format=gif") || lower.matches(".*\\.gif(\\?|$|#).*")) return "gif";
            if (lower.contains("format=jpg") || lower.contains("format=jpeg")
                    || lower.matches(".*\\.jpe?g(\\?|$|#).*")) return "jpg";
        }
        return "jpg";
    }

    /**
     * Resolves the best HD / Original URL given an image srcUrl and optional wrapping linkUrl.
     */
    public static Resolved resolve(String srcUrl, String linkUrl) {
        String src = srcUrl != null ? srcUrl.trim() : "";
        String link = linkUrl != null ? linkUrl.trim() : "";

        // 1. If the wrapping <a href="..."> itself points directly to an image file, it's usually the true ORI!
        if (!link.isEmpty() && !link.equals(src) && looksLikeImageUrl(link)
                && !link.startsWith("data:")) {
            String upgradedLink = upgradeUrlHeuristically(link);
            return new Resolved(upgradedLink, src.isEmpty() ? link : src, true, "ORI");
        }

        if (src.isEmpty() || src.startsWith("data:") || src.startsWith("blob:")) {
            return new Resolved(src, src, false, "IMG");
        }

        String upgraded = upgradeUrlHeuristically(src);
        if (!upgraded.equals(src)) {
            return new Resolved(upgraded, src, true, "HD");
        }
        return new Resolved(src, src, false, "IMG");
    }

    public static String upgradeUrlHeuristically(String url) {
        if (url == null || !url.startsWith("http")) return url != null ? url : "";
        String u = url.trim();
        String lower = u.toLowerCase(Locale.US);

        // 1. Twitter / X (pbs.twimg.com/media/...) -> name=orig
        if (lower.contains("pbs.twimg.com/media/")) {
            if (TWIMG_NAME_RE.matcher(u).find()) {
                return TWIMG_NAME_RE.matcher(u).replaceFirst("$1name=orig");
            }
            if (TWIMG_COLON_RE.matcher(u).find()) {
                return TWIMG_COLON_RE.matcher(u).replaceFirst(":orig");
            }
            return u.contains("?") ? (u + "&name=orig") : (u + "?name=orig");
        }

        // 2. Pinterest -> /originals/
        Matcher pm = PINIMG_RE.matcher(u);
        if (pm.matches()) {
            return pm.group(1) + "/originals/" + pm.group(2);
        }

        // 3. Wikimedia / Wikipedia thumb -> original
        Matcher wm = WIKIMEDIA_THUMB_RE.matcher(u);
        if (wm.matches()) {
            return wm.group(1) + "/" + wm.group(2);
        }

        // 4. Reddit preview.redd.it -> i.redd.it
        Matcher rm = REDDIT_PREVIEW_RE.matcher(u);
        if (rm.matches() && !lower.contains("external-preview.redd.it")) {
            return "https://i.redd.it/" + rm.group(1);
        }

        // 5. Discord media proxy -> cdn original (keep query auth tokens if present, strip width/height)
        Matcher dm = DISCORD_MEDIA_RE.matcher(u);
        if (dm.matches()) {
            String stripped = u.replaceFirst("^https?://media\\.discordapp\\.net/", "https://cdn.discordapp.com/");
            stripped = stripped.replaceAll("([?&])(?:width|height|format|quality)=[^&#]*", "$1");
            stripped = stripped.replaceAll("\\?&+", "?").replaceAll("&{2,}", "&").replaceAll("[?&]$", "");
            return stripped;
        }

        // 6. Google / Blogger / lh*.googleusercontent.com -> =s0 or /s0/
        if (lower.contains("googleusercontent.com/") || lower.contains("ggpht.com/")
                || lower.contains("bp.blogspot.com/")) {
            if (GOOGLE_SIZE_EQ_RE.matcher(u).find()) {
                return GOOGLE_SIZE_EQ_RE.matcher(u).replaceFirst("=s0");
            }
            if (GOOGLE_SIZE_PATH_RE.matcher(u).find()) {
                return GOOGLE_SIZE_PATH_RE.matcher(u).replaceFirst("/s0/");
            }
        }

        // 7. Fandom / Wikia scale-to-width-down -> full latest revision
        if (lower.contains("wikia.nocookie.net/")) {
            Matcher fm = FANDOM_SCALE_RE.matcher(u);
            if (fm.find()) {
                return fm.replaceFirst("$1");
            }
        }

        // 8. Imgur thumbnail suffix (7-char ID + s/b/t/m/l/h)
        Matcher im = IMGUR_THUMB_RE.matcher(u);
        if (im.matches()) {
            return im.group(1) + im.group(2);
        }

        // 9. Unsplash full resolution
        if (lower.contains("images.unsplash.com/photo-")) {
            int q = u.indexOf('?');
            return q > 0 ? u.substring(0, q) : u;
        }

        // 10. Tumblr -> 2048/1280 high-res
        if (lower.contains("media.tumblr.com/")) {
            Matcher tm = TUMBLR_SIZE_RE.matcher(u);
            if (tm.find()) {
                return tm.replaceFirst("_1280$1");
            }
        }

        // 11. WordPress / general -WxH thumbnail suffix (e.g., photo-300x200.jpg -> photo.jpg)
        if (WP_RESIZE_RE.matcher(u).find() && !lower.contains("wallhaven") && !lower.contains("pximg")) {
            String stripped = WP_RESIZE_RE.matcher(u).replaceFirst("");
            if (stripped.contains("?")) {
                stripped = QUERY_RESIZE_PARAMS.matcher(stripped).replaceAll("$1");
                stripped = stripped.replaceAll("\\?&+", "?").replaceAll("&{2,}", "&").replaceAll("[?&]$", "");
            }
            return stripped;
        }

        // 12. Known CDN resize query params (Shopify / WordPress Photon i0.wp.com / Cloudflare / imgix)
        if ((lower.contains(".wp.com/") || lower.contains("cdn.shopify.com/")
                || lower.contains("images.ctfassets.net/") || lower.contains("imgix.net/"))
                && u.contains("?")) {
            String stripped = QUERY_RESIZE_PARAMS.matcher(u).replaceAll("$1");
            stripped = stripped.replaceAll("\\?&+", "?").replaceAll("&{2,}", "&").replaceAll("[?&]$", "");
            return stripped;
        }

        return u;
    }

    /**
     * Saves an inline data:image/...;base64,... URI directly into Downloads/VZDM.
     * Returns saved file name on success, or null on failure.
     */
    public static String saveDataUriImage(Context ctx, String dataUri) {
        if (ctx == null || dataUri == null || !dataUri.startsWith("data:image/")) return null;
        try {
            int comma = dataUri.indexOf(',');
            if (comma <= 0) return null;
            String meta = dataUri.substring(5, comma); // e.g. image/png;base64
            String payload = dataUri.substring(comma + 1);
            String mime = meta.contains(";") ? meta.substring(0, meta.indexOf(';')).trim() : meta.trim();
            if (mime.isEmpty()) mime = "image/png";
            String ext = extFromUrlOrMime(null, mime);
            byte[] bytes = meta.toLowerCase(Locale.US).contains(";base64")
                    ? Base64.decode(payload, Base64.DEFAULT)
                    : Uri.decode(payload).getBytes("UTF-8");
            if (bytes == null || bytes.length == 0) return null;

            String fileName = "gambar_" + System.currentTimeMillis() + "." + ext;
            String sub = Settings.subfolder(ctx);
            String relDir = Environment.DIRECTORY_DOWNLOADS + (sub.isEmpty() ? "" : "/" + sub);

            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
                cv.put(MediaStore.Downloads.MIME_TYPE, mime);
                cv.put(MediaStore.Downloads.RELATIVE_PATH, relDir);
                cv.put(MediaStore.Downloads.IS_PENDING, 1);
                ContentResolver cr = ctx.getContentResolver();
                Uri uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (uri == null) return null;
                try (OutputStream os = cr.openOutputStream(uri)) {
                    if (os == null) return null;
                    os.write(bytes);
                }
                cv.clear();
                cv.put(MediaStore.Downloads.IS_PENDING, 0);
                cr.update(uri, cv, null, null);
                return fileName;
            } else {
                File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                        sub.isEmpty() ? "" : sub);
                if (!dir.exists()) dir.mkdirs();
                File out = new File(dir, fileName);
                try (FileOutputStream fos = new FileOutputStream(out)) {
                    fos.write(bytes);
                }
                return fileName;
            }
        } catch (Exception e) {
            return null;
        }
    }
}
