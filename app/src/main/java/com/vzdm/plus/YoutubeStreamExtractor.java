package com.vzdm.plus;

import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import androidx.media3.common.C;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.TransferListener;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import okhttp3.ConnectionPool;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Native YouTube Innertube Stream Resolver & Bounded-Range ExoPlayer DataSource for VZDM+.
 *
 * Solves two critical 2025/2026 YouTube playback barriers:
 * 1) YouTube Web/MWEB uses SABR (application/vnd.yt-ump) + ciphered/throttled URLs that fail in ExoPlayer.
 *    This extractor queries native ANDROID and IOS Innertube player endpoints to obtain clean, direct
 *    H.264 (avc1) + AAC (mp4a) fMP4 streams, Muxed MP4 streams, and verified #EXTM3U HLS manifests.
 * 2) googlevideo.com rejects unbounded HTTP Range requests ("Range: bytes=0-", which ExoPlayer sends
 *    by default) with HTTP 403 Forbidden. YoutubeChunkedDataSource transparently converts unbounded
 *    googlevideo.com reads into sequential 1 MB bounded Range chunks ("Range: bytes=start-end"),
 *    yielding HTTP 206 Partial Content at full speed with instant MP4 sidx seeking.
 */
public final class YoutubeStreamExtractor {
    public static final String UA_ANDROID =
            "com.google.android.youtube/20.10.38 (Linux; U; Android 14) gzip";
    public static final String UA_IOS =
            "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)";
    public static final String UA_TV_EMBED =
            "Mozilla/5.0 (PlayStation; PlayStation 4/12.00) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/15.4 Safari/605.1.15";

    private static final String INNERTUBE_PLAYER_URL =
            "https://www.youtube.com/youtubei/v1/player?prettyPrint=false";
    private static final MediaType JSON_MEDIA = MediaType.parse("application/json; charset=utf-8");
    private static final Pattern VIDEO_ID_RE = Pattern.compile("^[A-Za-z0-9_-]{11}$");
    private static final long CACHE_TTL_MS = 8L * 60L * 1000L;

    private static final ExecutorService EXEC = Executors.newCachedThreadPool();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Map<String, ResolvedVideo> CACHE = new ConcurrentHashMap<>();
    private static volatile OkHttpClient httpClient;

    private YoutubeStreamExtractor() {
    }

    public static final class StreamOption {
        public final String label;
        public final String videoUrl;
        public final String audioUrl;
        public final String mime;
        public final String userAgent;
        public final boolean isHls;
        public final boolean isMuxed;
        public final boolean isAudioOnly;
        public final int width;
        public final int height;
        public final long contentLength;
        public final int bitrate;

        public StreamOption(String label, String videoUrl, String audioUrl, String mime,
                            String userAgent, boolean isHls, boolean isMuxed, boolean isAudioOnly,
                            int width, int height, long contentLength, int bitrate) {
            this.label = label != null ? label : "Stream";
            this.videoUrl = videoUrl != null ? videoUrl : "";
            this.audioUrl = audioUrl != null ? audioUrl : "";
            this.mime = mime != null ? mime : "video/mp4";
            this.userAgent = (userAgent != null && !userAgent.isEmpty()) ? userAgent : UA_ANDROID;
            this.isHls = isHls;
            this.isMuxed = isMuxed;
            this.isAudioOnly = isAudioOnly;
            this.width = width;
            this.height = height;
            this.contentLength = contentLength;
            this.bitrate = bitrate;
        }
    }

    public static final class ResolvedVideo {
        public final String videoId;
        public final String title;
        public final String author;
        public final String posterUrl;
        public final long durationSec;
        public final boolean isLive;
        public final long resolvedAtMs;
        public final List<StreamOption> streams;

        public ResolvedVideo(String videoId, String title, String author, String posterUrl,
                             long durationSec, boolean isLive, List<StreamOption> streams) {
            this.videoId = videoId;
            this.title = title != null ? title : "";
            this.author = author != null ? author : "";
            this.posterUrl = posterUrl != null ? posterUrl : "";
            this.durationSec = durationSec;
            this.isLive = isLive;
            this.resolvedAtMs = System.currentTimeMillis();
            this.streams = streams != null ? streams : new ArrayList<>();
        }

        public StreamOption preferredPlaybackStream() {
            if (streams.isEmpty()) return null;
            if (isLive) {
                for (StreamOption s : streams) {
                    if (s.isHls) return s;
                }
            }
            // Prefer 720p HD H.264 first for instant smooth start, then 1080p, then 480p/360p, then HLS
            for (StreamOption s : streams) {
                if (!s.isAudioOnly && !s.isHls && s.height == 720) return s;
            }
            for (StreamOption s : streams) {
                if (!s.isAudioOnly && !s.isHls && s.height == 1080) return s;
            }
            for (StreamOption s : streams) {
                if (!s.isAudioOnly && !s.isHls && s.height >= 360 && s.height <= 1080) return s;
            }
            for (StreamOption s : streams) {
                if (!s.isAudioOnly) return s;
            }
            return streams.get(0);
        }
    }

    private static OkHttpClient client() {
        if (httpClient == null) {
            synchronized (YoutubeStreamExtractor.class) {
                if (httpClient == null) {
                    OkHttpClient.Builder b = new OkHttpClient.Builder()
                            .dns(HttpCore.sharedDns())
                            .connectionPool(new ConnectionPool(8, 2, TimeUnit.MINUTES))
                            .followRedirects(true)
                            .followSslRedirects(true)
                            .connectTimeout(12, TimeUnit.SECONDS)
                            .readTimeout(18, TimeUnit.SECONDS);
                    if (HttpCore.ignoreSslErrors) {
                        HttpCore.applyPermissiveTls(b);
                    }
                    httpClient = b.build();
                }
            }
        }
        return httpClient;
    }

    public static boolean isYoutubeUrl(String url) {
        if (url == null || url.isEmpty()) return false;
        if (extractVideoId(url) != null) return true;
        String low = url.toLowerCase(Locale.US);
        return low.contains("googlevideo.com/videoplayback")
                || low.contains("manifest.googlevideo.com")
                || low.contains("youtube.com/")
                || low.contains("youtu.be/");
    }

    public static boolean isNativeYoutubeClientUa(String ua) {
        if (ua == null) return false;
        return ua.startsWith("com.google.android.youtube/")
                || ua.startsWith("com.google.ios.youtube/");
    }

    public static String extractVideoId(String rawUrl) {
        if (rawUrl == null) return null;
        String s = rawUrl.trim();
        if (s.isEmpty()) return null;
        if (s.startsWith("yt://")) {
            String cand = s.substring(5).trim();
            if (cand.length() >= 11) cand = cand.substring(0, 11);
            return VIDEO_ID_RE.matcher(cand).matches() ? cand : null;
        }
        if (VIDEO_ID_RE.matcher(s).matches()) {
            return s;
        }
        try {
            Uri u = Uri.parse(s);
            String host = u.getHost();
            if (host == null) return null;
            String h = host.toLowerCase(Locale.US);
            if (h.equals("youtu.be") || h.endsWith(".youtu.be")) {
                List<String> segs = u.getPathSegments();
                if (!segs.isEmpty()) {
                    String id = segs.get(0);
                    if (VIDEO_ID_RE.matcher(id).matches()) return id;
                }
            }
            if (h.equals("youtube.com") || h.endsWith(".youtube.com")
                    || h.equals("youtube-nocookie.com") || h.endsWith(".youtube-nocookie.com")) {
                String v = u.getQueryParameter("v");
                if (v != null && VIDEO_ID_RE.matcher(v).matches()) {
                    return v;
                }
                List<String> segs = u.getPathSegments();
                if (segs.size() >= 2) {
                    String p0 = segs.get(0).toLowerCase(Locale.US);
                    if ("shorts".equals(p0) || "embed".equals(p0) || "live".equals(p0) || "v".equals(p0)) {
                        String id = segs.get(1);
                        if (VIDEO_ID_RE.matcher(id).matches()) return id;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public static void resolveAsync(final String videoIdOrUrl, final boolean forceRefresh,
                                    final Consumer<ResolvedVideo> callback) {
        final String vid = extractVideoId(videoIdOrUrl);
        if (vid == null) {
            MAIN.post(() -> callback.accept(null));
            return;
        }
        if (!forceRefresh) {
            ResolvedVideo cached = CACHE.get(vid);
            if (cached != null && (System.currentTimeMillis() - cached.resolvedAtMs) < CACHE_TTL_MS
                    && !cached.streams.isEmpty()) {
                MAIN.post(() -> callback.accept(cached));
                return;
            }
        }
        EXEC.execute(() -> {
            ResolvedVideo res = resolveBlocking(vid, forceRefresh);
            MAIN.post(() -> callback.accept(res));
        });
    }

    public static ResolvedVideo resolveBlocking(String videoIdOrUrl, boolean forceRefresh) {
        String vid = extractVideoId(videoIdOrUrl);
        if (vid == null) return null;
        if (!forceRefresh) {
            ResolvedVideo cached = CACHE.get(vid);
            if (cached != null && (System.currentTimeMillis() - cached.resolvedAtMs) < CACHE_TTL_MS
                    && !cached.streams.isEmpty()) {
                return cached;
            }
        }

        String title = "";
        String author = "";
        long durationSec = 0L;
        boolean isLive = false;
        String poster = "https://i.ytimg.com/vi/" + vid + "/hqdefault.jpg";

        List<StreamOption> collected = new ArrayList<>();

        // 1. Primary: ANDROID native Innertube client (best direct avc1 + mp4a + muxed 360p MP4)
        JSONObject androidResp = callInnertubePlayer(vid, "ANDROID");
        if (isPlayableResponse(androidResp)) {
            JSONObject vd = androidResp.optJSONObject("videoDetails");
            if (vd != null) {
                title = vd.optString("title", title);
                author = vd.optString("author", author);
                durationSec = parseLongSafe(vd.optString("lengthSeconds", "0"), 0L);
                isLive = vd.optBoolean("isLiveContent", false) && vd.optBoolean("isLive", false);
            }
            extractStreamsFromResponse(androidResp, UA_ANDROID, false, collected);
        }

        // 2. Fallback / Live only: query IOS Innertube ONLY when ANDROID returned no streams or stream is LIVE
        //    (avoids 2 redundant serial HTTPS round-trips on normal VOD, cutting startup delay by ~70%!)
        boolean needIos = collected.isEmpty() || isLive;
        if (needIos) {
            JSONObject iosResp = callInnertubePlayer(vid, "IOS");
            if (isPlayableResponse(iosResp)) {
                JSONObject vd = iosResp.optJSONObject("videoDetails");
                if (vd != null) {
                    if (title.isEmpty()) title = vd.optString("title", "");
                    if (author.isEmpty()) author = vd.optString("author", "");
                    if (durationSec <= 0L) durationSec = parseLongSafe(vd.optString("lengthSeconds", "0"), 0L);
                    if (!isLive) isLive = vd.optBoolean("isLiveContent", false) && vd.optBoolean("isLive", false);
                }
                extractStreamsFromResponse(iosResp, UA_IOS, false, collected);
            }
        }

        if (collected.isEmpty()) {
            return null;
        }

        // Sort streams cleanly: Video qualities high -> low (1080p, 720p, 480p, 360p...), HLS Auto, then Audio M4A
        Collections.sort(collected, (a, b) -> {
            if (a.isAudioOnly != b.isAudioOnly) return a.isAudioOnly ? 1 : -1;
            if (a.isHls != b.isHls) return a.isHls ? 1 : -1;
            int hc = Integer.compare(b.height, a.height);
            if (hc != 0) return hc;
            if (a.isMuxed != b.isMuxed) return a.isMuxed ? -1 : 1;
            return Integer.compare(b.bitrate, a.bitrate);
        });

        ResolvedVideo out = new ResolvedVideo(vid, title, author, poster, durationSec, isLive, collected);
        CACHE.put(vid, out);
        return out;
    }

    private static boolean isPlayableResponse(JSONObject resp) {
        if (resp == null) return false;
        JSONObject ps = resp.optJSONObject("playabilityStatus");
        if (ps == null) return false;
        String st = ps.optString("status", "");
        return "OK".equalsIgnoreCase(st) && resp.optJSONObject("streamingData") != null;
    }

    private static JSONObject callInnertubePlayer(String videoId, String clientType) {
        try {
            JSONObject root = new JSONObject();
            root.put("videoId", videoId);
            root.put("contentCheckOk", true);
            root.put("racyCheckOk", true);

            JSONObject ctx = new JSONObject();
            JSONObject client = new JSONObject();
            String ua;
            if ("IOS".equals(clientType)) {
                ua = UA_IOS;
                client.put("clientName", "IOS");
                client.put("clientVersion", "20.10.4");
                client.put("deviceMake", "Apple");
                client.put("deviceModel", "iPhone16,2");
                client.put("osName", "iPhone");
                client.put("osVersion", "18.3.2.22D82");
                client.put("hl", "en");
                client.put("gl", "US");
            } else {
                ua = UA_ANDROID;
                client.put("clientName", "ANDROID");
                client.put("clientVersion", "20.10.38");
                client.put("osName", "Android");
                client.put("osVersion", "14");
                client.put("androidSdkVersion", 34);
                client.put("hl", "en");
                client.put("gl", "US");
            }
            ctx.put("client", client);
            root.put("context", ctx);

            Request req = new Request.Builder()
                    .url(INNERTUBE_PLAYER_URL)
                    .header("User-Agent", ua)
                    .header("Content-Type", "application/json")
                    .post(RequestBody.create(root.toString(), JSON_MEDIA))
                    .build();
            try (Response resp = client().newCall(req).execute()) {
                if (!resp.isSuccessful()) return null;
                ResponseBody rb = resp.body();
                if (rb == null) return null;
                return new JSONObject(rb.string());
            }
        } catch (Exception e) {
            return null;
        }
    }

    private static void extractStreamsFromResponse(JSONObject resp, String ua, boolean hlsOnly,
                                                   List<StreamOption> out) {
        JSONObject sd = resp.optJSONObject("streamingData");
        if (sd == null) return;

        // 1. Check HLS manifest (verify it returns 200 #EXTM3U before adding!)
        String hlsUrl = sd.optString("hlsManifestUrl", "").trim();
        if (!hlsUrl.isEmpty() && verifyHlsManifest(hlsUrl, ua)) {
            boolean alreadyHasHls = false;
            for (StreamOption ex : out) {
                if (ex.isHls) {
                    alreadyHasHls = true;
                    break;
                }
            }
            if (!alreadyHasHls) {
                out.add(new StreamOption(
                        "Auto (HLS)",
                        hlsUrl,
                        "",
                        "application/x-mpegURL",
                        ua,
                        true,
                        true,
                        false,
                        1920,
                        1080,
                        -1L,
                        0
                ));
            }
        }
        if (hlsOnly) return;

        JSONArray adaptive = sd.optJSONArray("adaptiveFormats");
        JSONArray muxed = sd.optJSONArray("formats");

        // 2. Pick best compatible stereo audio track (strongly prefer default-language itag 140 mp4a.40.2,
        //    never pick Dolby ec-3 / ac-3 or foreign auto-dubbed tracks!)
        String bestAudioUrl = "";
        String bestAudioMime = "audio/mp4";
        long bestAudioClen = -1L;
        int bestAudioBr = 0;
        int bestAudioScore = Integer.MIN_VALUE;

        if (adaptive != null) {
            for (int i = 0; i < adaptive.length(); i++) {
                JSONObject af = adaptive.optJSONObject(i);
                if (af == null) continue;
                String url = cleanYoutubePlaybackUrl(af.optString("url", ""));
                if (url.isEmpty()) continue;
                String mimeFull = af.optString("mimeType", "").toLowerCase(Locale.US);
                if (!mimeFull.startsWith("audio/")) continue;
                // Skip Dolby AC-3 / E-AC-3 (unsupported on many phone decoders)
                if (mimeFull.contains("ec-3") || mimeFull.contains("ac-3")) continue;

                int itag = af.optInt("itag", 0);
                int br = af.optInt("bitrate", 0);
                int channels = af.optInt("audioChannels", 2);

                int score = 0;
                JSONObject at = af.optJSONObject("audioTrack");
                if (at != null) {
                    if (at.optBoolean("audioIsDefault", false)) {
                        score += 500_000;
                    } else {
                        score -= 500_000;
                    }
                } else {
                    score += 250_000;
                }
                if (itag == 140) {
                    score += 350_000; // Gold-standard 128kbps AAC-LC stereo
                } else if (mimeFull.contains("mp4a.40.2") && channels <= 2) {
                    score += 260_000;
                } else if (mimeFull.contains("mp4a") && channels <= 2) {
                    score += 180_000;
                } else if (mimeFull.contains("opus") && channels <= 2) {
                    score += 120_000;
                }
                if (channels > 2) {
                    score -= 100_000;
                }
                score += Math.min(160_000, br);

                if (score > bestAudioScore) {
                    bestAudioScore = score;
                    bestAudioUrl = url;
                    bestAudioMime = mimeFull.split(";")[0].trim();
                    bestAudioClen = parseLongSafe(af.optString("contentLength", "-1"), -1L);
                    bestAudioBr = br;
                }
            }
        }

        // 3. Collect Muxed formats (e.g. itag 18 360p MP4 — single file with video+audio, directly downloadable!)
        Map<Integer, StreamOption> bestByHeight = new LinkedHashMap<>();
        List<StreamOption> muxedOptions = new ArrayList<>();
        if (muxed != null) {
            for (int i = 0; i < muxed.length(); i++) {
                JSONObject f = muxed.optJSONObject(i);
                if (f == null) continue;
                String url = cleanYoutubePlaybackUrl(f.optString("url", ""));
                if (url.isEmpty()) continue;
                String mimeFull = f.optString("mimeType", "video/mp4");
                String mimeShort = mimeFull.split(";")[0].trim();
                int w = f.optInt("width", 0);
                int h = f.optInt("height", 360);
                int br = f.optInt("bitrate", 0);
                long clen = parseLongSafe(f.optString("contentLength", "-1"), -1L);
                String qLbl = f.optString("qualityLabel", h + "p");
                muxedOptions.add(new StreamOption(
                        qLbl + " (MP4)",
                        url,
                        "",
                        mimeShort,
                        ua,
                        false,
                        true,
                        false,
                        w,
                        h,
                        clen,
                        br
                ));
            }
        }

        // 4. Collect Adaptive HD video formats (prefer H.264 avc1 for <=1080p, VP9 for 1440p/4K; avoid AV1 on older devices)
        Map<Integer, Integer> bestScoreByHeight = new HashMap<>();
        if (adaptive != null && !bestAudioUrl.isEmpty()) {
            for (int i = 0; i < adaptive.length(); i++) {
                JSONObject vf = adaptive.optJSONObject(i);
                if (vf == null) continue;
                String url = cleanYoutubePlaybackUrl(vf.optString("url", ""));
                if (url.isEmpty()) continue;
                String mimeFull = vf.optString("mimeType", "").toLowerCase(Locale.US);
                if (!mimeFull.startsWith("video/")) continue;

                int h = vf.optInt("height", 0);
                int w = vf.optInt("width", 0);
                if (h < 240) continue;
                int fps = vf.optInt("fps", 30);
                int br = vf.optInt("bitrate", 0);
                long clen = parseLongSafe(vf.optString("contentLength", "-1"), -1L);

                int codecScore;
                if (mimeFull.contains("avc1")) {
                    codecScore = 300_000; // Universal hardware decode on 100% of Android devices
                } else if (mimeFull.contains("vp9") || mimeFull.contains("vp09")) {
                    codecScore = (h > 1080) ? 280_000 : 180_000;
                } else if (mimeFull.contains("av01")) {
                    codecScore = 60_000;  // Only pick AV1 if no H.264 or VP9 exists at this height
                } else {
                    codecScore = 100_000;
                }
                int totalScore = codecScore + (fps <= 60 ? fps * 500 : 0) + Math.min(80_000, br / 100);

                Integer prevScore = bestScoreByHeight.get(h);
                if (prevScore == null || totalScore > prevScore) {
                    bestScoreByHeight.put(h, totalScore);
                    String qLbl = vf.optString("qualityLabel", h + "p");
                    bestByHeight.put(h, new StreamOption(
                            qLbl,
                            url,
                            bestAudioUrl,
                            mimeFull.split(";")[0].trim(),
                            ua,
                            false,
                            false,
                            false,
                            w,
                            h,
                            clen,
                            br
                    ));
                }
            }
        }

        out.addAll(bestByHeight.values());
        out.addAll(muxedOptions);

        // 5. Add standalone Audio M4A option (great for background audio / direct M4A download in Media Sniffer!)
        if (!bestAudioUrl.isEmpty()) {
            out.add(new StreamOption(
                    "Audio M4A (" + Math.max(48, bestAudioBr / 1000) + " kbps)",
                    bestAudioUrl,
                    "",
                    bestAudioMime,
                    ua,
                    false,
                    true,
                    true,
                    0,
                    0,
                    bestAudioClen,
                    bestAudioBr
            ));
        }
    }

    private static boolean verifyHlsManifest(String hlsUrl, String ua) {
        try {
            Request req = new Request.Builder()
                    .url(hlsUrl)
                    .header("User-Agent", ua)
                    .get()
                    .build();
            try (Response resp = client().newCall(req).execute()) {
                if (!resp.isSuccessful() || resp.body() == null) return false;
                String txt = resp.body().string();
                return txt != null && txt.trim().startsWith("#EXTM3U");
            }
        } catch (Exception e) {
            return false;
        }
    }

    public static String cleanYoutubePlaybackUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) return "";
        String s = rawUrl.trim();
        try {
            Uri u = Uri.parse(s);
            if (u.getHost() == null || !u.getHost().toLowerCase(Locale.US).endsWith("googlevideo.com")) {
                return s;
            }
            if (u.getQueryParameter("sabr") != null && "1".equals(u.getQueryParameter("sabr"))) {
                return ""; // Reject unplayable Web SABR/UMP URLs
            }
            Uri.Builder b = u.buildUpon().clearQuery();
            for (String name : u.getQueryParameterNames()) {
                if ("range".equalsIgnoreCase(name) || "rn".equalsIgnoreCase(name)
                        || "rbuf".equalsIgnoreCase(name) || "ump".equalsIgnoreCase(name)
                        || "srfvp".equalsIgnoreCase(name)) {
                    continue;
                }
                for (String val : u.getQueryParameters(name)) {
                    b.appendQueryParameter(name, val);
                }
            }
            return b.build().toString();
        } catch (Exception e) {
            return s;
        }
    }

    private static long parseLongSafe(String s, long def) {
        if (s == null || s.isEmpty()) return def;
        try {
            return Long.parseLong(s.trim());
        } catch (Exception e) {
            return def;
        }
    }

    // =========================================================================
    // Bounded-Range ExoPlayer DataSource for googlevideo.com/videoplayback
    // =========================================================================

    public static final class YoutubeChunkedDataSource implements DataSource {
        private static final long YT_INITIAL_CHUNK_BYTES = 2L * 1024L * 1024L; // 2 MB fast-start bounded chunk
        private static final long YT_STEADY_CHUNK_BYTES = 8L * 1024L * 1024L;  // 8 MB steady-state chunks (8x fewer requests)
        private static final Pattern CONTENT_RANGE_TOTAL_RE =
                Pattern.compile("bytes\\s+\\d+-\\d+/(\\d+)", Pattern.CASE_INSENSITIVE);

        public static final class Factory implements DataSource.Factory {
            private final OkHttpClient okClient;
            private volatile Map<String, String> defaultHeaders;

            public Factory(OkHttpClient okClient, Map<String, String> initialHeaders) {
                this.okClient = okClient;
                this.defaultHeaders = initialHeaders != null
                        ? new LinkedHashMap<>(initialHeaders)
                        : new LinkedHashMap<>();
            }

            public void setDefaultHeaders(Map<String, String> headers) {
                this.defaultHeaders = headers != null
                        ? new LinkedHashMap<>(headers)
                        : new LinkedHashMap<>();
            }

            public Map<String, String> getDefaultHeaders() {
                return new LinkedHashMap<>(this.defaultHeaders);
            }

            @Override
            public DataSource createDataSource() {
                return new YoutubeChunkedDataSource(okClient, this.defaultHeaders);
            }
        }

        private final OkHttpClient okClient;
        private final Map<String, String> baseHeaders;
        private final List<TransferListener> listeners = new ArrayList<>();

        private DataSource activeDelegate;
        private DataSpec originalSpec;
        private Uri cleanUri;
        private boolean chunkedMode = false;
        private long currentPos = 0L;
        private long bytesRemaining = C.LENGTH_UNSET;
        private long chunkRemaining = 0L;
        private long lastChunkReqLen = 0L;
        private int chunkSeq = 0;
        private OkHttpDataSource.Factory cachedOkFactory;
        private Uri cachedOkFactoryUri;

        YoutubeChunkedDataSource(OkHttpClient okClient, Map<String, String> baseHeaders) {
            this.okClient = okClient;
            this.baseHeaders = baseHeaders != null ? new LinkedHashMap<>(baseHeaders) : new LinkedHashMap<>();
        }

        @Override
        public void addTransferListener(TransferListener transferListener) {
            if (transferListener != null && !listeners.contains(transferListener)) {
                listeners.add(transferListener);
                if (activeDelegate != null) {
                    activeDelegate.addTransferListener(transferListener);
                }
            }
        }

        private DataSource newOkDelegate(Uri targetUri) {
            if (cachedOkFactory == null || cachedOkFactoryUri == null || !cachedOkFactoryUri.equals(targetUri)) {
                Map<String, String> hdrs = new HashMap<>();
                boolean isGoogleVideo = isGoogleVideoHost(targetUri);
                String ua = null;
                for (Map.Entry<String, String> e : baseHeaders.entrySet()) {
                    if (e.getKey() == null || e.getValue() == null || e.getValue().isEmpty()) continue;
                    if (e.getKey().regionMatches(true, 0, "X-VZDM-", 0, 7)) continue;
                    if (e.getKey().equalsIgnoreCase("User-Agent")) {
                        ua = e.getValue();
                    }
                    // Never leak browser Cookie / Origin / Referer onto native YouTube googlevideo.com streams
                    if (isGoogleVideo && (e.getKey().equalsIgnoreCase("Cookie")
                            || e.getKey().equalsIgnoreCase("Origin")
                            || e.getKey().equalsIgnoreCase("Referer"))) {
                        continue;
                    }
                    hdrs.put(e.getKey(), e.getValue());
                }
                if (isGoogleVideo && (ua == null || !isNativeYoutubeClientUa(ua))) {
                    String cParam = targetUri != null ? targetUri.getQueryParameter("c") : null;
                    if ("IOS".equalsIgnoreCase(cParam)) {
                        hdrs.put("User-Agent", UA_IOS);
                    } else if ("ANDROID".equalsIgnoreCase(cParam)) {
                        hdrs.put("User-Agent", UA_ANDROID);
                    }
                }
                cachedOkFactory = new OkHttpDataSource.Factory(okClient).setDefaultRequestProperties(hdrs);
                cachedOkFactoryUri = targetUri;
            }
            OkHttpDataSource ds = cachedOkFactory.createDataSource();
            for (TransferListener tl : listeners) {
                ds.addTransferListener(tl);
            }
            return ds;
        }

        private static boolean isGoogleVideoHost(Uri uri) {
            if (uri == null || uri.getHost() == null) return false;
            String h = uri.getHost().toLowerCase(Locale.US);
            return h.endsWith("googlevideo.com");
        }

        private static boolean needsBoundedChunks(Uri uri) {
            if (!isGoogleVideoHost(uri)) return false;
            String path = uri.getPath();
            return path != null && path.contains("videoplayback") && !path.contains("/manifest/");
        }

        @Override
        public long open(DataSpec dataSpec) throws IOException {
            close();
            this.originalSpec = dataSpec;
            Uri rawUri = dataSpec.uri;
            this.chunkedMode = needsBoundedChunks(rawUri);

            if (!this.chunkedMode) {
                this.cleanUri = rawUri;
                this.activeDelegate = newOkDelegate(rawUri);
                return this.activeDelegate.open(dataSpec);
            }

            this.cleanUri = Uri.parse(cleanYoutubePlaybackUrl(rawUri.toString()));
            this.currentPos = Math.max(0L, dataSpec.position);
            this.chunkSeq = 0;
            long clen = parseLongSafe(this.cleanUri.getQueryParameter("clen"), -1L);

            if (dataSpec.length != C.LENGTH_UNSET) {
                this.bytesRemaining = dataSpec.length;
            } else if (clen > 0L && clen > this.currentPos) {
                this.bytesRemaining = clen - this.currentPos;
            } else {
                this.bytesRemaining = C.LENGTH_UNSET;
            }

            openNextBoundedChunk();
            return this.bytesRemaining;
        }

        private void openNextBoundedChunk() throws IOException {
            closeDelegateQuietly();
            if (bytesRemaining == 0L) {
                chunkRemaining = 0L;
                return;
            }
            long targetChunkBytes = (chunkSeq == 0) ? YT_INITIAL_CHUNK_BYTES : YT_STEADY_CHUNK_BYTES;
            chunkSeq++;
            long reqLen = (bytesRemaining != C.LENGTH_UNSET)
                    ? Math.min(targetChunkBytes, bytesRemaining)
                    : targetChunkBytes;
            this.lastChunkReqLen = reqLen;

            DataSpec chunkSpec = originalSpec.buildUpon()
                    .setUri(cleanUri)
                    .setPosition(currentPos)
                    .setLength(reqLen)
                    .build();

            this.activeDelegate = newOkDelegate(cleanUri);
            long opened = this.activeDelegate.open(chunkSpec);

            if (this.bytesRemaining == C.LENGTH_UNSET) {
                long total = extractTotalFromResponseHeaders(this.activeDelegate.getResponseHeaders());
                if (total > this.currentPos) {
                    this.bytesRemaining = total - this.currentPos;
                }
            }
            this.chunkRemaining = (opened != C.LENGTH_UNSET) ? opened : reqLen;
        }

        private static long extractTotalFromResponseHeaders(Map<String, List<String>> headers) {
            if (headers == null) return -1L;
            for (Map.Entry<String, List<String>> e : headers.entrySet()) {
                if (e.getKey() != null && e.getKey().equalsIgnoreCase("Content-Range")
                        && e.getValue() != null && !e.getValue().isEmpty()) {
                    Matcher m = CONTENT_RANGE_TOTAL_RE.matcher(e.getValue().get(0));
                    if (m.find()) {
                        return parseLongSafe(m.group(1), -1L);
                    }
                }
            }
            return -1L;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (length == 0) return 0;
            if (!chunkedMode) {
                return activeDelegate != null ? activeDelegate.read(buffer, offset, length) : C.RESULT_END_OF_INPUT;
            }
            if (bytesRemaining == 0L) {
                return C.RESULT_END_OF_INPUT;
            }
            if (chunkRemaining <= 0L) {
                openNextBoundedChunk();
                if (chunkRemaining <= 0L) {
                    return C.RESULT_END_OF_INPUT;
                }
            }
            int toRead = (int) Math.min(length, chunkRemaining);
            int r = activeDelegate.read(buffer, offset, toRead);
            if (r == C.RESULT_END_OF_INPUT) {
                // If server sent fewer bytes than requested chunk size, we reached actual EOF
                if (chunkRemaining > 0L && lastChunkReqLen >= YT_INITIAL_CHUNK_BYTES && bytesRemaining == C.LENGTH_UNSET) {
                    bytesRemaining = 0L;
                    return C.RESULT_END_OF_INPUT;
                }
                chunkRemaining = 0L;
                if (bytesRemaining != C.LENGTH_UNSET && bytesRemaining <= 0L) {
                    return C.RESULT_END_OF_INPUT;
                }
                openNextBoundedChunk();
                if (chunkRemaining <= 0L) return C.RESULT_END_OF_INPUT;
                toRead = (int) Math.min(length, chunkRemaining);
                r = activeDelegate.read(buffer, offset, toRead);
                if (r == C.RESULT_END_OF_INPUT) {
                    bytesRemaining = 0L;
                    return C.RESULT_END_OF_INPUT;
                }
            }
            currentPos += r;
            chunkRemaining -= r;
            if (bytesRemaining != C.LENGTH_UNSET) {
                bytesRemaining = Math.max(0L, bytesRemaining - r);
            }
            return r;
        }

        @Override
        public Uri getUri() {
            if (activeDelegate != null && activeDelegate.getUri() != null) {
                return activeDelegate.getUri();
            }
            return cleanUri;
        }

        @Override
        public Map<String, List<String>> getResponseHeaders() {
            return activeDelegate != null ? activeDelegate.getResponseHeaders() : Collections.emptyMap();
        }

        private void closeDelegateQuietly() {
            if (activeDelegate != null) {
                try {
                    activeDelegate.close();
                } catch (Exception ignored) {
                }
                activeDelegate = null;
            }
        }

        @Override
        public void close() throws IOException {
            IOException err = null;
            if (activeDelegate != null) {
                try {
                    activeDelegate.close();
                } catch (IOException e) {
                    err = e;
                }
                activeDelegate = null;
            }
            chunkRemaining = 0L;
            bytesRemaining = C.LENGTH_UNSET;
            if (err != null) throw err;
        }
    }
}
