package com.vzdm.plus;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.mozilla.geckoview.AllowOrDeny;
import org.mozilla.geckoview.ContentBlocking;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoRuntimeSettings;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoSessionSettings;
import org.mozilla.geckoview.OrientationController;
import org.mozilla.geckoview.StorageController;
import org.mozilla.geckoview.WebExtension;
import org.mozilla.geckoview.WebExtensionController;
import org.mozilla.geckoview.WebResponse;

/**
 * Process-wide Firefox GeckoView browser engine for VZDM+.
 * Manages GeckoRuntime, bundled uBlock Origin, VZDM+ Media/Cookie/Popup helper WebExtension,
 * multi-tab GeckoSessions, download interception, and popup/ad-redirect blocking.
 */
public final class BrowserEngine {
    public static final String UBLOCK_ID = "uBlock0@raymondhill.net";
    public static final String UBLOCK_URI = "resource://android/assets/extensions/ublock/";
    public static final String HELPER_ID = "vzdm-helper@vzdm.plus";
    public static final String HELPER_URI = "resource://android/assets/extensions/vzdm-helper/";

    public static final String MOBILE_COMPAT_UA =
            "Mozilla/5.0 (Android 14; Mobile; rv:136.0) Gecko/136.0 Firefox/136.0";
    public static final String DESKTOP_COMPAT_UA =
            "Mozilla/5.0 (X11; Linux x86_64; rv:136.0) Gecko/20100101 Firefox/136.0";

    public static final class SniffedMedia {
        public final String url;
        public final String audioUrl;
        public final String mime;
        public final long size;
        public final String fileName;
        public final boolean isHls;
        public final boolean isDash;
        public final boolean isYoutube;
        public final String qualityHint;
        public final Map<String, String> headers;
        public final long detectedAt;
        public final String posterUrl;
        public final String pageTitle;
        public final int width;
        public final int height;
        public final long durationSec;

        public SniffedMedia(String url, String mime, long size, String fileName,
                            boolean isHls, Map<String, String> headers, long detectedAt) {
            this(url, "", mime, size, fileName, isHls, DashPlaylist.isDashUrl(url), false, "",
                    headers, detectedAt, "", "", 0, 0, 0L);
        }

        public SniffedMedia(String url, String mime, long size, String fileName,
                            boolean isHls, Map<String, String> headers, long detectedAt,
                            String posterUrl, String pageTitle, int width, int height, long durationSec) {
            this(url, "", mime, size, fileName, isHls, DashPlaylist.isDashUrl(url), false, "",
                    headers, detectedAt, posterUrl, pageTitle, width, height, durationSec);
        }

        public SniffedMedia(String url, String audioUrl, String mime, long size, String fileName,
                            boolean isHls, boolean isDash, boolean isYoutube, String qualityHint,
                            Map<String, String> headers, long detectedAt,
                            String posterUrl, String pageTitle, int width, int height, long durationSec) {
            this.url = url;
            this.audioUrl = audioUrl != null ? audioUrl : "";
            this.mime = mime != null ? mime : "";
            this.size = size;
            this.fileName = fileName != null ? fileName : "media";
            this.isHls = isHls;
            this.isDash = isDash;
            this.isYoutube = isYoutube;
            this.qualityHint = qualityHint != null ? qualityHint : "";
            this.headers = headers != null ? headers : new LinkedHashMap<>();
            this.detectedAt = detectedAt;
            this.posterUrl = posterUrl != null ? posterUrl : "";
            this.pageTitle = pageTitle != null ? pageTitle : "";
            this.width = width;
            this.height = height;
            this.durationSec = durationSec;
        }

        public boolean isVideoLike() {
            if (isHls || isDash || isYoutube) return true;
            String m = mime != null ? mime.toLowerCase(Locale.US) : "";
            if (m.startsWith("video/") || m.contains("mpegurl") || m.contains("dash+xml")) return true;
            String n = (fileName != null ? fileName : url).toLowerCase(Locale.US);
            return n.endsWith(".mp4") || n.endsWith(".mkv") || n.endsWith(".webm")
                    || n.endsWith(".mov") || n.endsWith(".m4v") || n.endsWith(".avi")
                    || n.endsWith(".flv") || n.endsWith(".m3u8") || n.endsWith(".m3u")
                    || n.endsWith(".mpd");
        }

        public boolean isAudioLike() {
            String m = mime != null ? mime.toLowerCase(Locale.US) : "";
            if (m.startsWith("audio/")) return true;
            String n = (fileName != null ? fileName : url).toLowerCase(Locale.US);
            return n.endsWith(".mp3") || n.endsWith(".m4a") || n.endsWith(".aac")
                    || n.endsWith(".flac") || n.endsWith(".ogg") || n.endsWith(".opus")
                    || n.endsWith(".wav");
        }

        public String qualityLabel() {
            if (qualityHint != null && !qualityHint.isEmpty()) return qualityHint;
            String src = (fileName + " " + url).toLowerCase(Locale.US);
            String codec = (src.contains("h264") || src.contains("x264")) ? " H264"
                    : ((src.contains("-av1") || src.contains("_av1") || src.contains("av01")) ? " AV1" : "");
            if (height >= 2160) return "4K" + codec;
            if (height >= 1440) return "1440p" + codec;
            if (height >= 1080) return "1080p" + codec;
            if (height >= 720) return "720p" + codec;
            if (height >= 480) return "480p" + codec;
            if (height >= 360) return "360p" + codec;
            if (height > 0) return height + "p" + codec;
            if (src.contains("2160") || src.contains("4k")) return "4K" + codec;
            if (src.contains("1440")) return "1440p" + codec;
            if (src.contains("1080")) return "1080p" + codec;
            if (src.contains("720")) return "720p" + codec;
            if (src.contains("480")) return "480p" + codec;
            if (src.contains("360")) return "360p" + codec;
            if (src.contains("240")) return "240p" + codec;
            return codec.trim();
        }

        public String streamKindBadge() {
            if (isYoutube) return "YouTube";
            if (isHls) return "HLS";
            if (isDash) return "DASH";
            return "";
        }

        public int sortPriority() {
            int score = 0;
            if (isYoutube) {
                score += 9200;
                if (height == 720) score += 1600;
                else if (height == 1080) score += 1550;
                else if (height > 0) score += Math.min(1400, height / 2);
                else if (isHls) score += 1200;
                if (isAudioLike() && !isVideoLike()) score -= 2500;
                return score;
            }
            if (isHls) score += 10000;
            if (isDash) score += 9500;
            if (size > 2_000_000L) score += 5000;
            String src = (fileName + " " + url + " " + qualityHint).toLowerCase(Locale.US);
            // Prefer direct streaming CDN URLs over /dload/ attachment endpoints for instant playback
            if (src.contains("/dload/")) score -= 600;
            // Prefer hardware-decoded H.264 over AV1 so VZDM Player runs at 0% CPU and 60fps
            if (src.contains("h264") || src.contains("x264") || src.contains("avc")) score += 420;
            else if (src.contains("av1") || src.contains("av01")) score -= 280;
            int effH = height;
            if (effH <= 0) {
                if (src.contains("1080")) effH = 1080;
                else if (src.contains("720")) effH = 720;
                else if (src.contains("1440")) effH = 950; // Prefer 1080p/720p over heavy 1440p by default
                else if (src.contains("2160") || src.contains("4k")) effH = 900;
                else if (src.contains("480")) effH = 480;
                else if (src.contains("360")) effH = 360;
                else if (src.contains("240")) effH = 240;
            }
            score += Math.min(4320, Math.max(0, effH));
            return score;
        }

        public String durationLabel() {
            if (durationSec <= 0L) return "";
            long h = durationSec / 3600L;
            long m = (durationSec % 3600L) / 60L;
            long s = durationSec % 60L;
            if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
            return String.format(Locale.US, "%d:%02d", m, s);
        }

        public String displayTitle() {
            if (pageTitle != null && !pageTitle.trim().isEmpty()) {
                return pageTitle.trim();
            }
            return fileName != null && !fileName.isEmpty() ? fileName : "Media";
        }
    }

    public static boolean isSegmentOrJunkMediaUrl(String url, String mime) {
        if (url == null || url.trim().isEmpty()) return true;
        String lowUrl = url.toLowerCase(Locale.US);
        String lowMime = mime != null ? mime.toLowerCase(Locale.US) : "";
        if (lowMime.contains("text/html") || lowMime.contains("xhtml") || lowMime.contains("iso.segment") || lowMime.contains("mp2t")) {
            return true;
        }
        int q = lowUrl.indexOf('?');
        String path = q >= 0 ? lowUrl.substring(0, q) : lowUrl;
        if (path.endsWith(".m4s") || path.endsWith(".m4f") || path.endsWith(".ts")
                || path.endsWith(".cmfv") || path.endsWith(".cmfa") || path.endsWith(".cmf")
                || path.endsWith(".f4f") || path.endsWith(".key") || path.endsWith(".vtt")
                || path.endsWith(".srt") || path.endsWith(".html") || path.endsWith(".htm")) {
            return true;
        }
        if (!path.endsWith(".m3u8") && !path.endsWith(".mpd")
                && (path.contains("/seg-") || path.contains("/chunk-") || path.contains("/frag-")
                || path.contains("/init-") || path.matches(".*/(?:seg|segment|chunk|frag|init)[_-]?\\d+.*"))) {
            return true;
        }
        return false;
    }

    public static final class SniffedImage {
        public final String url;
        public final String fallbackUrl;
        public final String previewUrl;
        public final String mime;
        public final long size;
        public final int width;
        public final int height;
        public final String title;
        public final String tag; // ORI, HD, SRCSET, NET, IMG, BG, META
        public final Map<String, String> headers;
        public final long detectedAt;

        public SniffedImage(String url, String fallbackUrl, String previewUrl, String mime,
                            long size, int width, int height, String title, String tag,
                            Map<String, String> headers, long detectedAt) {
            this.url = url;
            this.fallbackUrl = (fallbackUrl != null && !fallbackUrl.isEmpty()) ? fallbackUrl : url;
            this.previewUrl = (previewUrl != null && !previewUrl.isEmpty()) ? previewUrl : this.fallbackUrl;
            this.mime = mime != null ? mime : "";
            this.size = size;
            this.width = width;
            this.height = height;
            this.title = title != null ? title : "";
            this.tag = tag != null ? tag : "IMG";
            this.headers = headers != null ? headers : new LinkedHashMap<>();
            this.detectedAt = detectedAt;
        }

        public long pixelArea() {
            return (long) Math.max(0, width) * (long) Math.max(0, height);
        }

        public boolean isHdOrOri() {
            return "ORI".equals(tag) || "HD".equals(tag) || "SRCSET".equals(tag)
                    || width >= 800 || height >= 800 || size >= 180_000L;
        }

        public String qualityBadge() {
            if ("ORI".equals(tag)) return "ORI";
            int maxDim = Math.max(width, height);
            if (maxDim >= 3800) return "4K";
            if (maxDim >= 1900) return "FHD";
            if (maxDim >= 1000 || "HD".equals(tag) || "SRCSET".equals(tag)) return "HD";
            return ImageHdResolver.extFromUrlOrMime(url, mime).toUpperCase(Locale.US);
        }

        public String resolutionLabel() {
            if (width > 0 && height > 0) return width + "x" + height;
            if (size > 0) return Fmt.bytes(size);
            return ImageHdResolver.extFromUrlOrMime(url, mime).toUpperCase(Locale.US);
        }

        public String suggestedFileName() {
            String fn = HttpCore.fileNameFromUrl(url);
            String ext = ImageHdResolver.extFromUrlOrMime(url, mime);
            if (fn == null || fn.isEmpty() || fn.length() < 3 || fn.toLowerCase(Locale.US).endsWith(".html")
                    || fn.toLowerCase(Locale.US).endsWith(".php")) {
                fn = "gambar_hd_" + (Math.abs(url.hashCode()) % 100000) + "." + ext;
            } else if (!fn.contains(".")) {
                fn = fn + "." + ext;
            }
            return fn;
        }

        public long sortScore() {
            long s = pixelArea();
            if ("ORI".equals(tag)) s += 100_000_000L;
            else if ("HD".equals(tag)) s += 40_000_000L;
            else if ("SRCSET".equals(tag)) s += 20_000_000L;
            if (size > 0) s += Math.min(size * 4L, 50_000_000L);
            return s;
        }
    }

    public static final class BlockedPopup {
        public final String url;
        public final String host;
        public final String sourceUrl;
        public final long timestamp;

        public BlockedPopup(String url, String sourceUrl, long timestamp) {
            this.url = url;
            String h = BrowserStore.normalizeHost(url);
            this.host = h.isEmpty() ? url : h;
            this.sourceUrl = sourceUrl != null ? sourceUrl : "";
            this.timestamp = timestamp;
        }
    }

    public static final class BrowserTab {
        public final String id = UUID.randomUUID().toString();
        public final GeckoSession session;
        public final boolean isPrivate;
        public boolean desktopMode;
        public String url = "";
        public String title = "Tab baru";
        public int progress = 0;
        public boolean loading = false;
        public boolean isSecure = false;
        public boolean canGoBack = false;
        public boolean canGoForward = false;
        public boolean isFullscreen = false;
        public boolean showingHomeOverlay = false;
        public boolean homeOpenedManually = false;
        public boolean mediaFloatHidden = false;
        public long lastVideoTimeMs = 0L;
        public int lastVideoWidth = 0;
        public int lastVideoHeight = 0;
        public String lastLoadRequestUri = "";
        public String pendingExternalUri = "";
        public String pendingExternalAppLabel = "";
        public volatile List<ExternalAppHelper.AppTarget> detectedExternalApps = Collections.emptyList();
        public String detectedExternalAppsUrl = "";
        public String lastExternalBannerHost = "";
        public String parentTabId = null;
        public int scrollY = 0;
        public String ublockBadge = "";
        public final List<SniffedMedia> sniffedMedia = new ArrayList<>();
        public final List<SniffedImage> sniffedImages = new ArrayList<>();
        public final List<BlockedPopup> blockedPopups = new ArrayList<>();

        public BrowserTab(GeckoSession session, boolean isPrivate, boolean desktopMode) {
            this.session = session;
            this.isPrivate = isPrivate;
            this.desktopMode = desktopMode;
        }

        public boolean isHomePage() {
            return url == null || url.isEmpty() || "about:blank".equals(url);
        }

        public boolean isShowingHome() {
            return showingHomeOverlay || isHomePage();
        }

        public String displayTitle() {
            if (isHomePage()) return isPrivate ? "Tab privat" : "Beranda";
            if (title != null && !title.trim().isEmpty()) return title.trim();
            String h = BrowserStore.normalizeHost(url);
            return h.isEmpty() ? url : h;
        }
    }

    public static final class DeepImageHit {
        public final String srcUrl;
        public final String hdUrl;
        public final String tag;
        public final String linkUrl;
        public final int width;
        public final int height;
        public final String alt;
        public final String pageUrl;

        public DeepImageHit(String srcUrl, String hdUrl, String tag, String linkUrl,
                            int width, int height, String alt, String pageUrl) {
            this.srcUrl = srcUrl != null ? srcUrl : "";
            this.hdUrl = (hdUrl != null && !hdUrl.isEmpty()) ? hdUrl : this.srcUrl;
            this.tag = tag != null ? tag : "IMG";
            this.linkUrl = linkUrl != null ? linkUrl : "";
            this.width = width;
            this.height = height;
            this.alt = alt != null ? alt : "";
            this.pageUrl = pageUrl != null ? pageUrl : "";
        }
    }

    public interface Listener {
        void onBrowserStateChanged();
        default void onProgressChanged(int progress, boolean loading) {}
        void onPopupBlocked(BlockedPopup popup);
        void onDownloadRequested(String url, String suggestedName, Map<String, String> headers);
        default void onVideoPlaying(SniffedMedia media) {}
        default void onMediaScanUpdated() {}
        void onFullscreenChanged(boolean fullscreen);
        void onContextMenuRequested(GeckoSession.ContentDelegate.ContextElement element);
        default void onDeepImageHold(DeepImageHit hit) {}
        default void onExternalAppDetected(List<ExternalAppHelper.AppTarget> apps, String pageUrl, boolean fromCustomScheme) {}
    }

    private static BrowserEngine instance;

    private final Context appCtx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<BrowserTab> tabs = new ArrayList<>();
    private final List<String> tabHistory = new ArrayList<>();
    private final List<BlockedPopup> globalBlockedLog = new ArrayList<>();
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Map<String, Long> allowedOnce = new ConcurrentHashMap<>();
    private final Map<String, Consumer<String>> pendingCookieCallbacks = new ConcurrentHashMap<>();
    private final AtomicInteger cookieReqSeq = new AtomicInteger(1);
    private final ExecutorService extAppExec = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "vzdm-extapp");
        t.setDaemon(true);
        return t;
    });

    private GeckoRuntime runtime;
    private WebExtension ublockExt;
    private WebExtension helperExt;
    private WebExtension.Port helperPort;
    private boolean initialized = false;
    private boolean ublockReady = false;
    private boolean ublockInstallInFlight = false;
    private boolean pendingOpenUblockDash = false;
    private String ublockLastError = null;
    private int activeIndex = -1;
    private WeakReference<Activity> activityRef = new WeakReference<>(null);
    private String lastBannerUrl = "";
    private long lastBannerAt = 0L;
    private String lastExtPromptUri = "";
    private long lastExtPromptAt = 0L;
    private boolean webOrientationLocked = false;

    private BrowserEngine(Context ctx) {
        this.appCtx = ctx.getApplicationContext();
    }

    public static synchronized BrowserEngine get(Context ctx) {
        if (instance == null) {
            instance = new BrowserEngine(ctx);
        }
        return instance;
    }

    public void attachActivity(Activity act) {
        this.activityRef = new WeakReference<>(act);
    }

    public void addListener(Listener l) {
        if (l != null && !listeners.contains(l)) {
            listeners.add(l);
        }
    }

    public void removeListener(Listener l) {
        listeners.remove(l);
    }

    public boolean isInitialized() {
        return initialized && runtime != null;
    }

    public boolean isUblockReady() {
        return ublockReady && ublockExt != null && ublockDashboardUrl() != null;
    }

    public String ublockLastError() {
        return ublockLastError;
    }

    public String ublockDashboardUrl() {
        if (ublockExt != null && ublockExt.metaData != null) {
            String opt = ublockExt.metaData.optionsPageUrl;
            if (opt != null && opt.startsWith("moz-extension:")) {
                return opt;
            }
            String base = ublockExt.metaData.baseUrl;
            if (base != null && base.startsWith("moz-extension:")) {
                return base.endsWith("/") ? (base + "dashboard.html") : (base + "/dashboard.html");
            }
        }
        return null;
    }

    public void openUblockDashboardWhenReady() {
        openUblockDashboardWhenReady(null);
    }

    public void toggleUblockAndReload(Consumer<String> statusToast) {
        ensureInitialized();
        boolean next = !Settings.browserUblockEnabled(appCtx);
        Settings.setBrowserUblockEnabled(appCtx, next);
        applyRuntimeSettings();
        BrowserTab cur = activeTab();
        boolean hasPage = cur != null && !cur.isHomePage();
        if (statusToast != null) {
            if (hasPage) {
                statusToast.accept(next ? "uBlock aktif · Memuat ulang" : "uBlock nonaktif · Memuat ulang");
            } else {
                statusToast.accept(next ? "uBlock Origin aktif" : "uBlock Origin nonaktif");
            }
        }
        if (hasPage) {
            final BrowserTab targetTab = cur;
            main.postDelayed(() -> {
                if (targetTab.session != null && targetTab.session.isOpen()) {
                    targetTab.session.reload();
                }
            }, 260L);
        }
    }

    public void pauseWebVideos() {
        WebExtension.Port p = this.helperPort;
        if (p == null) return;
        try {
            JSONObject msg = new JSONObject();
            msg.put("type", "pause_videos");
            p.postMessage(msg);
        } catch (Exception ignored) {
        }
    }

    public void requestImageScan() {
        requestMediaScan(false);
    }

    public void requestMediaScan(boolean forced) {
        BrowserTab cur = activeTab();
        if (cur != null && cur.url != null) {
            String ytId = YoutubeStreamExtractor.extractVideoId(cur.url);
            if (ytId != null) {
                handleYoutubeTabVideo(cur, ytId, cur.title, false);
            }
        }
        WebExtension.Port p = this.helperPort;
        if (p == null) return;
        try {
            JSONObject msg = new JSONObject();
            msg.put("type", forced ? "scan_media" : "scan_images");
            msg.put("forced", forced);
            if (cur != null && cur.url != null && cur.url.startsWith("http")) {
                msg.put("targetUrl", cur.url);
            }
            p.postMessage(msg);
        } catch (Exception ignored) {
        }
    }

    public SniffedImage findHdMatchForSrc(BrowserTab tab, String srcUrl) {
        if (tab == null || srcUrl == null || srcUrl.isEmpty()) return null;
        for (SniffedImage img : tab.sniffedImages) {
            if (srcUrl.equals(img.previewUrl) || srcUrl.equals(img.fallbackUrl) || srcUrl.equals(img.url)) {
                return img;
            }
        }
        return null;
    }

    public void openUblockDashboardWhenReady(Consumer<String> statusToast) {
        ensureInitialized();
        if (!Settings.browserUblockEnabled(appCtx)) {
            Settings.setBrowserUblockEnabled(appCtx, true);
            applyRuntimeSettings();
        }
        String dash = ublockDashboardUrl();
        if (dash != null) {
            pendingOpenUblockDash = false;
            allowUrlTemporarily(dash);
            createTab(dash, false, true);
            return;
        }
        pendingOpenUblockDash = true;
        if (statusToast != null) {
            statusToast.accept("Memuat dashboard uBlock Origin...");
        }
        // Query live AddonManager list immediately (picks up newly ready baseUrl/optionsPageUrl)
        refreshUblockFromController(true);
        // Secondary poll in case uBlock finishes booting right after
        main.postDelayed(() -> {
            if (pendingOpenUblockDash) {
                refreshUblockFromController(false);
            }
        }, 1200L);
        main.postDelayed(() -> {
            if (pendingOpenUblockDash) {
                refreshUblockFromController(false);
            }
        }, 3000L);
    }

    public String ublockPopupUrl() {
        if (ublockExt != null && ublockExt.metaData != null) {
            String base = ublockExt.metaData.baseUrl;
            if (base != null && base.startsWith("moz-extension:")) {
                return base.endsWith("/") ? (base + "popup-fenix.html") : (base + "/popup-fenix.html");
            }
        }
        return null;
    }

    public void ensureInitialized() {
        if (!initialized || runtime == null) {
            initialized = true;

            ContentBlocking.Settings cbSettings = buildContentBlockingSettings();
            GeckoRuntimeSettings runtimeSettings = new GeckoRuntimeSettings.Builder()
                    .javaScriptEnabled(Settings.browserJavascript(appCtx))
                    .globalPrivacyControlEnabled(Settings.browserDnt(appCtx))
                    .forceUserScalableEnabled(Settings.browserForceZoom(appCtx))
                    .preferredColorScheme(resolveColorScheme())
                    .fontSizeFactor(resolveFontScale())
                    .allowInsecureConnections(resolveHttpsOnly())
                    .trustedRecursiveResolverMode(resolveTrrMode())
                    .trustedRecursiveResolverUri(Settings.resolveDohUrl(appCtx))
                    .defaultRecursiveResolverUri(Settings.resolveDohUrl(appCtx))
                    .extensionsProcessEnabled(false)
                    .extensionsWebAPIEnabled(true)
                    .doubleTapZoomingEnabled(true)
                    .aboutConfigEnabled(true)
                    .lowMemoryDetection(true)
                    .glMsaaLevel(0)
                    .contentBlocking(cbSettings)
                    .build();

            this.runtime = GeckoRuntime.create(appCtx, runtimeSettings);
            applyDohSettings(this.runtime.getSettings());
            this.runtime.getOrientationController().setDelegate(new OrientationController.OrientationDelegate() {
                @Override
                public GeckoResult<AllowOrDeny> onOrientationLock(int aOrientation) {
                    webOrientationLocked = true;
                    Activity act = activityRef.get();
                    if (act != null) {
                        main.post(() -> act.setRequestedOrientation(aOrientation));
                        return GeckoResult.fromValue(AllowOrDeny.ALLOW);
                    }
                    return GeckoResult.fromValue(AllowOrDeny.DENY);
                }

                @Override
                public void onOrientationUnlock() {
                    webOrientationLocked = false;
                    Activity act = activityRef.get();
                    if (act != null) {
                        main.post(() -> act.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED));
                    }
                }
            });
            installBuiltInExtensions();
        }

        if (tabs.isEmpty()) {
            String home = Settings.browserHomeUrl(appCtx);
            createTab(home.isEmpty() ? null : normalizeUserInput(home), false, true);
        }
    }

    public void notifyConfigurationChanged(Configuration newConfig) {
        if (runtime != null) {
            try {
                runtime.orientationChanged();
            } catch (Exception ignored) {
            }
        }
    }

    public String userAgentForTab(BrowserTab tab) {
        String custom = Settings.customUserAgent(appCtx);
        if (custom != null && !custom.isEmpty()) {
            return custom;
        }
        return (tab != null && tab.desktopMode) ? DESKTOP_COMPAT_UA : MOBILE_COMPAT_UA;
    }

    public void setBrowserVisible(boolean visible) {
        if (runtime == null || tabs.isEmpty()) return;
        BrowserTab cur = activeTab();
        for (int i = 0; i < tabs.size(); i++) {
            BrowserTab t = tabs.get(i);
            boolean active = visible && (t == cur);
            try {
                t.session.setActive(active);
                t.session.setPriorityHint(active ? GeckoSession.PRIORITY_HIGH : GeckoSession.PRIORITY_DEFAULT);
                if (t.session.isOpen()) {
                    runtime.getWebExtensionController().setTabActive(t.session, active);
                }
            } catch (Exception ignored) {
            }
        }
    }

    private void installBuiltInExtensions() {
        if (runtime == null) return;
        WebExtensionController ctrl = runtime.getWebExtensionController();

        // Listen for onReady/onInstalled/onEnabled so we always receive updated metaData.baseUrl & optionsPageUrl
        ctrl.setAddonManagerDelegate(new WebExtensionController.AddonManagerDelegate() {
            @Override
            public void onReady(WebExtension extension) {
                if (extension != null && UBLOCK_ID.equals(extension.id)) {
                    main.post(() -> onUblockUpdated(extension, false));
                }
            }

            @Override
            public void onInstalled(WebExtension extension) {
                if (extension != null && UBLOCK_ID.equals(extension.id)) {
                    main.post(() -> onUblockUpdated(extension, false));
                }
            }

            @Override
            public void onEnabled(WebExtension extension) {
                if (extension != null && UBLOCK_ID.equals(extension.id)) {
                    main.post(() -> onUblockUpdated(extension, false));
                }
            }

            @Override
            public void onDisabled(WebExtension extension) {
                if (extension != null && UBLOCK_ID.equals(extension.id)) {
                    main.post(() -> {
                        ublockExt = extension;
                        notifyStateChanged();
                    });
                }
            }
        });

        installUblockExtension();
        installHelperExtension();
    }

    private void installUblockExtension() {
        if (runtime == null || ublockInstallInFlight) return;
        ublockInstallInFlight = true;
        final WebExtensionController ctrl = runtime.getWebExtensionController();

        ctrl.ensureBuiltIn(UBLOCK_URI, UBLOCK_ID).accept(ext -> {
            ublockInstallInFlight = false;
            if (ext != null) {
                ublockLastError = null;
                onUblockUpdated(ext, true);
            } else {
                fallbackInstallUblock();
            }
        }, err -> {
            ublockInstallInFlight = false;
            ublockLastError = err != null ? err.getMessage() : "ensureBuiltIn gagal";
            fallbackInstallUblock();
        });
    }

    private void fallbackInstallUblock() {
        if (runtime == null) return;
        final WebExtensionController ctrl = runtime.getWebExtensionController();
        ctrl.installBuiltIn(UBLOCK_URI).accept(ext -> {
            if (ext != null) {
                ublockLastError = null;
                onUblockUpdated(ext, true);
            } else {
                refreshUblockFromController(false);
            }
        }, err -> {
            ublockLastError = err != null ? err.getMessage() : "installBuiltIn gagal";
            refreshUblockFromController(false);
        });
    }

    private void refreshUblockFromController(boolean reinstallIfMissing) {
        if (runtime == null) return;
        WebExtensionController ctrl = runtime.getWebExtensionController();
        ctrl.list().accept(list -> {
            WebExtension found = null;
            if (list != null) {
                for (WebExtension w : list) {
                    if (w != null && UBLOCK_ID.equals(w.id)) {
                        found = w;
                        break;
                    }
                }
            }
            if (found != null) {
                final WebExtension uExt = found;
                main.post(() -> onUblockUpdated(uExt, false));
            } else if (reinstallIfMissing) {
                main.post(this::installUblockExtension);
            }
        }, err -> {
            if (reinstallIfMissing) {
                main.post(this::installUblockExtension);
            }
        });
    }

    private void onUblockUpdated(WebExtension ext, boolean configureDefaults) {
        if (ext == null || runtime == null) return;
        this.ublockExt = ext;
        this.ublockReady = true;
        WebExtensionController ctrl = runtime.getWebExtensionController();

        if (configureDefaults) {
            if (ext.metaData == null || !ext.metaData.allowedInPrivateBrowsing) {
                ctrl.setAllowedInPrivateBrowsing(ext, true).accept(updated -> {
                    if (updated != null) {
                        main.post(() -> onUblockUpdated(updated, false));
                    }
                }, err -> {
                });
            }
            if (!Settings.browserUblockEnabled(appCtx)) {
                ctrl.disable(ext, WebExtensionController.EnableSource.USER);
            }
        }

        ext.setActionDelegate(new WebExtension.ActionDelegate() {
            @Override
            public void onBrowserAction(WebExtension extension, GeckoSession session, WebExtension.Action action) {
                if (action == null) return;
                main.post(() -> {
                    if (session != null) {
                        BrowserTab t = findTabBySession(session);
                        if (t != null) {
                            t.ublockBadge = action.badgeText != null ? action.badgeText : "";
                            notifyStateChanged();
                        }
                    } else {
                        BrowserTab cur = activeTab();
                        if (cur != null && action.badgeText != null) {
                            cur.ublockBadge = action.badgeText;
                            notifyStateChanged();
                        }
                    }
                });
            }

            @Override
            public GeckoResult<GeckoSession> onOpenPopup(WebExtension extension, WebExtension.Action action) {
                return openExtensionPopupTab(ublockPopupUrl());
            }

            @Override
            public GeckoResult<GeckoSession> onTogglePopup(WebExtension extension, WebExtension.Action action) {
                return openExtensionPopupTab(ublockPopupUrl());
            }
        });
        ext.setTabDelegate(new WebExtension.TabDelegate() {
            @Override
            public GeckoResult<GeckoSession> onNewTab(WebExtension source, WebExtension.CreateTabDetails details) {
                String u = (details != null && details.url != null) ? details.url : ublockDashboardUrl();
                boolean activate = details == null || details.active == null || details.active;
                // GeckoView requires an UNOPENED GeckoSession from WebExtension.TabDelegate.onNewTab
                BrowserTab tab = createTab(null, false, activate, false);
                if (u != null && !u.isEmpty()) {
                    allowUrlTemporarily(u);
                    tab.url = u;
                }
                return GeckoResult.fromValue(tab.session);
            }

            @Override
            public void onOpenOptionsPage(WebExtension source) {
                String dash = ublockDashboardUrl();
                if (dash != null) {
                    main.post(() -> {
                        allowUrlTemporarily(dash);
                        createTab(dash, false, true);
                    });
                }
            }
        });

        notifyStateChanged();
        if (pendingOpenUblockDash) {
            String dash = ublockDashboardUrl();
            if (dash != null) {
                pendingOpenUblockDash = false;
                main.post(() -> {
                    allowUrlTemporarily(dash);
                    createTab(dash, false, true);
                });
            }
        }
    }

    private void installHelperExtension() {
        if (runtime == null) return;
        WebExtensionController ctrl = runtime.getWebExtensionController();
        // 2. VZDM+ Companion WebExtension (Media Sniffer, Cookie Bridge, window.open Guard)
        ctrl.ensureBuiltIn(HELPER_URI, HELPER_ID).accept(ext -> {
            if (ext == null) return;
            this.helperExt = ext;
            if (ext.metaData == null || !ext.metaData.allowedInPrivateBrowsing) {
                ctrl.setAllowedInPrivateBrowsing(ext, true);
            }
            ext.setMessageDelegate(new WebExtension.MessageDelegate() {
                @Override
                public void onConnect(WebExtension.Port port) {
                    helperPort = port;
                    port.setDelegate(new WebExtension.PortDelegate() {
                        @Override
                        public void onPortMessage(Object message, WebExtension.Port p) {
                            handleHelperMessage(message);
                        }

                        @Override
                        public void onDisconnect(WebExtension.Port p) {
                            if (helperPort == p) {
                                helperPort = null;
                            }
                        }
                    });
                    pushHelperConfig();
                }

                @Override
                public GeckoResult<Object> onMessage(String nativeApp, Object message, WebExtension.MessageSender sender) {
                    handleHelperMessage(message);
                    return null;
                }
            }, "vzdm");
            pushHelperConfig();
        }, err -> {
        });
    }

    private GeckoResult<GeckoSession> openExtensionPopupTab(String popupUrl) {
        // GeckoView requires an UNOPENED GeckoSession from ActionDelegate.onOpenPopup/onTogglePopup
        BrowserTab tab = createTab(null, false, true, false);
        if (popupUrl != null) {
            allowUrlTemporarily(popupUrl);
            tab.url = popupUrl;
        }
        return GeckoResult.fromValue(tab.session);
    }

    public void pushHelperConfig() {
        WebExtension.Port p = this.helperPort;
        if (p == null) return;
        try {
            JSONObject cfg = new JSONObject();
            cfg.put("type", "config");
            cfg.put("snifferEnabled", Settings.browserMediaSniffer(appCtx));
            cfg.put("blockPopups", Settings.browserBlockPopups(appCtx));
            JSONArray wl = new JSONArray();
            for (String h : BrowserStore.get(appCtx).whitelistedHosts()) {
                wl.put(h);
            }
            cfg.put("whitelist", wl);
            p.postMessage(cfg);
        } catch (Exception ignored) {
        }
    }

    private void handleHelperMessage(Object raw) {
        if (!(raw instanceof JSONObject)) return;
        final JSONObject obj = (JSONObject) raw;
        final String type = obj.optString("type", "");
        if ("cookies_result".equals(type)) {
            String reqId = obj.optString("reqId", "");
            String cookie = obj.optString("cookie", "");
            Consumer<String> cb = pendingCookieCallbacks.remove(reqId);
            if (cb != null) {
                main.post(() -> cb.accept(cookie));
            }
            return;
        }
        if ("popup_blocked".equals(type)) {
            final String url = obj.optString("url", "").trim();
            final String src = obj.optString("sourceUrl", "").trim();
            if (!url.isEmpty() && Settings.browserBlockPopups(appCtx)
                    && !BrowserStore.isAuthHost(url) && !BrowserStore.isAuthHost(src)) {
                main.post(() -> {
                    if (!isTemporarilyAllowed(url)
                            && !BrowserStore.get(appCtx).isPopupWhitelisted(src)
                            && !BrowserStore.get(appCtx).isPopupWhitelisted(url)) {
                        recordAndNotifyPopupBlocked(activeTab(), url, src);
                    }
                });
            }
            return;
        }
        if ("youtube_video".equals(type)) {
            final String videoId = obj.optString("videoId", "").trim();
            final String pageUrl = obj.optString("pageUrl", "").trim();
            final String title = obj.optString("title", "").trim();
            final long curTimeMs = obj.optLong("currentTime", 0L);
            final boolean playing = obj.optBoolean("playing", false);
            final int width = obj.optInt("width", 0);
            final int height = obj.optInt("height", 0);
            if (videoId.isEmpty()) return;
            main.post(() -> {
                BrowserTab tab = resolveTabForPageUrl(pageUrl);
                if (tab == null) tab = activeTab();
                if (tab == null) return;
                if (curTimeMs > 0L) tab.lastVideoTimeMs = curTimeMs;
                if (width > 0 && height > 0) {
                    tab.lastVideoWidth = width;
                    tab.lastVideoHeight = height;
                }
                handleYoutubeTabVideo(tab, videoId, title, playing);
            });
            return;
        }
        if ("video_time_update".equals(type)) {
            final long ctMs = obj.optLong("currentTime", 0L);
            final String pageUrl = obj.optString("pageUrl", "").trim();
            if (ctMs > 0L) {
                main.post(() -> {
                    BrowserTab tab = resolveTabForPageUrl(pageUrl);
                    if (tab != null) tab.lastVideoTimeMs = ctMs;
                });
            }
            return;
        }
        if ("video_playing".equals(type)) {
            final String rawUrl = obj.optString("url", "").trim();
            final String pageUrl = obj.optString("pageUrl", "").trim();
            final String frameUrl = obj.optString("frameUrl", "").trim();
            final String ua = obj.optString("userAgent", "").trim();
            final String title = obj.optString("title", "").trim();
            final String poster = obj.optString("poster", "").trim();
            final int width = obj.optInt("width", 0);
            final int height = obj.optInt("height", 0);
            final long duration = obj.optLong("duration", 0L);
            final long curTimeMs = obj.optLong("currentTime", 0L);
            if (rawUrl.isEmpty()) return;

            main.post(() -> {
                BrowserTab tab = resolveTabForPageUrl(pageUrl);
                if (tab == null) tab = activeTab();
                if (tab == null) return;
                if (curTimeMs > 0L) tab.lastVideoTimeMs = curTimeMs;
                if (width > 0 && height > 0) {
                    tab.lastVideoWidth = width;
                    tab.lastVideoHeight = height;
                }

                String ytId = YoutubeStreamExtractor.extractVideoId(tab.url);
                if (ytId == null) ytId = YoutubeStreamExtractor.extractVideoId(pageUrl);
                if (ytId != null) {
                    handleYoutubeTabVideo(tab, ytId, title, true);
                    return;
                }

                SniffedMedia target = null;
                if ((rawUrl.startsWith("http://") || rawUrl.startsWith("https://"))
                        && !isSegmentOrJunkMediaUrl(rawUrl, "")) {
                    Map<String, String> hdrs = new LinkedHashMap<>();
                    String ref = !frameUrl.isEmpty() ? frameUrl : (!pageUrl.isEmpty() ? pageUrl : tab.url);
                    if (ref != null && ref.startsWith("http")) {
                        hdrs.put("Referer", ref);
                    }
                    hdrs.put("User-Agent", !ua.isEmpty() ? ua : MOBILE_COMPAT_UA);
                    boolean isHls = HlsPlaylist.isHlsUrl(rawUrl);
                    boolean isDash = DashPlaylist.isDashUrl(rawUrl);
                    String fn = HttpCore.fileNameFromUrl(rawUrl);
                    if (fn == null || fn.isEmpty()) fn = isHls ? "video.m3u8" : (isDash ? "video.mpd" : "video.mp4");
                    target = new SniffedMedia(rawUrl, "",
                            isHls ? "application/x-mpegURL" : (isDash ? "application/dash+xml" : "video/mp4"),
                            -1L, fn, isHls, isDash, false, "", hdrs, System.currentTimeMillis(),
                            poster, title, width, height, duration);
                    upsertSniffedMedia(tab, target, false);
                } else if (rawUrl.startsWith("blob:")) {
                    // MSE/HLS/DASH player: match highest-priority playable stream on this tab
                    for (int i = 0; i < tab.sniffedMedia.size(); i++) {
                        SniffedMedia m = tab.sniffedMedia.get(i);
                        if (m.isHls || m.isDash || m.isYoutube || m.isVideoLike()) {
                            SniffedMedia enriched = new SniffedMedia(
                                    m.url, m.audioUrl, m.mime, m.size, m.fileName, m.isHls, m.isDash, m.isYoutube,
                                    m.qualityHint, m.headers, m.detectedAt,
                                    !poster.isEmpty() ? poster : m.posterUrl,
                                    !title.isEmpty() ? title : m.pageTitle,
                                    width > 0 ? width : m.width,
                                    height > 0 ? height : m.height,
                                    duration > 0 ? duration : m.durationSec);
                            tab.sniffedMedia.set(i, enriched);
                            target = enriched;
                            break;
                        }
                    }
                }
                if (target != null) {
                    notifyStateChanged();
                    for (Listener l : listeners) {
                        l.onVideoPlaying(target);
                    }
                }
            });
            return;
        }
        if ("media".equals(type)) {
            if (!Settings.browserMediaSniffer(appCtx)) return;
            final String url = obj.optString("url", "").trim();
            if (url.isEmpty()) return;
            final String mime = obj.optString("mime", "");
            if (isSegmentOrJunkMediaUrl(url, mime)) return;
            if (url.contains("googlevideo.com/videoplayback")) return;
            final String audioUrl = obj.optString("audioUrl", "").trim();
            final long size = obj.optLong("size", -1L);
            final String disposition = obj.optString("disposition", "");
            final boolean isHls = obj.optBoolean("isHls", false) || HlsPlaylist.isHlsUrl(url)
                    || mime.toLowerCase(Locale.US).contains("mpegurl");
            final boolean isDash = obj.optBoolean("isDash", false) || DashPlaylist.isDashUrl(url)
                    || DashPlaylist.isDashMime(mime);
            final String qualityHint = obj.optString("qualityHint", "").trim();
            final String pageUrl = obj.optString("pageUrl", "").trim();
            final String pageTitle = obj.optString("pageTitle", "").trim();
            final String poster = obj.optString("poster", "").trim();
            final int width = obj.optInt("width", 0);
            final int height = obj.optInt("height", 0);
            final long duration = obj.optLong("duration", 0L);
            final Map<String, String> hdrs = new LinkedHashMap<>();
            JSONObject hObj = obj.optJSONObject("headers");
            if (hObj != null) {
                Iterator<String> keys = hObj.keys();
                while (keys.hasNext()) {
                    String k = keys.next();
                    String v = hObj.optString(k, "");
                    if (!v.isEmpty()) putHeaderCanonical(hdrs, k, v);
                }
            }
            String fn = HttpCore.fileNameFromContentDisposition(disposition);
            if (fn == null || fn.isEmpty()) fn = HttpCore.fileNameFromUrl(url);
            if (fn == null || fn.isEmpty() || fn.startsWith("videoplayback")) {
                String cleanTitle = !pageTitle.isEmpty() ? HttpCore.sanitize(pageTitle) : null;
                if (cleanTitle != null && cleanTitle.length() > 3) {
                    if (cleanTitle.length() > 64) cleanTitle = cleanTitle.substring(0, 64);
                    fn = cleanTitle + (isHls ? ".m3u8" : (isDash ? ".mpd" : ".mp4"));
                } else {
                    fn = isHls ? "video.m3u8" : (isDash ? "video.mpd" : "video.mp4");
                }
            }
            final String finalFn = HttpCore.ensureExtension(fn, mime);

            main.post(() -> {
                BrowserTab tab = resolveTabForPageUrl(pageUrl);
                if (tab == null) tab = activeTab();
                if (tab == null) return;
                if (isYoutubePageUrl(tab.url)) return;
                // Only add fallback Referer / User-Agent if network headers did NOT already capture them (never overwrite iframe Referer!)
                if (getHeaderIgnoreCase(hdrs, "Referer") == null && tab.url != null && tab.url.startsWith("http")) {
                    hdrs.put("Referer", tab.url);
                }
                if (getHeaderIgnoreCase(hdrs, "User-Agent") == null) {
                    hdrs.put("User-Agent", MOBILE_COMPAT_UA);
                }
                String resolvedTitle = !pageTitle.isEmpty() ? pageTitle
                        : (tab.title != null && !"Tab baru".equals(tab.title) ? tab.title : "");
                SniffedMedia item = new SniffedMedia(
                        url, audioUrl, mime, size, finalFn, isHls, isDash, false, qualityHint,
                        hdrs, System.currentTimeMillis(), poster, resolvedTitle, width, height, duration);
                upsertSniffedMedia(tab, item, true);
                notifyStateChanged();
                notifyMediaScanUpdated();
            });
            return;
        }
        if ("image_net".equals(type)) {
            if (!Settings.browserMediaSniffer(appCtx)) return;
            final String rawUrl = obj.optString("url", "").trim();
            if (!rawUrl.startsWith("http")) return;
            final String mime = obj.optString("mime", "image/jpeg");
            final long size = obj.optLong("size", -1L);
            final String pageTitle = obj.optString("pageTitle", "").trim();
            final Map<String, String> hdrs = new LinkedHashMap<>();
            JSONObject hObj = obj.optJSONObject("headers");
            if (hObj != null) {
                Iterator<String> keys = hObj.keys();
                while (keys.hasNext()) {
                    String k = keys.next();
                    String v = hObj.optString(k, "");
                    if (!v.isEmpty()) hdrs.put(k, v);
                }
            }
            final ImageHdResolver.Resolved res = ImageHdResolver.resolve(rawUrl, null);
            main.post(() -> {
                BrowserTab tab = activeTab();
                if (tab == null || tab.isHomePage()) return;
                if (!hdrs.containsKey("Referer") && tab.url != null && tab.url.startsWith("http")) {
                    hdrs.put("Referer", tab.url);
                }
                if (!hdrs.containsKey("User-Agent")) {
                    hdrs.put("User-Agent", MOBILE_COMPAT_UA);
                }
                SniffedImage img = new SniffedImage(
                        res.hdUrl, rawUrl, rawUrl, mime, size, 0, 0,
                        pageTitle, res.upgraded ? res.tag : "NET", hdrs, System.currentTimeMillis());
                upsertSniffedImage(tab, img);
                notifyStateChanged();
            });
            return;
        }
        if ("deep_image_hold".equals(type)) {
            final String srcUrl = obj.optString("srcUrl", "").trim();
            final String hdUrl = obj.optString("hdUrl", "").trim();
            if (srcUrl.isEmpty() && hdUrl.isEmpty()) return;
            final DeepImageHit hit = new DeepImageHit(
                    srcUrl,
                    hdUrl,
                    obj.optString("tag", "IMG"),
                    obj.optString("linkUrl", ""),
                    obj.optInt("width", 0),
                    obj.optInt("height", 0),
                    obj.optString("alt", ""),
                    obj.optString("pageUrl", ""));
            main.post(() -> {
                for (Listener l : listeners) {
                    l.onDeepImageHold(hit);
                }
            });
            return;
        }
        if ("media_dom_batch".equals(type)) {
            final boolean forced = obj.optBoolean("forced", false);
            if (!forced && !Settings.browserMediaSniffer(appCtx)) return;
            final JSONArray arr = obj.optJSONArray("items");
            final String pageUrl = obj.optString("pageUrl", "").trim();
            final String frameUrl = obj.optString("frameUrl", "").trim();
            final String ua = obj.optString("userAgent", "").trim();
            final String pageTitle = obj.optString("pageTitle", "").trim();
            if (isYoutubePageUrl(pageUrl)) {
                String ytId = YoutubeStreamExtractor.extractVideoId(pageUrl);
                if (ytId != null) {
                    main.post(() -> {
                        BrowserTab tab = resolveTabForPageUrl(pageUrl);
                        if (tab != null) handleYoutubeTabVideo(tab, ytId, pageTitle, false);
                    });
                }
                return;
            }
            final List<SniffedMedia> parsed = new ArrayList<>();
            long now = System.currentTimeMillis();
            if (arr != null) {
                for (int i = 0; i < arr.length() && i < 40; i++) {
                    JSONObject it = arr.optJSONObject(i);
                    if (it == null) continue;
                    String url = it.optString("url", "").trim();
                    String mime = it.optString("mime", "");
                    if (!url.startsWith("http") || isSegmentOrJunkMediaUrl(url, mime)) continue;
                    if (url.contains("googlevideo.com/videoplayback")) continue;
                    String audioUrl = it.optString("audioUrl", "").trim();
                    String poster = it.optString("poster", "").trim();
                    String itTitle = it.optString("title", "").trim();
                    if (itTitle.isEmpty()) itTitle = pageTitle;
                    String qHint = it.optString("qualityHint", "").trim();
                    long sz = it.optLong("size", -1L);
                    int w = it.optInt("width", 0);
                    int h = it.optInt("height", 0);
                    long dur = it.optLong("duration", 0L);
                    boolean isHls = it.optBoolean("isHls", false) || HlsPlaylist.isHlsUrl(url)
                            || mime.toLowerCase(Locale.US).contains("mpegurl");
                    boolean isDash = it.optBoolean("isDash", false) || DashPlaylist.isDashUrl(url)
                            || DashPlaylist.isDashMime(mime);
                    String fn = HttpCore.fileNameFromUrl(url);
                    if (fn == null || fn.isEmpty() || fn.startsWith("videoplayback")) {
                        String cleanT = !itTitle.isEmpty() ? HttpCore.sanitize(itTitle) : null;
                        if (cleanT != null && cleanT.length() > 3) {
                            if (cleanT.length() > 64) cleanT = cleanT.substring(0, 64);
                            fn = cleanT + (isHls ? ".m3u8" : (isDash ? ".mpd" : ".mp4"));
                        } else {
                            fn = isHls ? "video.m3u8" : (isDash ? "video.mpd" : "video.mp4");
                        }
                    }
                    fn = HttpCore.ensureExtension(fn, mime);
                    Map<String, String> hdrs = new LinkedHashMap<>();
                    String ref = !frameUrl.isEmpty() ? frameUrl : pageUrl;
                    if (!ref.isEmpty() && ref.startsWith("http")) {
                        hdrs.put("Referer", ref);
                    }
                    hdrs.put("User-Agent", !ua.isEmpty() ? ua : MOBILE_COMPAT_UA);
                    parsed.add(new SniffedMedia(url, audioUrl, mime, sz, fn, isHls, isDash, false, qHint,
                            hdrs, now, poster, itTitle, w, h, dur));
                }
            }
            main.post(() -> {
                BrowserTab tab = resolveTabForPageUrl(pageUrl);
                if (tab == null || tab.isHomePage()) return;
                for (SniffedMedia m : parsed) {
                    if (getHeaderIgnoreCase(m.headers, "Referer") == null
                            && tab.url != null && tab.url.startsWith("http")) {
                        m.headers.put("Referer", tab.url);
                    }
                    upsertSniffedMedia(tab, m, false);
                }
                notifyStateChanged();
                notifyMediaScanUpdated();
            });
            return;
        }
        if ("images_batch".equals(type)) {
            final boolean forced = obj.optBoolean("forced", false);
            if (!forced && !Settings.browserMediaSniffer(appCtx)) return;
            final JSONArray arr = obj.optJSONArray("images");
            final String pageUrl = obj.optString("pageUrl", "").trim();
            final String pageTitle = obj.optString("pageTitle", "").trim();
            if (arr == null || arr.length() == 0) {
                if (forced) main.post(this::notifyMediaScanUpdated);
                return;
            }

            final List<SniffedImage> parsed = new ArrayList<>();
            long now = System.currentTimeMillis();
            for (int i = 0; i < arr.length() && i < 80; i++) {
                JSONObject it = arr.optJSONObject(i);
                if (it == null) continue;
                String rawUrl = it.optString("url", "").trim();
                if (!rawUrl.startsWith("http")) continue;
                String preview = it.optString("preview", rawUrl).trim();
                int w = it.optInt("w", 0);
                int h = it.optInt("h", 0);
                String alt = it.optString("alt", "").trim();
                String domTag = it.optString("tag", "IMG").trim();

                ImageHdResolver.Resolved res = ImageHdResolver.resolve(rawUrl, null);
                String finalUrl = res.hdUrl;
                String finalTag = "ORI".equals(domTag) ? "ORI" : (res.upgraded ? res.tag : domTag);
                Map<String, String> hdrs = new LinkedHashMap<>();
                if (!pageUrl.isEmpty() && pageUrl.startsWith("http")) {
                    hdrs.put("Referer", pageUrl);
                }
                hdrs.put("User-Agent", MOBILE_COMPAT_UA);
                hdrs.put("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8");
                parsed.add(new SniffedImage(
                        finalUrl, rawUrl, !preview.isEmpty() ? preview : rawUrl, "",
                        -1L, w, h, !alt.isEmpty() ? alt : pageTitle, finalTag, hdrs, now));
            }
            if (parsed.isEmpty()) {
                if (forced) main.post(this::notifyMediaScanUpdated);
                return;
            }

            main.post(() -> {
                BrowserTab tab = resolveTabForPageUrl(pageUrl);
                if (tab == null || tab.isHomePage()) return;
                for (SniffedImage img : parsed) {
                    if (!img.headers.containsKey("Referer") && tab.url != null && tab.url.startsWith("http")) {
                        img.headers.put("Referer", tab.url);
                    }
                    upsertSniffedImage(tab, img);
                }
                java.util.Collections.sort(tab.sniffedImages, (a, b) -> Long.compare(b.sortScore(), a.sortScore()));
                notifyStateChanged();
                notifyMediaScanUpdated();
            });
        }
    }

    private void upsertSniffedImage(BrowserTab tab, SniffedImage item) {
        for (int i = 0; i < tab.sniffedImages.size(); i++) {
            SniffedImage old = tab.sniffedImages.get(i);
            if (item.url.equals(old.url) || item.previewUrl.equals(old.previewUrl)) {
                String bestUrl = ("ORI".equals(old.tag) && !"ORI".equals(item.tag)) ? old.url : item.url;
                String bestTag = ("ORI".equals(old.tag) || "ORI".equals(item.tag)) ? "ORI"
                        : (("HD".equals(old.tag) || "HD".equals(item.tag)) ? "HD"
                        : (("SRCSET".equals(old.tag) || "SRCSET".equals(item.tag)) ? "SRCSET" : item.tag));
                Map<String, String> mergedHdrs = new LinkedHashMap<>(old.headers);
                mergedHdrs.putAll(item.headers);
                SniffedImage merged = new SniffedImage(
                        bestUrl,
                        !item.fallbackUrl.isEmpty() ? item.fallbackUrl : old.fallbackUrl,
                        !item.previewUrl.isEmpty() ? item.previewUrl : old.previewUrl,
                        !item.mime.isEmpty() ? item.mime : old.mime,
                        Math.max(item.size, old.size),
                        Math.max(item.width, old.width),
                        Math.max(item.height, old.height),
                        !item.title.isEmpty() ? item.title : old.title,
                        bestTag,
                        mergedHdrs,
                        Math.max(item.detectedAt, old.detectedAt));
                tab.sniffedImages.set(i, merged);
                return;
            }
        }
        tab.sniffedImages.add(item);
        while (tab.sniffedImages.size() > 80) {
            tab.sniffedImages.remove(tab.sniffedImages.size() - 1);
        }
    }

    public static boolean isYoutubePageUrl(String url) {
        if (url == null || url.isEmpty()) return false;
        String h = BrowserStore.normalizeHost(url).toLowerCase(Locale.US);
        return h.equals("youtube.com") || h.endsWith(".youtube.com") || h.equals("youtu.be");
    }

    public static String getHeaderIgnoreCase(Map<String, String> map, String name) {
        if (map == null || name == null) return null;
        for (Map.Entry<String, String> e : map.entrySet()) {
            if (e.getKey() != null && e.getKey().equalsIgnoreCase(name)) {
                return e.getValue();
            }
        }
        return null;
    }

    public static void putHeaderCanonical(Map<String, String> map, String name, String val) {
        if (map == null || name == null || val == null || val.isEmpty()) return;
        String canon = name;
        if (name.equalsIgnoreCase("referer")) canon = "Referer";
        else if (name.equalsIgnoreCase("origin")) canon = "Origin";
        else if (name.equalsIgnoreCase("user-agent")) canon = "User-Agent";
        else if (name.equalsIgnoreCase("cookie")) canon = "Cookie";
        else if (name.equalsIgnoreCase("authorization")) canon = "Authorization";
        java.util.Iterator<String> it = map.keySet().iterator();
        while (it.hasNext()) {
            String k = it.next();
            if (k != null && k.equalsIgnoreCase(canon)) {
                it.remove();
            }
        }
        map.put(canon, val);
    }

    private void handleYoutubeTabVideo(final BrowserTab tab, final String videoId,
                                       final String fallbackTitle, final boolean notifyPlaying) {
        if (tab == null || videoId == null || videoId.isEmpty()) return;
        final String watchUrl = "https://www.youtube.com/watch?v=" + videoId;
        final String defPoster = "https://i.ytimg.com/vi/" + videoId + "/hqdefault.jpg";
        final String cleanFbTitle = (fallbackTitle != null && !fallbackTitle.trim().isEmpty())
                ? fallbackTitle.replace(" - YouTube", "").trim()
                : "YouTube Video";

        // If resolved streams are not present yet, add instant watch placeholder so Play/Fullscreen works at 0ms
        if (tab.sniffedMedia.isEmpty()) {
            Map<String, String> phHdrs = new LinkedHashMap<>();
            phHdrs.put("User-Agent", YoutubeStreamExtractor.UA_ANDROID);
            SniffedMedia placeholder = new SniffedMedia(
                    watchUrl, "", "video/mp4", -1L,
                    HttpCore.sanitize(cleanFbTitle) + ".mp4",
                    false, false, true, "HD",
                    phHdrs, System.currentTimeMillis(), defPoster, cleanFbTitle, 1280, 720, 0L);
            tab.sniffedMedia.add(placeholder);
            notifyStateChanged();
            notifyMediaScanUpdated();
        }

        if (notifyPlaying && !tab.sniffedMedia.isEmpty()) {
            SniffedMedia bestNow = tab.sniffedMedia.get(0);
            for (Listener l : listeners) {
                l.onVideoPlaying(bestNow);
            }
        }

        YoutubeStreamExtractor.resolveAsync(videoId, false, resolved -> {
            if (resolved == null || resolved.streams.isEmpty()) return;
            String curVid = YoutubeStreamExtractor.extractVideoId(tab.url);
            if (curVid != null && !videoId.equals(curVid)) return;

            // Remove watchUrl placeholder and replace with real verified Innertube streams
            for (int i = tab.sniffedMedia.size() - 1; i >= 0; i--) {
                SniffedMedia ex = tab.sniffedMedia.get(i);
                if (watchUrl.equals(ex.url) || ex.isYoutube) {
                    tab.sniffedMedia.remove(i);
                }
            }

            String finalTitle = !resolved.title.isEmpty() ? resolved.title : cleanFbTitle;
            String safeBase = HttpCore.sanitize(finalTitle);
            if (safeBase == null || safeBase.length() < 2) safeBase = "youtube_" + videoId;
            if (safeBase.length() > 56) safeBase = safeBase.substring(0, 56);
            long now = System.currentTimeMillis();

            for (YoutubeStreamExtractor.StreamOption opt : resolved.streams) {
                Map<String, String> sh = new LinkedHashMap<>();
                sh.put("User-Agent", opt.userAgent);
                String ext = opt.isAudioOnly ? ".m4a" : (opt.isHls ? ".m3u8" : ".mp4");
                String tag = HttpCore.sanitize(opt.label.replace(" ", "_"));
                String fn = safeBase + (tag != null && !tag.isEmpty() ? ("_" + tag) : "") + ext;
                SniffedMedia sm = new SniffedMedia(
                        opt.videoUrl,
                        opt.audioUrl,
                        opt.mime,
                        opt.contentLength,
                        fn,
                        opt.isHls,
                        false,
                        true,
                        opt.label,
                        sh,
                        now,
                        resolved.posterUrl,
                        finalTitle,
                        opt.width,
                        opt.height,
                        resolved.durationSec
                );
                upsertSniffedMedia(tab, sm, true);
            }
            notifyStateChanged();
            notifyMediaScanUpdated();
            if (notifyPlaying && !tab.sniffedMedia.isEmpty()) {
                SniffedMedia bestResolved = tab.sniffedMedia.get(0);
                for (Listener l : listeners) {
                    l.onVideoPlaying(bestResolved);
                }
            }
        });
    }

    private void upsertSniffedMedia(BrowserTab tab, SniffedMedia item, boolean preferNewHeaders) {
        if (isSegmentOrJunkMediaUrl(item.url, item.mime)) return;
        for (int i = 0; i < tab.sniffedMedia.size(); i++) {
            SniffedMedia old = tab.sniffedMedia.get(i);
            if (item.url.equals(old.url)) {
                Map<String, String> mergedHdrs = new LinkedHashMap<>();
                if (old.headers != null) {
                    for (Map.Entry<String, String> e : old.headers.entrySet()) {
                        putHeaderCanonical(mergedHdrs, e.getKey(), e.getValue());
                    }
                }
                if (item.headers != null) {
                    for (Map.Entry<String, String> e : item.headers.entrySet()) {
                        if (preferNewHeaders || getHeaderIgnoreCase(mergedHdrs, e.getKey()) == null) {
                            putHeaderCanonical(mergedHdrs, e.getKey(), e.getValue());
                        }
                    }
                }
                SniffedMedia merged = new SniffedMedia(
                        item.url,
                        !item.audioUrl.isEmpty() ? item.audioUrl : old.audioUrl,
                        !item.mime.isEmpty() ? item.mime : old.mime,
                        item.size > 0 ? item.size : old.size,
                        !item.fileName.isEmpty() ? item.fileName : old.fileName,
                        item.isHls || old.isHls,
                        item.isDash || old.isDash,
                        item.isYoutube || old.isYoutube,
                        !item.qualityHint.isEmpty() ? item.qualityHint : old.qualityHint,
                        mergedHdrs,
                        item.detectedAt,
                        !item.posterUrl.isEmpty() ? item.posterUrl : old.posterUrl,
                        !item.pageTitle.isEmpty() ? item.pageTitle : old.pageTitle,
                        item.width > 0 ? item.width : old.width,
                        item.height > 0 ? item.height : old.height,
                        item.durationSec > 0 ? item.durationSec : old.durationSec);
                tab.sniffedMedia.set(i, merged);
                java.util.Collections.sort(tab.sniffedMedia, (a, b) -> {
                    int cmp = Integer.compare(b.sortPriority(), a.sortPriority());
                    return cmp != 0 ? cmp : Long.compare(b.detectedAt, a.detectedAt);
                });
                return;
            }
        }
        tab.sniffedMedia.add(0, item);
        java.util.Collections.sort(tab.sniffedMedia, (a, b) -> {
            int cmp = Integer.compare(b.sortPriority(), a.sortPriority());
            return cmp != 0 ? cmp : Long.compare(b.detectedAt, a.detectedAt);
        });
        while (tab.sniffedMedia.size() > 30) {
            tab.sniffedMedia.remove(tab.sniffedMedia.size() - 1);
        }
    }

    public void fetchCookiesForUrl(String url, Consumer<String> callback) {
        BrowserTab cur = activeTab();
        String pageUrl = (cur != null && cur.url != null) ? cur.url : "";
        boolean isPriv = cur != null && cur.isPrivate;
        fetchCookiesForUrl(url, pageUrl, isPriv, callback);
    }

    public void fetchCookiesForUrl(String url, String pageUrl, boolean isPrivate, Consumer<String> callback) {
        if (url == null || !url.startsWith("http") || helperPort == null) {
            callback.accept("");
            return;
        }
        final String reqId = "ck_" + cookieReqSeq.getAndIncrement();
        pendingCookieCallbacks.put(reqId, callback);
        try {
            JSONObject msg = new JSONObject();
            msg.put("type", "get_cookies");
            msg.put("reqId", reqId);
            msg.put("url", url);
            msg.put("pageUrl", pageUrl != null ? pageUrl : "");
            msg.put("isPrivate", isPrivate);
            helperPort.postMessage(msg);
            // Fast timeout fallback so download dialog never stalls
            main.postDelayed(() -> {
                Consumer<String> stale = pendingCookieCallbacks.remove(reqId);
                if (stale != null) {
                    stale.accept("");
                }
            }, 650L);
        } catch (Exception e) {
            Consumer<String> stale = pendingCookieCallbacks.remove(reqId);
            if (stale != null) stale.accept("");
        }
    }

    // === Runtime Settings Live Sync ===

    public void applyRuntimeSettings() {
        if (runtime == null) return;
        GeckoRuntimeSettings gs = runtime.getSettings();
        gs.setJavaScriptEnabled(Settings.browserJavascript(appCtx));
        gs.setGlobalPrivacyControl(Settings.browserDnt(appCtx));
        gs.setForceUserScalableEnabled(Settings.browserForceZoom(appCtx));
        gs.setPreferredColorScheme(resolveColorScheme());
        gs.setFontSizeFactor(resolveFontScale());
        gs.setAllowInsecureConnections(resolveHttpsOnly());
        applyDohSettings(gs);

        ContentBlocking.Settings cb = gs.getContentBlocking();
        applyContentBlockingValues(cb);

        boolean tpEnabled = !"Mati".equals(Settings.browserEtpMode(appCtx));
        boolean jsEnabled = Settings.browserJavascript(appCtx);
        for (BrowserTab tab : tabs) {
            boolean isAuth = BrowserStore.isAuthHost(tab.url);
            tab.session.getSettings().setUseTrackingProtection(tpEnabled && !isAuth);
            tab.session.getSettings().setAllowJavascript(jsEnabled);
        }

        if (ublockExt != null) {
            WebExtensionController ctrl = runtime.getWebExtensionController();
            if (Settings.browserUblockEnabled(appCtx)) {
                ctrl.enable(ublockExt, WebExtensionController.EnableSource.USER);
            } else {
                ctrl.disable(ublockExt, WebExtensionController.EnableSource.USER);
            }
        }
        pushHelperConfig();
        notifyStateChanged();
    }

    private ContentBlocking.Settings buildContentBlockingSettings() {
        ContentBlocking.Settings.Builder b = new ContentBlocking.Settings.Builder()
                .safeBrowsing(ContentBlocking.SafeBrowsing.DEFAULT);
        String etp = Settings.browserEtpMode(appCtx);
        if ("Mati".equals(etp)) {
            b.enhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.NONE);
            b.antiTracking(ContentBlocking.AntiTracking.NONE);
        } else if ("Standar".equals(etp)) {
            b.enhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.DEFAULT);
            b.antiTracking(ContentBlocking.AntiTracking.DEFAULT);
        } else {
            b.enhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.STRICT);
            b.antiTracking(ContentBlocking.AntiTracking.STRICT);
        }
        b.cookieBehavior(resolveCookieBehavior());
        b.cookieBehaviorPrivateMode(resolveCookieBehavior());
        return b.build();
    }

    private void applyContentBlockingValues(ContentBlocking.Settings cb) {
        if (cb == null) return;
        String etp = Settings.browserEtpMode(appCtx);
        if ("Mati".equals(etp)) {
            cb.setEnhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.NONE);
            cb.setAntiTracking(ContentBlocking.AntiTracking.NONE);
        } else if ("Standar".equals(etp)) {
            cb.setEnhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.DEFAULT);
            cb.setAntiTracking(ContentBlocking.AntiTracking.DEFAULT);
        } else {
            cb.setEnhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.STRICT);
            cb.setAntiTracking(ContentBlocking.AntiTracking.STRICT);
        }
        int cBehavior = resolveCookieBehavior();
        cb.setCookieBehavior(cBehavior);
        cb.setCookieBehaviorPrivateMode(cBehavior);
        cb.setSafeBrowsing(ContentBlocking.SafeBrowsing.DEFAULT);
    }

    private int resolveCookieBehavior() {
        String mode = Settings.browserCookieMode(appCtx);
        if ("Blokir pihak ke-3".equals(mode)) {
            return ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY;
        }
        if ("Izinkan semua".equals(mode)) {
            return ContentBlocking.CookieBehavior.ACCEPT_ALL;
        }
        return ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS;
    }

    private int resolveHttpsOnly() {
        String mode = Settings.browserHttpsOnly(appCtx);
        if ("Semua".equals(mode)) return GeckoRuntimeSettings.HTTPS_ONLY;
        if ("Privat".equals(mode)) return GeckoRuntimeSettings.HTTPS_ONLY_PRIVATE;
        return GeckoRuntimeSettings.ALLOW_ALL;
    }

    private int resolveColorScheme() {
        String mode = Settings.browserWebTheme(appCtx);
        if ("Gelap".equals(mode)) return GeckoRuntimeSettings.COLOR_SCHEME_DARK;
        if ("Terang".equals(mode)) return GeckoRuntimeSettings.COLOR_SCHEME_LIGHT;
        return Ui.isLight(appCtx)
                ? GeckoRuntimeSettings.COLOR_SCHEME_LIGHT
                : GeckoRuntimeSettings.COLOR_SCHEME_DARK;
    }

    private float resolveFontScale() {
        String s = Settings.browserWebFontScale(appCtx);
        if ("85%".equals(s)) return 0.85f;
        if ("115%".equals(s)) return 1.15f;
        if ("130%".equals(s)) return 1.30f;
        return 1.0f;
    }

    private int resolveTrrMode() {
        String mode = Settings.browserDohMode(appCtx);
        if ("Mati".equals(mode)) return GeckoRuntimeSettings.TRR_MODE_OFF;
        if ("Ketat".equals(mode)) return GeckoRuntimeSettings.TRR_MODE_ONLY;
        return GeckoRuntimeSettings.TRR_MODE_FIRST;
    }

    private void applyDohSettings(GeckoRuntimeSettings gs) {
        if (gs == null) return;
        int trrMode = resolveTrrMode();
        String uri = Settings.resolveDohUrl(appCtx);
        gs.setTrustedRecursiveResolverMode(trrMode);
        gs.setTrustedRecursiveResolverUri(uri);
        gs.setDefaultRecursiveResolverUri(uri);
        gs.setDohAutoselectEnabled(Settings.browserDohAutoSelect(appCtx));
        gs.setTrustedRecursiveResolverExcludedDomains(Settings.dohExcludedList(appCtx));
        HttpCore.syncDohSettings(appCtx);
    }

    public void clearBrowserData(int mask, boolean recreateTabIfCleared, Runnable onDone) {
        if ((mask & Settings.CLEAR_TABS) != 0) {
            for (BrowserTab t : tabs) {
                try {
                    t.session.close();
                } catch (Exception ignored) {
                }
            }
            tabs.clear();
            activeIndex = -1;
            if (recreateTabIfCleared && runtime != null) {
                createTab(null, false, true);
            }
        }
        if ((mask & Settings.CLEAR_HISTORY) != 0) {
            BrowserStore.get(appCtx).clearHistory();
        }
        if ((mask & Settings.CLEAR_BLOCKED_LOG) != 0) {
            globalBlockedLog.clear();
            for (BrowserTab t : tabs) {
                t.blockedPopups.clear();
            }
        }
        for (BrowserTab t : tabs) {
            t.sniffedMedia.clear();
            t.sniffedImages.clear();
        }

        long geckoFlags = 0L;
        if ((mask & Settings.CLEAR_COOKIES) != 0) {
            geckoFlags |= StorageController.ClearFlags.COOKIES | StorageController.ClearFlags.AUTH_SESSIONS;
        }
        if ((mask & Settings.CLEAR_CACHE) != 0) {
            geckoFlags |= StorageController.ClearFlags.ALL_CACHES;
        }
        if ((mask & Settings.CLEAR_SITE_DATA) != 0) {
            geckoFlags |= StorageController.ClearFlags.DOM_STORAGES | StorageController.ClearFlags.SITE_DATA;
        }
        if ((mask & Settings.CLEAR_PERMISSIONS) != 0) {
            geckoFlags |= StorageController.ClearFlags.PERMISSIONS;
        }

        if (runtime != null && geckoFlags != 0L) {
            runtime.getStorageController().clearData(geckoFlags).accept(v -> main.post(() -> {
                notifyStateChanged();
                if (onDone != null) onDone.run();
            }), err -> main.post(() -> {
                notifyStateChanged();
                if (onDone != null) onDone.run();
            }));
        } else {
            notifyStateChanged();
            if (onDone != null) onDone.run();
        }
    }

    public void clearOnExitIfEnabled(Runnable onDone) {
        if (!Settings.browserClearOnExit(appCtx)) {
            if (onDone != null) onDone.run();
            return;
        }
        int mask = Settings.browserClearOnExitMask(appCtx);
        clearBrowserData(mask, false, onDone);
    }

    // === Tab Management ===

    public List<BrowserTab> tabs() {
        return tabs;
    }

    public int activeIndex() {
        return activeIndex;
    }

    public BrowserTab activeTab() {
        if (activeIndex >= 0 && activeIndex < tabs.size()) {
            return tabs.get(activeIndex);
        }
        return null;
    }

    public List<BlockedPopup> globalBlockedLog() {
        return new ArrayList<>(globalBlockedLog);
    }

    public BrowserTab createTab(String initialUrl, boolean privateMode, boolean select) {
        return createTab(initialUrl, privateMode, select, true);
    }

    public BrowserTab createTab(String initialUrl, boolean privateMode, boolean select, boolean openSessionNow) {
        if (!initialized || runtime == null) {
            ensureInitialized();
        }
        boolean desktop = Settings.browserDesktopDefault(appCtx);
        boolean tpEnabled = !"Mati".equals(Settings.browserEtpMode(appCtx));

        GeckoSessionSettings.Builder sb = new GeckoSessionSettings.Builder()
                .usePrivateMode(privateMode)
                .useTrackingProtection(tpEnabled)
                .allowJavascript(Settings.browserJavascript(appCtx))
                .userAgentMode(desktop
                        ? GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                        : GeckoSessionSettings.USER_AGENT_MODE_MOBILE)
                .viewportMode(desktop
                        ? GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
                        : GeckoSessionSettings.VIEWPORT_MODE_MOBILE)
                .suspendMediaWhenInactive(true);

        String customUa = Settings.customUserAgent(appCtx);
        if (!customUa.isEmpty()) {
            sb.userAgentOverride(customUa);
        } else if (!desktop) {
            // Stable Firefox Mobile UA prevents Google Accounts mobile SPA blank-screen bug
            sb.userAgentOverride(MOBILE_COMPAT_UA);
        }

        GeckoSession session = new GeckoSession(sb.build());
        BrowserTab tab = new BrowserTab(session, privateMode, desktop);
        BrowserTab prevActive = activeTab();
        if (prevActive != null) {
            tab.parentTabId = prevActive.id;
        }
        attachDelegates(tab);
        if (openSessionNow && runtime != null) {
            session.open(runtime);
        }

        int insertIdx;
        if ("Di sebelah tab aktif".equals(Settings.browserNewTabPos(appCtx))
                && activeIndex >= 0 && activeIndex < tabs.size()) {
            insertIdx = activeIndex + 1;
            tabs.add(insertIdx, tab);
        } else {
            insertIdx = tabs.size();
            tabs.add(tab);
        }

        if (select || activeIndex < 0) {
            selectTab(insertIdx);
        } else {
            session.setActive(false);
            session.setPriorityHint(GeckoSession.PRIORITY_DEFAULT);
        }

        if (openSessionNow && initialUrl != null && !initialUrl.trim().isEmpty()) {
            loadUrlInTab(tab, initialUrl);
        }
        notifyStateChanged();
        return tab;
    }

    private int indexOfTabId(String id) {
        if (id == null || id.isEmpty()) return -1;
        for (int i = 0; i < tabs.size(); i++) {
            if (id.equals(tabs.get(i).id)) return i;
        }
        return -1;
    }

    public int findPreviousTabIndex(BrowserTab cur) {
        if (cur == null || tabs.size() <= 1) return -1;
        int parentIdx = indexOfTabId(cur.parentTabId);
        if (parentIdx >= 0 && tabs.get(parentIdx) != cur) {
            return parentIdx;
        }
        for (int i = tabHistory.size() - 1; i >= 0; i--) {
            int idx = indexOfTabId(tabHistory.get(i));
            if (idx >= 0 && tabs.get(idx) != cur) {
                return idx;
            }
        }
        int curIdx = tabs.indexOf(cur);
        if (curIdx > 0) return curIdx - 1;
        if (curIdx == 0 && tabs.size() > 1) return 1;
        return -1;
    }

    public boolean switchToPreviousTab() {
        BrowserTab cur = activeTab();
        int prevIdx = findPreviousTabIndex(cur);
        if (prevIdx < 0) return false;
        tabs.get(prevIdx).showingHomeOverlay = false;
        selectTab(prevIdx);
        return true;
    }

    public void selectTab(int index) {
        if (index < 0 || index >= tabs.size()) return;
        BrowserTab prev = activeTab();
        BrowserTab next = tabs.get(index);
        if (prev != null && prev != next) {
            tabHistory.remove(prev.id);
            tabHistory.add(prev.id);
            while (tabHistory.size() > 30) {
                tabHistory.remove(0);
            }
        }
        for (int i = 0; i < tabs.size(); i++) {
            boolean active = (i == index);
            GeckoSession s = tabs.get(i).session;
            s.setActive(active);
            s.setPriorityHint(active ? GeckoSession.PRIORITY_HIGH : GeckoSession.PRIORITY_DEFAULT);
            if (runtime != null && s.isOpen()) {
                runtime.getWebExtensionController().setTabActive(s, active);
            }
        }
        activeIndex = index;
        notifyStateChanged();
    }

    public boolean closeTab(int index) {
        if (index < 0 || index >= tabs.size()) return false;
        if (tabs.size() == 1 && Settings.browserKeepLastTab(appCtx) && !tabs.get(0).isHomePage()) {
            return false;
        }
        BrowserTab curActive = activeTab();
        boolean closingActive = (index == activeIndex);
        BrowserTab removed = tabs.get(index);
        int preferredReturnIdx = closingActive ? findPreviousTabIndex(removed) : -1;
        String preferredReturnId = preferredReturnIdx >= 0 ? tabs.get(preferredReturnIdx).id : null;

        tabs.remove(index);
        tabHistory.remove(removed.id);
        try {
            removed.session.close();
        } catch (Exception ignored) {
        }
        if (tabs.isEmpty()) {
            activeIndex = -1;
            createTab(null, false, true);
            return true;
        }
        int nextIdx;
        if (closingActive) {
            if ("Tab sebelumnya".equals(Settings.browserCloseTabReturn(appCtx)) && preferredReturnId != null) {
                int ret = indexOfTabId(preferredReturnId);
                nextIdx = ret >= 0 ? ret : Math.min(index, tabs.size() - 1);
            } else {
                nextIdx = Math.min(index, tabs.size() - 1);
            }
        } else {
            nextIdx = curActive != null ? tabs.indexOf(curActive) : Math.min(activeIndex, tabs.size() - 1);
            if (nextIdx < 0) nextIdx = Math.min(activeIndex, tabs.size() - 1);
        }
        activeIndex = -1; // avoid pushing closed tab onto history
        selectTab(nextIdx);
        return true;
    }

    public void closeAllTabs() {
        for (BrowserTab t : tabs) {
            try {
                t.session.close();
            } catch (Exception ignored) {
            }
        }
        tabs.clear();
        tabHistory.clear();
        activeIndex = -1;
        createTab(null, false, true);
    }

    public void loadUrlInActiveTab(String input) {
        ensureInitialized();
        BrowserTab tab = activeTab();
        if (tab == null) {
            tab = createTab(null, false, true);
        }
        loadUrlInTab(tab, input);
    }

    public void loadUrlInTab(BrowserTab tab, String input) {
        if (tab == null || input == null || input.trim().isEmpty()) return;
        String url = normalizeUserInput(input);
        allowUrlTemporarily(url);
        tab.url = url;
        tab.showingHomeOverlay = false;
        tab.homeOpenedManually = false;
        tab.mediaFloatHidden = false;
        tab.scrollY = 0;
        tab.sniffedMedia.clear();
        tab.sniffedImages.clear();
        tab.pendingExternalUri = "";
        tab.pendingExternalAppLabel = "";
        tab.detectedExternalApps = Collections.emptyList();
        tab.detectedExternalAppsUrl = "";
        tab.session.loadUri(url);
        scheduleExternalAppDetection(tab, url, false);
        notifyStateChanged();
    }

    private static String canonicalAppHost(String url) {
        if (url == null || url.isEmpty()) return "";
        String host = BrowserStore.normalizeHost(url);
        if (host.isEmpty()) return "";
        String low = host.toLowerCase(Locale.US);
        if (low.startsWith("www.") && low.length() > 6) low = low.substring(4);
        else if (low.startsWith("m.") && low.length() > 4) low = low.substring(2);
        else if (low.startsWith("mobile.") && low.length() > 9) low = low.substring(7);
        if ("youtu.be".equals(low)) return "youtube.com";
        if ("x.com".equals(low)) return "twitter.com";
        if ("shp.ee".equals(low) || "id.shp.ee".equals(low) || "s.shopee.co.id".equals(low)) return "shopee.co.id";
        if ("vt.tiktok.com".equals(low) || "vm.tiktok.com".equals(low)) return "tiktok.com";
        if ("wa.me".equals(low)) return "whatsapp.com";
        if ("t.me".equals(low) || "telegram.me".equals(low)) return "telegram.org";
        return low;
    }

    public void scheduleExternalAppDetection(final BrowserTab tab, final String targetUrl, final boolean forceBanner) {
        if (tab == null) return;
        final String url = (targetUrl != null && !targetUrl.isEmpty()) ? targetUrl : tab.url;
        final String pending = tab.pendingExternalUri != null ? tab.pendingExternalUri : "";
        final boolean hasHttp = url != null && (url.startsWith("http://") || url.startsWith("https://"));

        if (!hasHttp && pending.isEmpty()) {
            tab.detectedExternalApps = Collections.emptyList();
            tab.detectedExternalAppsUrl = "";
            tab.lastExternalBannerHost = "";
            return;
        }

        final String hostKey = canonicalAppHost(url);
        if (!forceBanner && hasHttp && url.equals(tab.detectedExternalAppsUrl) && !tab.detectedExternalApps.isEmpty()) {
            // Already resolved for this exact URL; only trigger banner if host hasn't been prompted yet
            if (tab == activeTab() && !tab.isShowingHome() && !tab.isFullscreen
                    && "Tanyakan".equals(Settings.browserExternalAppMode(appCtx))
                    && !hostKey.isEmpty() && !hostKey.equals(tab.lastExternalBannerHost)) {
                tab.lastExternalBannerHost = hostKey;
                final List<ExternalAppHelper.AppTarget> cached = tab.detectedExternalApps;
                main.post(() -> {
                    for (Listener l : listeners) {
                        l.onExternalAppDetected(cached, url, false);
                    }
                });
            }
            return;
        }

        extAppExec.execute(() -> {
            final List<ExternalAppHelper.AppTarget> apps =
                    ExternalAppHelper.findAppsForUrl(appCtx, hasHttp ? url : "", pending);
            main.post(() -> {
                // Ignore stale results only if tab moved to a completely different site
                String currentUrl = tab.url != null ? tab.url : "";
                String curHost = canonicalAppHost(currentUrl);
                boolean stillRelevant = (!hasHttp && pending.equals(tab.pendingExternalUri))
                        || url.equals(currentUrl)
                        || (!hostKey.isEmpty() && hostKey.equals(curHost));
                if (!stillRelevant) return;

                tab.detectedExternalApps = apps;
                tab.detectedExternalAppsUrl = currentUrl;
                notifyStateChanged();

                if (!apps.isEmpty() && tab == activeTab() && !tab.isShowingHome() && !tab.isFullscreen
                        && "Tanyakan".equals(Settings.browserExternalAppMode(appCtx))) {
                    boolean shouldPrompt = forceBanner
                            || (!hostKey.isEmpty() && !hostKey.equals(tab.lastExternalBannerHost));
                    if (shouldPrompt) {
                        if (!hostKey.isEmpty()) {
                            tab.lastExternalBannerHost = hostKey;
                        }
                        for (Listener l : listeners) {
                            l.onExternalAppDetected(apps, currentUrl, forceBanner);
                        }
                    }
                }
            });
        });
    }

    public void toggleDesktopMode(BrowserTab tab) {
        if (tab == null) return;
        tab.desktopMode = !tab.desktopMode;
        tab.session.getSettings().setUserAgentMode(tab.desktopMode
                ? GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                : GeckoSessionSettings.USER_AGENT_MODE_MOBILE);
        tab.session.getSettings().setViewportMode(tab.desktopMode
                ? GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
                : GeckoSessionSettings.VIEWPORT_MODE_MOBILE);
        String customUa = Settings.customUserAgent(appCtx);
        if (!customUa.isEmpty()) {
            tab.session.getSettings().setUserAgentOverride(customUa);
        } else {
            tab.session.getSettings().setUserAgentOverride(tab.desktopMode ? null : MOBILE_COMPAT_UA);
        }
        if (!tab.isHomePage()) {
            tab.session.reload();
        }
        notifyStateChanged();
    }

    public String normalizeUserInput(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) return "";
        if (s.startsWith("http://") || s.startsWith("https://")
                || s.startsWith("about:") || s.startsWith("moz-extension:")
                || s.startsWith("file://") || s.startsWith("data:")) {
            return s;
        }
        if (!s.contains(" ") && (s.contains(".") || s.startsWith("localhost"))) {
            return "https://" + s;
        }
        return Settings.buildSearchUrl(appCtx, s);
    }

    // === Popup Allow-Once & Blocking Intelligence ===

    public void allowUrlTemporarily(String url) {
        if (url == null || url.isEmpty()) return;
        long exp = System.currentTimeMillis() + 10_000L;
        allowedOnce.put(url, exp);
        String host = BrowserStore.normalizeHost(url);
        if (!host.isEmpty()) {
            allowedOnce.put("host:" + host, exp);
        }
    }

    private boolean isTemporarilyAllowed(String url) {
        if (url == null || url.isEmpty()) return false;
        long now = System.currentTimeMillis();
        Long exp = allowedOnce.get(url);
        if (exp != null) {
            if (exp >= now) return true;
            allowedOnce.remove(url);
        }
        String host = BrowserStore.normalizeHost(url);
        if (!host.isEmpty()) {
            Long hExp = allowedOnce.get("host:" + host);
            if (hExp != null) {
                if (hExp >= now) return true;
                allowedOnce.remove("host:" + host);
            }
        }
        return false;
    }

    private boolean isInternalScheme(String uri) {
        if (uri == null || uri.isEmpty()) return true;
        String lower = uri.toLowerCase(Locale.US);
        return lower.startsWith("about:")
                || lower.startsWith("moz-extension:")
                || lower.startsWith("data:")
                || lower.startsWith("javascript:")
                || lower.startsWith("blob:")
                || lower.startsWith("resource:");
    }

    private void recordAndNotifyPopupBlocked(BrowserTab tab, String blockedUrl, String sourceUrl) {
        if (blockedUrl == null || blockedUrl.trim().isEmpty() || isInternalScheme(blockedUrl)) return;
        long now = System.currentTimeMillis();
        // Debounce duplicate fire from onLoadRequest + onNewSession + content.js for same URL
        if (blockedUrl.equals(lastBannerUrl) && (now - lastBannerAt) < 1200L) {
            return;
        }
        lastBannerUrl = blockedUrl;
        lastBannerAt = now;

        BlockedPopup popup = new BlockedPopup(blockedUrl, sourceUrl, now);
        if (tab != null) {
            tab.blockedPopups.add(0, popup);
            while (tab.blockedPopups.size() > 30) {
                tab.blockedPopups.remove(tab.blockedPopups.size() - 1);
            }
        }
        globalBlockedLog.add(0, popup);
        while (globalBlockedLog.size() > 60) {
            globalBlockedLog.remove(globalBlockedLog.size() - 1);
        }
        for (Listener l : listeners) {
            l.onPopupBlocked(popup);
        }
        notifyStateChanged();
    }

    private BrowserTab findTabBySession(GeckoSession session) {
        for (BrowserTab t : tabs) {
            if (t.session == session) return t;
        }
        return null;
    }

    private BrowserTab resolveTabForPageUrl(String pageUrl) {
        BrowserTab cur = activeTab();
        if (pageUrl != null && !pageUrl.isEmpty()) {
            String targetHost = BrowserStore.normalizeHost(pageUrl);
            if (cur != null && !cur.isHomePage()) {
                if (stripHash(cur.url).equals(stripHash(pageUrl)) || targetHost.equals(BrowserStore.normalizeHost(cur.url))) {
                    return cur;
                }
            }
            for (BrowserTab t : tabs) {
                if (!t.isHomePage() && stripHash(t.url).equals(stripHash(pageUrl))) {
                    return t;
                }
            }
        }
        return cur;
    }

    private void notifyStateChanged() {
        for (Listener l : listeners) {
            l.onBrowserStateChanged();
        }
    }

    private void notifyMediaScanUpdated() {
        for (Listener l : listeners) {
            l.onMediaScanUpdated();
        }
    }

    private static String stripHash(String u) {
        if (u == null) return "";
        int idx = u.indexOf('#');
        return idx >= 0 ? u.substring(0, idx) : u;
    }

    // === GeckoSession Delegates ===

    private void attachDelegates(final BrowserTab tab) {
        GeckoSession session = tab.session;

        session.setNavigationDelegate(new GeckoSession.NavigationDelegate() {
            @Override
            public void onLocationChange(GeckoSession s, String url,
                                         List<GeckoSession.PermissionDelegate.ContentPermission> perms,
                                         Boolean hasUserGesture) {
                if (url == null) return;
                String oldBase = stripHash(tab.url);
                String newBase = stripHash(url);
                String oldHost = BrowserStore.normalizeHost(tab.url);
                String newHost = BrowserStore.normalizeHost(url);
                String oldCanon = canonicalAppHost(tab.url);
                String newCanon = canonicalAppHost(url);
                if (!oldHost.equals(newHost)) {
                    tab.sniffedMedia.clear();
                    tab.sniffedImages.clear();
                    tab.ublockBadge = "";
                    tab.mediaFloatHidden = false;
                    tab.lastVideoTimeMs = 0L;
                    tab.lastVideoWidth = 0;
                    tab.lastVideoHeight = 0;
                    tab.pendingExternalUri = "";
                    tab.pendingExternalAppLabel = "";
                    if (!oldCanon.equals(newCanon)) {
                        tab.detectedExternalApps = Collections.emptyList();
                        tab.detectedExternalAppsUrl = "";
                        tab.lastExternalBannerHost = "";
                    }
                } else if (!oldBase.equals(newBase)) {
                    tab.sniffedMedia.clear();
                    tab.sniffedImages.clear();
                    tab.mediaFloatHidden = false;
                    tab.lastVideoTimeMs = 0L;
                    tab.lastVideoWidth = 0;
                    tab.lastVideoHeight = 0;
                    tab.pendingExternalUri = "";
                    tab.pendingExternalAppLabel = "";
                }
                tab.url = "about:blank".equals(url) ? "" : url;
                if (!tab.url.isEmpty()) {
                    tab.showingHomeOverlay = false;
                    if (tab.url.startsWith("http")) {
                        scheduleExternalAppDetection(tab, tab.url, false);
                    }
                    if (!oldBase.equals(newBase) && tab.url.startsWith("http") && Settings.browserMediaSniffer(appCtx)) {
                        String ytId = YoutubeStreamExtractor.extractVideoId(tab.url);
                        if (ytId != null) {
                            handleYoutubeTabVideo(tab, ytId, tab.title, false);
                        }
                        main.postDelayed(() -> requestMediaScan(false), 1100L);
                    }
                } else {
                    tab.detectedExternalApps = Collections.emptyList();
                    tab.detectedExternalAppsUrl = "";
                    tab.lastExternalBannerHost = "";
                }
                tab.scrollY = 0;
                boolean tpEnabled = !"Mati".equals(Settings.browserEtpMode(appCtx));
                boolean isAuth = BrowserStore.isAuthHost(tab.url);
                s.getSettings().setUseTrackingProtection(tpEnabled && !isAuth);
                if (!tab.isPrivate && Settings.browserSaveHistory(appCtx) && tab.url.startsWith("http")) {
                    BrowserStore.get(appCtx).addHistory(tab.title, tab.url);
                }
                notifyStateChanged();
            }

            @Override
            public void onCanGoBack(GeckoSession s, boolean canGoBack) {
                tab.canGoBack = canGoBack;
                notifyStateChanged();
            }

            @Override
            public void onCanGoForward(GeckoSession s, boolean canGoForward) {
                tab.canGoForward = canGoForward;
                notifyStateChanged();
            }

            @Override
            public GeckoResult<AllowOrDeny> onLoadRequest(GeckoSession s, LoadRequest req) {
                if (req == null || req.uri == null) return GeckoResult.allow();
                String uri = req.uri;

                // Handle non-http external app intents (intent://, shopeeid://, vnd.youtube://, tel:, mailto:, market:)
                // NEVER hijack browsing into external apps without user consent!
                if (!uri.startsWith("http://") && !uri.startsWith("https://") && !isInternalScheme(uri)) {
                    final ExternalAppHelper.ParsedExternalIntent parsed =
                            ExternalAppHelper.parseExternalScheme(appCtx, uri);
                    final String fallbackUrl = parsed.browserFallbackUrl;

                    // Google mobile login often triggers intent:// with a web fallback;
                    // prefer loading the web fallback in-browser when on auth hosts
                    if (!fallbackUrl.isEmpty()
                            && (BrowserStore.isAuthHost(tab.url) || BrowserStore.isAuthHost(fallbackUrl))) {
                        allowUrlTemporarily(fallbackUrl);
                        main.post(() -> s.loadUri(fallbackUrl));
                        return GeckoResult.deny();
                    }

                    if (parsed.canLaunch && parsed.launchIntent != null) {
                        tab.pendingExternalUri = uri;
                        tab.pendingExternalAppLabel = parsed.appLabel;

                        String extMode = Settings.browserExternalAppMode(appCtx);
                        if ("Otomatis skema khusus".equals(extMode)) {
                            boolean launched = ExternalAppHelper.launchIntent(appCtx, parsed.launchIntent);
                            if (!launched && !fallbackUrl.isEmpty()) {
                                allowUrlTemporarily(fallbackUrl);
                                main.post(() -> s.loadUri(fallbackUrl));
                            }
                            return GeckoResult.deny();
                        }

                        // If current tab is still blank and site gave a web fallback, load web fallback cleanly
                        if (tab.isHomePage() && !fallbackUrl.isEmpty()
                                && !BrowserStore.isKnownAdRedirectHost(BrowserStore.normalizeHost(fallbackUrl))) {
                            allowUrlTemporarily(fallbackUrl);
                            main.post(() -> s.loadUri(fallbackUrl));
                        }

                        main.post(() -> {
                            List<ExternalAppHelper.AppTarget> parsedTargets = ExternalAppHelper.fromParsedIntent(parsed);
                            if (!parsedTargets.isEmpty()) {
                                tab.detectedExternalApps = parsedTargets;
                                tab.detectedExternalAppsUrl = tab.url != null ? tab.url : "";
                            }
                            notifyStateChanged();
                            if ("Tanyakan".equals(extMode) && !parsedTargets.isEmpty()) {
                                long now = System.currentTimeMillis();
                                if (!uri.equals(lastExtPromptUri) || (now - lastExtPromptAt) > 2800L) {
                                    lastExtPromptUri = uri;
                                    lastExtPromptAt = now;
                                    for (Listener l : listeners) {
                                        l.onExternalAppDetected(parsedTargets, uri, true);
                                    }
                                }
                            }
                        });
                        return GeckoResult.deny();
                    }

                    // External app is not installed -> silently fall back to web URL if provided
                    if (!fallbackUrl.isEmpty()
                            && !BrowserStore.isKnownAdRedirectHost(BrowserStore.normalizeHost(fallbackUrl))) {
                        allowUrlTemporarily(fallbackUrl);
                        main.post(() -> s.loadUri(fallbackUrl));
                    }
                    return GeckoResult.deny();
                }

                if (isInternalScheme(uri) || isTemporarilyAllowed(uri)) {
                    return GeckoResult.allow();
                }

                String sourceUrl = (req.triggerUri != null && !req.triggerUri.isEmpty())
                        ? req.triggerUri
                        : tab.url;
                // Never interfere with Google Accounts / OAuth sign-in redirects or popups
                if (BrowserStore.isAuthHost(uri) || BrowserStore.isAuthHost(sourceUrl)) {
                    return GeckoResult.allow();
                }

                BrowserStore bStore = BrowserStore.get(appCtx);
                boolean whitelisted = bStore.isPopupWhitelisted(sourceUrl) || bStore.isPopupWhitelisted(uri);

                if (!whitelisted) {
                    // 1. Popup / new-window attempt (target="_blank" or scripted window open)
                    if (req.target == TARGET_WINDOW_NEW && Settings.browserBlockPopups(appCtx)) {
                        main.post(() -> recordAndNotifyPopupBlocked(tab, uri, sourceUrl));
                        return GeckoResult.deny();
                    }

                    // 2. Known ad-redirect / pop-under / shortener hijack triggered on link click
                    if (Settings.browserBlockAdRedirects(appCtx) && !req.isDirectNavigation) {
                        String targetHost = BrowserStore.normalizeHost(uri);
                        String currentHost = BrowserStore.normalizeHost(sourceUrl);
                        if (!targetHost.isEmpty()
                                && !targetHost.equals(currentHost)
                                && BrowserStore.isKnownAdRedirectHost(targetHost)) {
                            main.post(() -> recordAndNotifyPopupBlocked(tab, uri, sourceUrl));
                            return GeckoResult.deny();
                        }
                    }
                }
                if (uri.startsWith("http://") || uri.startsWith("https://")) {
                    tab.lastLoadRequestUri = uri;
                }
                return GeckoResult.allow();
            }

            @Override
            public GeckoResult<GeckoSession> onNewSession(GeckoSession s, String uri) {
                if (uri != null && !isInternalScheme(uri) && !isTemporarilyAllowed(uri)
                        && !BrowserStore.isAuthHost(uri) && !BrowserStore.isAuthHost(tab.url)
                        && Settings.browserBlockPopups(appCtx)) {
                    BrowserStore bStore = BrowserStore.get(appCtx);
                    if (!bStore.isPopupWhitelisted(tab.url) && !bStore.isPopupWhitelisted(uri)) {
                        main.post(() -> recordAndNotifyPopupBlocked(tab, uri, tab.url));
                        return GeckoResult.fromValue(null);
                    }
                }
                // GeckoView requires returning an UNOPENED GeckoSession from onNewSession!
                BrowserTab newTab = createTab(null, tab.isPrivate, true, false);
                if (uri != null) {
                    allowUrlTemporarily(uri);
                    newTab.url = uri;
                }
                return GeckoResult.fromValue(newTab.session);
            }
        });

        session.setProgressDelegate(new GeckoSession.ProgressDelegate() {
            @Override
            public void onPageStart(GeckoSession s, String url) {
                tab.loading = true;
                tab.progress = 8;
                if (url != null && !"about:blank".equals(url)) {
                    tab.url = url;
                    tab.showingHomeOverlay = false;
                    if (url.startsWith("http")) {
                        scheduleExternalAppDetection(tab, url, false);
                    }
                }
                tab.scrollY = 0;
                notifyStateChanged();
            }

            @Override
            public void onPageStop(GeckoSession s, boolean success) {
                tab.loading = false;
                tab.progress = 100;
                if (success && !tab.isPrivate && Settings.browserSaveHistory(appCtx)
                        && tab.url != null && tab.url.startsWith("http")) {
                    BrowserStore.get(appCtx).addHistory(tab.title, tab.url);
                }
                notifyStateChanged();
            }

            @Override
            public void onProgressChange(GeckoSession s, int progress) {
                tab.progress = progress;
                tab.loading = progress > 0 && progress < 100;
                if (tab == activeTab()) {
                    for (Listener l : listeners) {
                        l.onProgressChanged(progress, tab.loading);
                    }
                }
            }

            @Override
            public void onSecurityChange(GeckoSession s, SecurityInformation securityInfo) {
                tab.isSecure = securityInfo != null && securityInfo.isSecure;
                notifyStateChanged();
            }
        });

        session.setContentDelegate(new GeckoSession.ContentDelegate() {
            @Override
            public void onTitleChange(GeckoSession s, String title) {
                if (title != null && !title.trim().isEmpty()) {
                    tab.title = title.trim();
                    if (!tab.isPrivate && Settings.browserSaveHistory(appCtx)
                            && tab.url != null && tab.url.startsWith("http")) {
                        BrowserStore.get(appCtx).addHistory(tab.title, tab.url);
                    }
                    notifyStateChanged();
                }
            }

            @Override
            public void onCloseRequest(GeckoSession s) {
                int idx = tabs.indexOf(tab);
                if (idx >= 0) closeTab(idx);
            }

            @Override
            public void onFullScreen(GeckoSession s, boolean fullScreen) {
                tab.isFullscreen = fullScreen;
                if (fullScreen) {
                    main.postDelayed(() -> {
                        if (!tab.isFullscreen || webOrientationLocked) return;
                        Activity act = activityRef.get();
                        if (act == null) return;
                        boolean isShorts = tab.url != null && tab.url.toLowerCase(Locale.US).contains("/shorts/");
                        boolean isVertical = tab.lastVideoHeight > tab.lastVideoWidth && tab.lastVideoWidth > 0;
                        boolean shouldLandscape = !isShorts && !isVertical
                                && ((tab.lastVideoWidth > tab.lastVideoHeight)
                                || isYoutubePageUrl(tab.url)
                                || !tab.sniffedMedia.isEmpty());
                        if (shouldLandscape) {
                            act.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                        }
                    }, 180L);
                } else {
                    webOrientationLocked = false;
                    Activity act = activityRef.get();
                    if (act != null) {
                        act.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
                    }
                }
                for (Listener l : listeners) {
                    l.onFullscreenChanged(fullScreen);
                }
                notifyStateChanged();
            }

            @Override
            public void onContextMenu(GeckoSession s, int screenX, int screenY, ContextElement element) {
                if (element == null) return;
                if ((element.linkUri == null || element.linkUri.isEmpty())
                        && (element.srcUri == null || element.srcUri.isEmpty())) {
                    return;
                }
                for (Listener l : listeners) {
                    l.onContextMenuRequested(element);
                }
            }

            @Override
            public void onExternalResponse(GeckoSession s, WebResponse response) {
                if (response == null || response.uri == null) return;
                final String url = response.uri;
                final InputStream body = response.body;
                if (body != null) {
                    new Thread(() -> {
                        try {
                            body.close();
                        } catch (Exception ignored) {
                        }
                    }, "vzdm-close-resp").start();
                }

                if (!Settings.browserInterceptDownloads(appCtx)) {
                    try {
                        Intent viewIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                        viewIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        appCtx.startActivity(viewIntent);
                    } catch (Exception ignored) {
                    }
                    return;
                }

                String disposition = null;
                String mime = null;
                if (response.headers != null) {
                    for (Map.Entry<String, String> e : response.headers.entrySet()) {
                        if (e.getKey() == null) continue;
                        if ("content-disposition".equalsIgnoreCase(e.getKey())) {
                            disposition = e.getValue();
                        } else if ("content-type".equalsIgnoreCase(e.getKey())) {
                            mime = e.getValue();
                        }
                    }
                }
                String fn = HttpCore.fileNameFromContentDisposition(disposition);
                if (fn == null || fn.isEmpty()) fn = HttpCore.fileNameFromUrl(url);
                final String suggestedName = fn != null ? HttpCore.ensureExtension(fn, mime) : null;

                final Map<String, String> dlHeaders = new LinkedHashMap<>();
                if (tab.url != null && tab.url.startsWith("http")) {
                    dlHeaders.put("Referer", tab.url);
                }
                dlHeaders.put("User-Agent", userAgentForTab(tab));
                if (tab.lastLoadRequestUri != null && !tab.lastLoadRequestUri.isEmpty()
                        && tab.lastLoadRequestUri.startsWith("http")
                        && !tab.lastLoadRequestUri.equals(url)
                        && !tab.lastLoadRequestUri.equals(tab.url)) {
                    dlHeaders.put(HttpCore.HDR_ORIGIN_TRIGGER_URL, tab.lastLoadRequestUri);
                }

                fetchCookiesForUrl(url, tab.url, tab.isPrivate, cookieHeader -> {
                    if (cookieHeader != null && !cookieHeader.isEmpty()) {
                        dlHeaders.put("Cookie", cookieHeader);
                    }
                    for (Listener l : listeners) {
                        l.onDownloadRequested(url, suggestedName, dlHeaders);
                    }
                });
            }

            @Override
            public void onCrash(GeckoSession s) {
                if (runtime != null && !s.isOpen()) {
                    s.open(runtime);
                }
                if (!tab.isHomePage()) {
                    s.loadUri(tab.url);
                }
            }
        });

        session.setScrollDelegate(new GeckoSession.ScrollDelegate() {
            @Override
            public void onScrollChanged(GeckoSession s, int scrollX, int scrollY) {
                tab.scrollY = Math.max(0, scrollY);
            }
        });

        session.setPermissionDelegate(new GeckoSession.PermissionDelegate() {
            @Override
            public GeckoResult<Integer> onContentPermissionRequest(GeckoSession s, ContentPermission perm) {
                if (perm == null) return GeckoResult.fromValue(ContentPermission.VALUE_DENY);
                if (perm.permission == PERMISSION_AUTOPLAY_AUDIBLE
                        || perm.permission == PERMISSION_AUTOPLAY_INAUDIBLE) {
                    return GeckoResult.fromValue(Settings.browserAutoPlayMedia(appCtx)
                            ? ContentPermission.VALUE_ALLOW
                            : ContentPermission.VALUE_DENY);
                }
                if (perm.permission == PERMISSION_PERSISTENT_STORAGE
                        || perm.permission == PERMISSION_STORAGE_ACCESS
                        || perm.permission == PERMISSION_MEDIA_KEY_SYSTEM_ACCESS) {
                    return GeckoResult.fromValue(ContentPermission.VALUE_ALLOW);
                }
                return GeckoResult.fromValue(ContentPermission.VALUE_DENY);
            }
        });

        session.setPromptDelegate(new GeckoSession.PromptDelegate() {
            @Override
            public GeckoResult<PromptResponse> onPopupPrompt(GeckoSession s, PopupPrompt prompt) {
                if (prompt != null && prompt.targetUri != null && Settings.browserBlockPopups(appCtx)
                        && !BrowserStore.isAuthHost(prompt.targetUri)
                        && !BrowserStore.isAuthHost(tab.url)) {
                    BrowserStore bStore = BrowserStore.get(appCtx);
                    if (!isTemporarilyAllowed(prompt.targetUri)
                            && !bStore.isPopupWhitelisted(tab.url)
                            && !bStore.isPopupWhitelisted(prompt.targetUri)) {
                        main.post(() -> recordAndNotifyPopupBlocked(tab, prompt.targetUri, tab.url));
                        return GeckoResult.fromValue(prompt.confirm(AllowOrDeny.DENY));
                    }
                }
                return prompt != null
                        ? GeckoResult.fromValue(prompt.confirm(AllowOrDeny.ALLOW))
                        : GeckoResult.fromValue(null);
            }

            @Override
            public GeckoResult<PromptResponse> onRedirectPrompt(GeckoSession s, RedirectPrompt prompt) {
                if (prompt != null && prompt.targetUri != null && Settings.browserBlockAdRedirects(appCtx)
                        && !BrowserStore.isAuthHost(prompt.targetUri)
                        && !BrowserStore.isAuthHost(tab.url)) {
                    BrowserStore bStore = BrowserStore.get(appCtx);
                    if (!isTemporarilyAllowed(prompt.targetUri)
                            && !bStore.isPopupWhitelisted(tab.url)
                            && !bStore.isPopupWhitelisted(prompt.targetUri)) {
                        main.post(() -> recordAndNotifyPopupBlocked(tab, prompt.targetUri, tab.url));
                        return GeckoResult.fromValue(prompt.confirm(AllowOrDeny.DENY));
                    }
                }
                return prompt != null
                        ? GeckoResult.fromValue(prompt.confirm(AllowOrDeny.ALLOW))
                        : GeckoResult.fromValue(null);
            }

            @Override
            public GeckoResult<PromptResponse> onAlertPrompt(GeckoSession s, AlertPrompt prompt) {
                Activity act = activityRef.get();
                if (act == null || act.isFinishing()) {
                    return GeckoResult.fromValue(prompt.dismiss());
                }
                GeckoResult<PromptResponse> res = new GeckoResult<>();
                LinearLayout sheet = AppDialog.sheet(act,
                        prompt.title != null && !prompt.title.isEmpty() ? prompt.title : "Pesan situs",
                        prompt.message);
                Button ok = AppDialog.primaryButton(act, "OK");
                sheet.addView(AppDialog.buttonRow(act, null, ok));
                Dialog dlg = AppDialog.show(act, sheet, false);
                dlg.setOnDismissListener(d -> {
                    if (!prompt.isComplete()) res.complete(prompt.dismiss());
                });
                ok.setOnClickListener(v -> {
                    res.complete(prompt.dismiss());
                    dlg.dismiss();
                });
                return res;
            }

            @Override
            public GeckoResult<PromptResponse> onButtonPrompt(GeckoSession s, ButtonPrompt prompt) {
                Activity act = activityRef.get();
                if (act == null || act.isFinishing()) {
                    return GeckoResult.fromValue(prompt.dismiss());
                }
                GeckoResult<PromptResponse> res = new GeckoResult<>();
                LinearLayout sheet = AppDialog.sheet(act,
                        prompt.title != null && !prompt.title.isEmpty() ? prompt.title : "Konfirmasi",
                        prompt.message);
                Button cancel = AppDialog.secondaryButton(act, "Batal");
                Button ok = AppDialog.primaryButton(act, "OK");
                sheet.addView(AppDialog.buttonRow(act, cancel, ok));
                Dialog dlg = AppDialog.show(act, sheet, false);
                dlg.setOnDismissListener(d -> {
                    if (!prompt.isComplete()) res.complete(prompt.dismiss());
                });
                cancel.setOnClickListener(v -> {
                    res.complete(prompt.confirm(ButtonPrompt.Type.NEGATIVE));
                    dlg.dismiss();
                });
                ok.setOnClickListener(v -> {
                    res.complete(prompt.confirm(ButtonPrompt.Type.POSITIVE));
                    dlg.dismiss();
                });
                return res;
            }

            @Override
            public GeckoResult<PromptResponse> onTextPrompt(GeckoSession s, TextPrompt prompt) {
                Activity act = activityRef.get();
                if (act == null || act.isFinishing()) {
                    return GeckoResult.fromValue(prompt.dismiss());
                }
                GeckoResult<PromptResponse> res = new GeckoResult<>();
                LinearLayout sheet = AppDialog.sheet(act,
                        prompt.title != null && !prompt.title.isEmpty() ? prompt.title : "Masukan",
                        prompt.message);
                EditText et = new EditText(act);
                et.setText(prompt.defaultValue != null ? prompt.defaultValue : "");
                et.setTextColor(Ui.text(act));
                et.setHintTextColor(Ui.muted(act));
                et.setBackground(Ui.rounded(Ui.cardAlt(act), Ui.smallRadius(act), act));
                et.setPadding(Ui.dp(act, 14), Ui.dp(act, 12), Ui.dp(act, 14), Ui.dp(act, 12));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.topMargin = Ui.dp(act, 12);
                sheet.addView(et, lp);

                Button cancel = AppDialog.secondaryButton(act, "Batal");
                Button ok = AppDialog.primaryButton(act, "OK");
                sheet.addView(AppDialog.buttonRow(act, cancel, ok));
                Dialog dlg = AppDialog.show(act, sheet, true);
                dlg.setOnDismissListener(d -> {
                    if (!prompt.isComplete()) res.complete(prompt.dismiss());
                });
                cancel.setOnClickListener(v -> {
                    res.complete(prompt.dismiss());
                    dlg.dismiss();
                });
                ok.setOnClickListener(v -> {
                    res.complete(prompt.confirm(et.getText().toString()));
                    dlg.dismiss();
                });
                return res;
            }

            @Override
            public GeckoResult<PromptResponse> onChoicePrompt(GeckoSession s, ChoicePrompt prompt) {
                Activity act = activityRef.get();
                if (act == null || act.isFinishing() || prompt.choices == null || prompt.choices.length == 0) {
                    return GeckoResult.fromValue(prompt.dismiss());
                }
                GeckoResult<PromptResponse> res = new GeckoResult<>();
                List<String> labels = new ArrayList<>();
                List<ChoicePrompt.Choice> selectable = new ArrayList<>();
                for (ChoicePrompt.Choice c : prompt.choices) {
                    if (c == null || c.separator) continue;
                    if (c.items != null && c.items.length > 0) {
                        for (ChoicePrompt.Choice sub : c.items) {
                            if (sub != null && !sub.separator) {
                                labels.add(sub.label != null ? sub.label : "");
                                selectable.add(sub);
                            }
                        }
                    } else {
                        labels.add(c.label != null ? c.label : "");
                        selectable.add(c);
                    }
                }
                if (selectable.isEmpty()) {
                    return GeckoResult.fromValue(prompt.dismiss());
                }
                LinearLayout sheet = AppDialog.sheet(act,
                        prompt.title != null && !prompt.title.isEmpty() ? prompt.title : "Pilih opsi",
                        prompt.message);
                LinearLayout listBox = new LinearLayout(act);
                listBox.setOrientation(LinearLayout.VERTICAL);
                listBox.setPadding(0, Ui.dp(act, 10), 0, 0);
                final Dialog[] dlgRef = new Dialog[1];
                for (int i = 0; i < selectable.size(); i++) {
                    final ChoicePrompt.Choice choice = selectable.get(i);
                    LinearLayout row = new LinearLayout(act);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                    row.setPadding(Ui.dp(act, 14), Ui.dp(act, 12), Ui.dp(act, 14), Ui.dp(act, 12));
                    row.setBackground(Ui.ripple(act, Ui.outlined(
                            choice.selected ? Ui.accentSoft(act) : Ui.cardAlt(act),
                            choice.selected ? Ui.accent(act) : Ui.border(act),
                            1, Ui.smallRadius(act), act)));
                    android.widget.TextView tv = Ui.text(act, labels.get(i), 14.0f,
                            choice.selected ? Ui.accent(act) : Ui.text(act), choice.selected);
                    row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rlp.bottomMargin = Ui.dp(act, 7);
                    row.setOnClickListener(v -> {
                        if (!prompt.isComplete()) res.complete(prompt.confirm(choice));
                        if (dlgRef[0] != null) dlgRef[0].dismiss();
                    });
                    listBox.addView(row, rlp);
                }
                sheet.addView(listBox);
                Button close = AppDialog.secondaryButton(act, "Tutup");
                sheet.addView(AppDialog.buttonRow(act, close, null));
                dlgRef[0] = AppDialog.show(act, sheet, true);
                dlgRef[0].setOnDismissListener(d -> {
                    if (!prompt.isComplete()) res.complete(prompt.dismiss());
                });
                close.setOnClickListener(v -> {
                    if (!prompt.isComplete()) res.complete(prompt.dismiss());
                    dlgRef[0].dismiss();
                });
                return res;
            }

            @Override
            public GeckoResult<PromptResponse> onAuthPrompt(GeckoSession s, AuthPrompt prompt) {
                Activity act = activityRef.get();
                if (act == null || act.isFinishing()) {
                    return GeckoResult.fromValue(prompt.dismiss());
                }
                GeckoResult<PromptResponse> res = new GeckoResult<>();
                LinearLayout sheet = AppDialog.sheet(act, "Autentikasi", prompt.message);
                EditText userEt = new EditText(act);
                userEt.setHint("Pengguna");
                userEt.setTextColor(Ui.text(act));
                userEt.setHintTextColor(Ui.muted(act));
                userEt.setBackground(Ui.rounded(Ui.cardAlt(act), Ui.smallRadius(act), act));
                userEt.setPadding(Ui.dp(act, 14), Ui.dp(act, 11), Ui.dp(act, 14), Ui.dp(act, 11));
                LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                ulp.topMargin = Ui.dp(act, 12);
                sheet.addView(userEt, ulp);

                EditText passEt = new EditText(act);
                passEt.setHint("Kata sandi");
                passEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
                passEt.setTextColor(Ui.text(act));
                passEt.setHintTextColor(Ui.muted(act));
                passEt.setBackground(Ui.rounded(Ui.cardAlt(act), Ui.smallRadius(act), act));
                passEt.setPadding(Ui.dp(act, 14), Ui.dp(act, 11), Ui.dp(act, 14), Ui.dp(act, 11));
                LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                plp.topMargin = Ui.dp(act, 8);
                sheet.addView(passEt, plp);

                Button cancel = AppDialog.secondaryButton(act, "Batal");
                Button ok = AppDialog.primaryButton(act, "Masuk");
                sheet.addView(AppDialog.buttonRow(act, cancel, ok));
                Dialog dlg = AppDialog.show(act, sheet, true);
                dlg.setOnDismissListener(d -> {
                    if (!prompt.isComplete()) res.complete(prompt.dismiss());
                });
                cancel.setOnClickListener(v -> {
                    res.complete(prompt.dismiss());
                    dlg.dismiss();
                });
                ok.setOnClickListener(v -> {
                    res.complete(prompt.confirm(userEt.getText().toString(), passEt.getText().toString()));
                    dlg.dismiss();
                });
                return res;
            }

            @Override
            public GeckoResult<PromptResponse> onBeforeUnloadPrompt(GeckoSession s, BeforeUnloadPrompt prompt) {
                return GeckoResult.fromValue(prompt.confirm(AllowOrDeny.ALLOW));
            }

            @Override
            public GeckoResult<PromptResponse> onRepostConfirmPrompt(GeckoSession s, RepostConfirmPrompt prompt) {
                return GeckoResult.fromValue(prompt.confirm(AllowOrDeny.ALLOW));
            }
        });
    }
}
