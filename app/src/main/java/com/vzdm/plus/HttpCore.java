package com.vzdm.plus;

import android.content.Context;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.net.IDN;
import java.net.InetAddress;
import java.net.URL;
import java.net.URLDecoder;
import java.net.UnknownHostException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import okhttp3.Call;
import okhttp3.ConnectionPool;
import okhttp3.ConnectionSpec;
import okhttp3.Cookie;
import okhttp3.CookieJar;
import okhttp3.Dispatcher;
import okhttp3.Dns;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

public final class HttpCore {
    public static final String DEFAULT_UA =
            "Mozilla/5.0 (Linux; Android 14; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";
    public static final String HDR_ORIGIN_TRIGGER_URL = "X-VZDM-Trigger-Url";
    private static final MediaType DNS_MESSAGE_MEDIA = MediaType.parse("application/dns-message");
    private static final String FALLBACK_CF_DOH = "https://1.1.1.1/dns-query";
    private static final int IO_BUFFER_SIZE = 131072; // 128 KB
    private static final int MAX_REDIRECTS = 15;

    public static volatile int retryCount = 5;
    public static volatile int timeoutMs = 30000;
    public static volatile boolean preferHttp11MultiTcp = true;
    public static volatile boolean autoRefererOn403 = true;
    public static volatile boolean ignoreSslErrors = true;
    public static volatile String dohMode = "Default";
    public static volatile String dohUrl = "https://mozilla.cloudflare-dns.com/dns-query";
    public static volatile List<String> dohExcluded = Arrays.asList("localhost", "local");

    private static OkHttpClient cachedStdClient;
    private static OkHttpClient cachedHttp11Client;
    private static String cachedKey;

    private static final Map<String, String> MIME_TO_EXT = new LinkedHashMap<>();
    static {
        MIME_TO_EXT.put("video/mp4", "mp4");
        MIME_TO_EXT.put("video/webm", "webm");
        MIME_TO_EXT.put("video/x-matroska", "mkv");
        MIME_TO_EXT.put("video/quicktime", "mov");
        MIME_TO_EXT.put("video/x-msvideo", "avi");
        MIME_TO_EXT.put("video/x-flv", "flv");
        MIME_TO_EXT.put("video/mp2t", "ts");
        MIME_TO_EXT.put("video/3gpp", "3gp");
        MIME_TO_EXT.put("video/x-m4v", "m4v");
        MIME_TO_EXT.put("audio/mpeg", "mp3");
        MIME_TO_EXT.put("audio/mp4", "m4a");
        MIME_TO_EXT.put("audio/aac", "aac");
        MIME_TO_EXT.put("audio/ogg", "ogg");
        MIME_TO_EXT.put("audio/opus", "opus");
        MIME_TO_EXT.put("audio/flac", "flac");
        MIME_TO_EXT.put("audio/wav", "wav");
        MIME_TO_EXT.put("audio/x-wav", "wav");
        MIME_TO_EXT.put("application/zip", "zip");
        MIME_TO_EXT.put("application/x-zip-compressed", "zip");
        MIME_TO_EXT.put("application/vnd.rar", "rar");
        MIME_TO_EXT.put("application/x-rar-compressed", "rar");
        MIME_TO_EXT.put("application/x-7z-compressed", "7z");
        MIME_TO_EXT.put("application/x-tar", "tar");
        MIME_TO_EXT.put("application/gzip", "gz");
        MIME_TO_EXT.put("application/x-bzip2", "bz2");
        MIME_TO_EXT.put("application/x-xz", "xz");
        MIME_TO_EXT.put("application/zstd", "zst");
        MIME_TO_EXT.put("application/pdf", "pdf");
        MIME_TO_EXT.put("application/epub+zip", "epub");
        MIME_TO_EXT.put("application/vnd.openxmlformats-officedocument.wordprocessingml.document", "docx");
        MIME_TO_EXT.put("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "xlsx");
        MIME_TO_EXT.put("application/vnd.openxmlformats-officedocument.presentationml.presentation", "pptx");
        MIME_TO_EXT.put("application/vnd.android.package-archive", "apk");
        MIME_TO_EXT.put("application/x-iso9660-image", "iso");
        MIME_TO_EXT.put("application/x-apple-diskimage", "dmg");
        MIME_TO_EXT.put("application/vnd.microsoft.portable-executable", "exe");
        MIME_TO_EXT.put("image/jpeg", "jpg");
        MIME_TO_EXT.put("image/png", "png");
        MIME_TO_EXT.put("image/gif", "gif");
        MIME_TO_EXT.put("image/webp", "webp");
        MIME_TO_EXT.put("image/avif", "avif");
        MIME_TO_EXT.put("image/svg+xml", "svg");
        MIME_TO_EXT.put("application/json", "json");
        MIME_TO_EXT.put("text/plain", "txt");
        MIME_TO_EXT.put("application/octet-stream", null);
    }

    private HttpCore() {
    }

    public interface ByteListener {
        void onBytes(int count);
    }

    public interface SpeedLimiter {
        void acquire(int bytes) throws IOException;
    }

    public static final class HttpFailure extends IOException {
        public enum Kind {
            RATE_LIMITED,
            LINK_EXPIRED,
            FILE_CHANGED,
            RANGE_IGNORED,
            HTML_ERROR_PAGE,
            TRANSIENT,
            FATAL
        }

        public final Kind kind;
        public final int httpCode;
        public final long retryAfterMs;

        public HttpFailure(Kind kind, int httpCode, long retryAfterMs, String message) {
            super(message);
            this.kind = kind;
            this.httpCode = httpCode;
            this.retryAfterMs = retryAfterMs;
        }

        public HttpFailure(Kind kind, int httpCode, String message) {
            this(kind, httpCode, 0L, message);
        }
    }

    public static class PausedException extends IOException {
        public PausedException(String message) {
            super(message);
        }
    }

    public interface SkipListener {
        void onSkipping(long skippedBytes, long totalToSkip, long skipBps);
    }

    public static class WorkerStalledException extends IOException {
        public WorkerStalledException(String message) {
            super(message);
        }
    }

    public static final class WorkerHandle {
        public final int workerId;
        private final AtomicReference<Call> currentCall = new AtomicReference<>();
        public final AtomicBoolean stallTriggered = new AtomicBoolean(false);

        public WorkerHandle(int workerId) {
            this.workerId = workerId;
        }

        void setCall(Call call) {
            this.currentCall.set(call);
        }

        void clearCall(Call call) {
            this.currentCall.compareAndSet(call, null);
        }

        public void triggerStallReconnect() {
            this.stallTriggered.set(true);
            Call c = this.currentCall.get();
            if (c != null) {
                try {
                    c.cancel();
                } catch (Exception ignored) {
                }
            }
        }
    }

    public static final class Control {
        public final AtomicBoolean paused = new AtomicBoolean(false);
        public final AtomicBoolean cancelled = new AtomicBoolean(false);
        public final AtomicBoolean aborted = new AtomicBoolean(false);
        public final AtomicBoolean networkWaiting = new AtomicBoolean(false);
        private final Set<Call> live = Collections.newSetFromMap(new ConcurrentHashMap<>());
        private final Object sleepLock = new Object();

        private void cancelLive() {
            for (Call call : this.live) {
                try {
                    call.cancel();
                } catch (Exception ignored) {
                }
            }
            synchronized (this.sleepLock) {
                this.sleepLock.notifyAll();
            }
        }

        public void abort() {
            this.aborted.set(true);
            cancelLive();
        }

        public void resetAbort() {
            this.aborted.set(false);
        }

        public void pauseForNetwork() {
            this.networkWaiting.set(true);
            this.paused.set(true);
            cancelLive();
        }

        public void check() throws PausedException {
            if (this.cancelled.get()) {
                throw new PausedException("Dibatalkan");
            }
            if (this.networkWaiting.get()) {
                throw new PausedException("Menunggu jaringan");
            }
            if (this.paused.get()) {
                throw new PausedException("Dijeda");
            }
            if (this.aborted.get()) {
                throw new PausedException("Berhenti");
            }
        }

        public boolean isStopped() {
            return this.paused.get() || this.cancelled.get() || this.networkWaiting.get();
        }

        public boolean isNetworkWaiting() {
            return this.networkWaiting.get();
        }

        void register(Call call) {
            this.live.add(call);
            if (isStopped() || this.aborted.get()) {
                try {
                    call.cancel();
                } catch (Exception ignored) {
                }
            }
        }

        public void stop(boolean cancel) {
            (cancel ? this.cancelled : this.paused).set(true);
            cancelLive();
        }

        void unregister(Call call) {
            this.live.remove(call);
        }

        void awaitSleep(long durationMs) throws PausedException {
            long end = System.currentTimeMillis() + durationMs;
            synchronized (this.sleepLock) {
                while (true) {
                    check();
                    long rem = end - System.currentTimeMillis();
                    if (rem <= 0L) {
                        return;
                    }
                    try {
                        this.sleepLock.wait(Math.min(rem, 250L));
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new PausedException("Dijeda");
                    }
                }
            }
        }
    }

    public static final class ProbeResult {
        public String finalUrl;
        public String fileName;
        public String mimeType;
        public String etag;
        public String lastModified;
        public String contentMd5;
        public long totalBytes = -1L;
        public boolean supportsRange = false;
        public boolean isHtmlPage = false;
        public String autoRefererUsed = null;
        public String protocolUsed = null;
    }

    /**
     * Thread-safe in-memory session cookie jar that captures Set-Cookie across redirects
     * and replays matching cookies to every chunk worker.
     */
    public static final class MemoryCookieJar implements CookieJar {
        private final List<Cookie> store = new ArrayList<>();

        @Override
        public synchronized void saveFromResponse(HttpUrl url, List<Cookie> cookies) {
            if (cookies == null || cookies.isEmpty()) {
                return;
            }
            long now = System.currentTimeMillis();
            for (Cookie incoming : cookies) {
                Iterator<Cookie> it = store.iterator();
                while (it.hasNext()) {
                    Cookie existing = it.next();
                    if (existing.expiresAt() < now || (existing.name().equals(incoming.name())
                            && existing.domain().equals(incoming.domain())
                            && existing.path().equals(incoming.path()))) {
                        it.remove();
                    }
                }
                if (incoming.expiresAt() >= now) {
                    store.add(incoming);
                }
            }
        }

        @Override
        public synchronized List<Cookie> loadForRequest(HttpUrl url) {
            long now = System.currentTimeMillis();
            List<Cookie> matched = new ArrayList<>();
            Iterator<Cookie> it = store.iterator();
            while (it.hasNext()) {
                Cookie c = it.next();
                if (c.expiresAt() < now) {
                    it.remove();
                } else if (c.matches(url)) {
                    matched.add(c);
                }
            }
            return matched;
        }

        public synchronized String buildCookieHeader(String urlStr, String existingCookieHeader) {
            HttpUrl url = HttpUrl.parse(urlStr);
            if (url == null) {
                return existingCookieHeader;
            }
            List<Cookie> cookies = loadForRequest(url);
            if (cookies.isEmpty()) {
                return existingCookieHeader;
            }
            StringBuilder sb = new StringBuilder();
            if (existingCookieHeader != null && !existingCookieHeader.trim().isEmpty()) {
                sb.append(existingCookieHeader.trim());
            }
            for (Cookie c : cookies) {
                if (sb.length() > 0) {
                    sb.append("; ");
                }
                sb.append(c.name()).append('=').append(c.value());
            }
            return sb.toString();
        }
    }

    public static void syncDohSettings(Context ctx) {
        if (ctx == null) return;
        String nextMode = Settings.browserDohMode(ctx);
        String nextUrl = Settings.resolveDohUrl(ctx);
        List<String> nextExcl = Settings.dohExcludedList(ctx);
        boolean changed = !nextMode.equals(dohMode) || !nextUrl.equals(dohUrl);
        dohMode = nextMode;
        dohUrl = nextUrl;
        dohExcluded = nextExcl != null ? nextExcl : Collections.emptyList();
        if (changed) {
            DNS.clearAll();
        }
    }

    public static Dns sharedDns() {
        return DNS;
    }

    /**
     * Unified RFC 8484 DNS-over-HTTPS (DoH) + 5-minute TTL DNS cache shared across Downloader,
     * VZDM Player (ExoPlayer), and Thumbnail loader. Ensures sites opened via DoH in GeckoView
     * (e.g. ISP DNS-blocked CDNs) never get hijacked by plain ISP UDP DNS into returning HTML block pages!
     */
    private static final class CachedDns implements Dns {
        private static final long TTL_MS = 300_000L;
        private static final class Entry {
            final List<InetAddress> addresses;
            final long expiresAt;
            Entry(List<InetAddress> addresses, long expiresAt) {
                this.addresses = addresses;
                this.expiresAt = expiresAt;
            }
        }
        private final ConcurrentHashMap<String, Entry> cache = new ConcurrentHashMap<>();
        private volatile OkHttpClient dohHttpClient;

        private OkHttpClient dohClient() {
            if (dohHttpClient == null) {
                synchronized (this) {
                    if (dohHttpClient == null) {
                        // Bootstrap DNS directly resolves major DoH hosts by literal IP so ISP DNS poisoning
                        // can never block or loop the DoH resolver itself!
                        Dns bootstrapDns = host -> {
                            if (host == null) throw new UnknownHostException("null");
                            String h = host.toLowerCase(Locale.US);
                            if (h.equals("cloudflare-dns.com") || h.equals("mozilla.cloudflare-dns.com")
                                    || h.equals("one.one.one.one")) {
                                return Arrays.asList(
                                        InetAddress.getByAddress(host, new byte[]{1, 1, 1, 1}),
                                        InetAddress.getByAddress(host, new byte[]{1, 0, 0, 1}));
                            }
                            if (h.equals("security.cloudflare-dns.com")) {
                                return Arrays.asList(
                                        InetAddress.getByAddress(host, new byte[]{1, 1, 1, 2}),
                                        InetAddress.getByAddress(host, new byte[]{1, 0, 0, 2}));
                            }
                            if (h.equals("dns.google")) {
                                return Arrays.asList(
                                        InetAddress.getByAddress(host, new byte[]{8, 8, 8, 8}),
                                        InetAddress.getByAddress(host, new byte[]{8, 8, 4, 4}));
                            }
                            if (h.equals("dns.quad9.net")) {
                                return Arrays.asList(
                                        InetAddress.getByAddress(host, new byte[]{9, 9, 9, 9}),
                                        InetAddress.getByAddress(host, new byte[]{(byte) 149, 112, 112, 112}));
                            }
                            if (h.equals("dns.adguard-dns.com")) {
                                return Arrays.asList(
                                        InetAddress.getByAddress(host, new byte[]{94, (byte) 140, 14, 14}),
                                        InetAddress.getByAddress(host, new byte[]{94, (byte) 140, 15, 15}));
                            }
                            if (h.equals("dns.mullvad.net")) {
                                return Collections.singletonList(
                                        InetAddress.getByAddress(host, new byte[]{(byte) 194, (byte) 242, 2, 2}));
                            }
                            if (h.equals("freedns.controld.com")) {
                                return Arrays.asList(
                                        InetAddress.getByAddress(host, new byte[]{76, 76, 2, 0}),
                                        InetAddress.getByAddress(host, new byte[]{76, 76, 10, 0}));
                            }
                            return Dns.SYSTEM.lookup(host);
                        };
                        dohHttpClient = new OkHttpClient.Builder()
                                .dns(bootstrapDns)
                                .connectionPool(new ConnectionPool(4, 2, TimeUnit.MINUTES))
                                .connectTimeout(4500, TimeUnit.MILLISECONDS)
                                .readTimeout(5000, TimeUnit.MILLISECONDS)
                                .writeTimeout(4500, TimeUnit.MILLISECONDS)
                                .retryOnConnectionFailure(true)
                                .build();
                    }
                }
            }
            return dohHttpClient;
        }

        private boolean isExcludedOrLiteral(String host) {
            if (host == null || host.isEmpty()) return true;
            String low = host.toLowerCase(Locale.US);
            if (low.equals("localhost") || low.endsWith(".local") || low.endsWith(".lan")
                    || low.indexOf(':') >= 0) {
                return true;
            }
            // IPv4 literal check
            boolean allDigitsDots = true;
            for (int i = 0; i < low.length(); i++) {
                char c = low.charAt(i);
                if ((c < '0' || c > '9') && c != '.') {
                    allDigitsDots = false;
                    break;
                }
            }
            if (allDigitsDots) return true;
            List<String> excl = dohExcluded;
            if (excl != null) {
                for (String ex : excl) {
                    if (ex == null || ex.isEmpty()) continue;
                    String e = ex.toLowerCase(Locale.US);
                    if (low.equals(e) || low.endsWith("." + e)) return true;
                }
            }
            return false;
        }

        @Override
        public List<InetAddress> lookup(String hostname) throws UnknownHostException {
            if (hostname == null || hostname.isEmpty()) {
                throw new UnknownHostException("Empty host");
            }
            String key = hostname.toLowerCase(Locale.US);
            Entry e = cache.get(key);
            long now = System.currentTimeMillis();
            if (e != null && now < e.expiresAt && !e.addresses.isEmpty()) {
                return e.addresses;
            }

            String mode = dohMode;
            String activeDoh = dohUrl;
            boolean useDoh = !"Mati".equalsIgnoreCase(mode)
                    && activeDoh != null
                    && activeDoh.startsWith("https://")
                    && !isExcludedOrLiteral(key);

            if (useDoh) {
                String dohHost = hostOf(activeDoh);
                if (!key.equalsIgnoreCase(dohHost)) {
                    List<InetAddress> dohRes = resolveViaDoh(hostname, activeDoh);
                    if ((dohRes == null || dohRes.isEmpty()) && !FALLBACK_CF_DOH.equals(activeDoh)) {
                        dohRes = resolveViaDoh(hostname, FALLBACK_CF_DOH);
                    }
                    if (dohRes != null && !dohRes.isEmpty()) {
                        cache.put(key, new Entry(dohRes, now + TTL_MS));
                        return dohRes;
                    }
                    if ("Ketat".equalsIgnoreCase(mode)) {
                        throw new UnknownHostException("DoH gagal menyelesaikan " + hostname);
                    }
                }
            }

            List<InetAddress> resolved = Dns.SYSTEM.lookup(hostname);
            if (resolved != null && !resolved.isEmpty()) {
                cache.put(key, new Entry(resolved, now + 60_000L));
            }
            return resolved;
        }

        private List<InetAddress> resolveViaDoh(String hostname, String endpointUrl) {
            List<InetAddress> out = new ArrayList<>();
            queryDohRecord(hostname, endpointUrl, 1, out); // Type A (IPv4)
            if (out.isEmpty()) {
                queryDohRecord(hostname, endpointUrl, 28, out); // Type AAAA (IPv6 fallback)
            }
            return out;
        }

        private void queryDohRecord(String hostname, String endpointUrl, int qtype, List<InetAddress> out) {
            try {
                byte[] query = buildDnsQueryPacket(hostname, qtype);
                if (query == null) return;
                Request req = new Request.Builder()
                        .url(endpointUrl)
                        .header("Accept", "application/dns-message")
                        .post(RequestBody.create(query, DNS_MESSAGE_MEDIA))
                        .build();
                try (Response resp = dohClient().newCall(req).execute()) {
                    if (!resp.isSuccessful()) return;
                    ResponseBody body = resp.body();
                    if (body == null) return;
                    byte[] raw = body.bytes();
                    parseDnsResponsePacket(hostname, raw, out);
                }
            } catch (Exception ignored) {
            }
        }

        private static byte[] buildDnsQueryPacket(String hostname, int qtype) {
            try {
                String ascii = IDN.toASCII(hostname.trim());
                if (ascii.endsWith(".")) ascii = ascii.substring(0, ascii.length() - 1);
                if (ascii.isEmpty()) return null;
                String[] labels = ascii.split("\\.");
                ByteArrayOutputStream bos = new ByteArrayOutputStream(64);
                // 12-byte RFC 1035 / RFC 8484 header (ID=0, Flags=0x0100 RD=1, QDCOUNT=1)
                bos.write(0x00); bos.write(0x00);
                bos.write(0x01); bos.write(0x00);
                bos.write(0x00); bos.write(0x01);
                bos.write(0x00); bos.write(0x00);
                bos.write(0x00); bos.write(0x00);
                bos.write(0x00); bos.write(0x00);
                for (String lbl : labels) {
                    byte[] lb = lbl.getBytes(StandardCharsets.US_ASCII);
                    if (lb.length == 0 || lb.length > 63) return null;
                    bos.write(lb.length);
                    bos.write(lb);
                }
                bos.write(0x00); // root label
                bos.write((qtype >> 8) & 0xFF);
                bos.write(qtype & 0xFF);
                bos.write(0x00);
                bos.write(0x01); // QCLASS = IN
                return bos.toByteArray();
            } catch (Exception e) {
                return null;
            }
        }

        private static void parseDnsResponsePacket(String hostname, byte[] msg, List<InetAddress> out) {
            if (msg == null || msg.length < 12) return;
            int rcode = msg[3] & 0x0F;
            if (rcode != 0) return;
            int qdCount = ((msg[4] & 0xFF) << 8) | (msg[5] & 0xFF);
            int anCount = ((msg[6] & 0xFF) << 8) | (msg[7] & 0xFF);
            int pos = 12;
            for (int q = 0; q < qdCount; q++) {
                pos = skipDnsName(msg, pos);
                if (pos < 0 || pos + 4 > msg.length) return;
                pos += 4;
            }
            for (int a = 0; a < anCount; a++) {
                pos = skipDnsName(msg, pos);
                if (pos < 0 || pos + 10 > msg.length) return;
                int type = ((msg[pos] & 0xFF) << 8) | (msg[pos + 1] & 0xFF);
                int rdLen = ((msg[pos + 8] & 0xFF) << 8) | (msg[pos + 9] & 0xFF);
                pos += 10;
                if (rdLen < 0 || pos + rdLen > msg.length) return;
                if ((type == 1 && rdLen == 4) || (type == 28 && rdLen == 16)) {
                    try {
                        byte[] addr = Arrays.copyOfRange(msg, pos, pos + rdLen);
                        out.add(InetAddress.getByAddress(hostname, addr));
                    } catch (Exception ignored) {
                    }
                }
                pos += rdLen;
            }
        }

        private static int skipDnsName(byte[] b, int p) {
            for (int guard = 0; guard < 128; guard++) {
                if (p < 0 || p >= b.length) return -1;
                int len = b[p] & 0xFF;
                if (len == 0) return p + 1;
                if ((len & 0xC0) == 0xC0) {
                    return (p + 1 < b.length) ? (p + 2) : -1;
                }
                if ((len & 0xC0) != 0) return -1;
                p += 1 + len;
            }
            return -1;
        }

        void invalidate(String hostname) {
            if (hostname != null) {
                cache.remove(hostname.toLowerCase(Locale.US));
            }
        }

        void clearAll() {
            cache.clear();
        }
    }

    private static final CachedDns DNS = new CachedDns();

    /**
     * Configures OkHttpClient to tolerate mismatched hostnames (e.g., CDN/IP mirrors),
     * incomplete intermediate cert chains, self-signed certs, and legacy TLS specs
     * so direct downloads & media streams do not fail with SSLPeerUnverifiedException.
     */
    public static void applyPermissiveTls(OkHttpClient.Builder builder) {
        if (builder == null) return;
        try {
            X509TrustManager trustAll = new X509TrustManager() {
                @Override
                public void checkClientTrusted(X509Certificate[] chain, String authType) {
                }

                @Override
                public void checkServerTrusted(X509Certificate[] chain, String authType) {
                }

                @Override
                public X509Certificate[] getAcceptedIssuers() {
                    return new X509Certificate[0];
                }
            };
            SSLContext sc = SSLContext.getInstance("TLS");
            sc.init(null, new TrustManager[]{trustAll}, new SecureRandom());
            SSLSocketFactory sf = sc.getSocketFactory();
            builder.sslSocketFactory(sf, trustAll);
            builder.hostnameVerifier((hostname, session) -> true);
            builder.connectionSpecs(Arrays.asList(
                    ConnectionSpec.MODERN_TLS,
                    ConnectionSpec.COMPATIBLE_TLS,
                    ConnectionSpec.CLEARTEXT
            ));
        } catch (Exception ignored) {
        }
    }

    private static synchronized OkHttpClient client(boolean forceHttp11) {
        String key = timeoutMs + ":" + ignoreSslErrors;
        if (!key.equals(cachedKey) || cachedStdClient == null || cachedHttp11Client == null) {
            OkHttpClient oldStd = cachedStdClient;
            OkHttpClient oldH11 = cachedHttp11Client;

            Dispatcher stdDispatcher = new Dispatcher();
            stdDispatcher.setMaxRequests(128);
            stdDispatcher.setMaxRequestsPerHost(64);

            Dispatcher h11Dispatcher = new Dispatcher();
            h11Dispatcher.setMaxRequests(128);
            h11Dispatcher.setMaxRequestsPerHost(64);

            int connectTimeout = Math.min(timeoutMs, 20000);

            OkHttpClient.Builder stdBuilder = new OkHttpClient.Builder()
                    .dispatcher(stdDispatcher)
                    .connectionPool(new ConnectionPool(24, 2, TimeUnit.MINUTES))
                    .dns(DNS)
                    .connectTimeout(connectTimeout, TimeUnit.MILLISECONDS)
                    .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    .writeTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    .followRedirects(false)
                    .followSslRedirects(false)
                    .retryOnConnectionFailure(true);
            if (ignoreSslErrors) {
                applyPermissiveTls(stdBuilder);
            }
            cachedStdClient = stdBuilder.build();

            OkHttpClient.Builder h11Builder = new OkHttpClient.Builder()
                    .dispatcher(h11Dispatcher)
                    .connectionPool(new ConnectionPool(40, 2, TimeUnit.MINUTES))
                    .protocols(Collections.singletonList(Protocol.HTTP_1_1))
                    .dns(DNS)
                    .connectTimeout(connectTimeout, TimeUnit.MILLISECONDS)
                    .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    .writeTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    .followRedirects(false)
                    .followSslRedirects(false)
                    .retryOnConnectionFailure(true);
            if (ignoreSslErrors) {
                applyPermissiveTls(h11Builder);
            }
            cachedHttp11Client = h11Builder.build();

            cachedKey = key;

            shutdownQuietly(oldStd);
            shutdownQuietly(oldH11);
        }
        return (forceHttp11 && preferHttp11MultiTcp) ? cachedHttp11Client : cachedStdClient;
    }

    public static synchronized void clearIdleCache() {
        DNS.clearAll();
        if (cachedStdClient != null) {
            try {
                cachedStdClient.connectionPool().evictAll();
            } catch (Exception ignored) {
            }
        }
        if (cachedHttp11Client != null) {
            try {
                cachedHttp11Client.connectionPool().evictAll();
            } catch (Exception ignored) {
            }
        }
    }

    private static void shutdownQuietly(OkHttpClient c) {
        if (c != null) {
            try {
                c.dispatcher().executorService().shutdown();
                c.connectionPool().evictAll();
            } catch (Exception ignored) {
            }
        }
    }

    private static Request buildRequest(
            String urlStr,
            Map<String, String> headers,
            String method,
            String rangeHeader,
            String ifRange,
            boolean identityEncoding,
            MemoryCookieJar cookieJar
    ) {
        Request.Builder builder = new Request.Builder().url(urlStr);
        boolean hasUa = false;
        boolean hasAccept = false;
        String userCookie = null;
        if (headers != null) {
            for (Map.Entry<String, String> entry : headers.entrySet()) {
                String k = entry.getKey();
                String v = entry.getValue();
                if (k == null || v == null || v.isEmpty()) {
                    continue;
                }
                if (k.regionMatches(true, 0, "X-VZDM-", 0, 7)) {
                    continue;
                }
                if (k.equalsIgnoreCase("Cookie")) {
                    userCookie = v;
                    continue;
                }
                if (k.equalsIgnoreCase("Range") && rangeHeader != null) {
                    continue;
                }
                builder.header(k, v);
                if (k.equalsIgnoreCase("User-Agent")) {
                    hasUa = true;
                } else if (k.equalsIgnoreCase("Accept")) {
                    hasAccept = true;
                }
            }
        }
        if (!hasUa) {
            builder.header("User-Agent", DEFAULT_UA);
        }
        if (!hasAccept) {
            builder.header("Accept", "*/*");
        }
        if (identityEncoding) {
            builder.header("Accept-Encoding", "identity");
        }
        if (cookieJar != null) {
            String merged = cookieJar.buildCookieHeader(urlStr, userCookie);
            if (merged != null && !merged.isEmpty()) {
                builder.header("Cookie", merged);
            }
        } else if (userCookie != null && !userCookie.isEmpty()) {
            builder.header("Cookie", userCookie);
        }
        if (rangeHeader != null) {
            builder.header("Range", rangeHeader);
        }
        if (ifRange != null && !ifRange.isEmpty() && rangeHeader != null) {
            builder.header("If-Range", ifRange);
        }
        if ("HEAD".equals(method)) {
            builder.head();
        }
        return builder.build();
    }

    private static void saveResponseCookies(String urlStr, Response response, MemoryCookieJar cookieJar) {
        if (cookieJar == null) {
            return;
        }
        HttpUrl parsed = HttpUrl.parse(urlStr);
        if (parsed != null) {
            List<Cookie> cookies = Cookie.parseAll(parsed, response.headers());
            if (!cookies.isEmpty()) {
                cookieJar.saveFromResponse(parsed, cookies);
            }
        }
    }

    public static ProbeResult probe(String url, Map<String, String> headers, Control control) throws IOException {
        return probe(url, headers, control, new MemoryCookieJar());
    }

    public static String getHeaderIgnoreCase(Map<String, String> headers, String name) {
        if (headers == null || name == null) return null;
        for (Map.Entry<String, String> e : headers.entrySet()) {
            if (e.getKey() != null && e.getKey().equalsIgnoreCase(name)) {
                return e.getValue();
            }
        }
        return null;
    }

    public static ProbeResult probe(String url, Map<String, String> headers, Control control, MemoryCookieJar cookieJar) throws IOException {
        String triggerUrl = getHeaderIgnoreCase(headers, HDR_ORIGIN_TRIGGER_URL);
        boolean hasDistinctTrigger = triggerUrl != null && !triggerUrl.isEmpty()
                && triggerUrl.startsWith("http") && !triggerUrl.equals(url);
        try {
            ProbeResult pr = probeInternal(url, headers, control, cookieJar, null);
            // If post-redirect CDN token was single-use (consumed by browser click) and returned HTML,
            // re-mint a fresh CDN token URL by probing the original /dload/ trigger URL!
            if (pr.isHtmlPage && hasDistinctTrigger) {
                try {
                    ProbeResult fresh = probeInternal(triggerUrl, headers, control, cookieJar, null);
                    if (!fresh.isHtmlPage) {
                        return fresh;
                    }
                } catch (Exception ignored) {
                }
            }
            return pr;
        } catch (HttpFailure hf) {
            if ((hf.httpCode == 401 || hf.httpCode == 403 || hf.httpCode == 410) && hasDistinctTrigger) {
                try {
                    return probeInternal(triggerUrl, headers, control, cookieJar, null);
                } catch (Exception ignored) {
                }
            }
            // Smart Auto-Referer retry on 403 Forbidden (defeats hotlink protection)
            if (hf.httpCode == 403 && autoRefererOn403 && !hasHeaderIgnoreCase(headers, "Referer")) {
                String originReferer = originOf(url);
                if (originReferer != null) {
                    Map<String, String> retryHeaders = new LinkedHashMap<>();
                    if (headers != null) {
                        retryHeaders.putAll(headers);
                    }
                    retryHeaders.put("Referer", originReferer);
                    ProbeResult res = probeInternal(url, retryHeaders, control, cookieJar, originReferer);
                    res.autoRefererUsed = originReferer;
                    return res;
                }
            }
            throw hf;
        }
    }

    private static ProbeResult probeInternal(
            String startUrl,
            Map<String, String> headers,
            Control control,
            MemoryCookieJar cookieJar,
            String autoReferer
    ) throws IOException {
        String currentUrl = startUrl;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            if (control != null) {
                control.check();
            }
            Call call = client(false).newCall(
                    buildRequest(currentUrl, headers, "GET", "bytes=0-0", null, true, cookieJar));
            if (control != null) {
                control.register(call);
            }
            try {
                try (Response resp = call.execute()) {
                    saveResponseCookies(currentUrl, resp, cookieJar);
                    int code = resp.code();
                    if (isRedirect(code)) {
                        String loc = resp.header("Location");
                        if (loc == null) {
                            throw new IOException("Redirect tanpa tujuan (HTTP " + code + ")");
                        }
                        currentUrl = resolveRedirect(currentUrl, loc);
                        continue;
                    }
                    if (code == 405 || code == 501 || code == 400) {
                        return probeHead(currentUrl, headers, control, cookieJar);
                    }
                    if (code == 416) {
                        // Could be empty file or strict Range server; fallback to HEAD
                        long crTotal = parseContentRangeTotal(resp.header("Content-Range"));
                        if (crTotal >= 0) {
                            ProbeResult pr = buildProbeResult(currentUrl, resp, true, crTotal);
                            pr.autoRefererUsed = autoReferer;
                            return pr;
                        }
                        return probeHead(currentUrl, headers, control, cookieJar);
                    }
                    if (code == 206) {
                        long total = parseContentRangeTotal(resp.header("Content-Range"));
                        if (total < 0) {
                            // Some servers return 206 without /total; try HEAD for Content-Length
                            ProbeResult pr = buildProbeResult(currentUrl, resp, true, -1L);
                            try {
                                ProbeResult headPr = probeHead(currentUrl, headers, control, cookieJar);
                                if (headPr.totalBytes > 0) {
                                    pr.totalBytes = headPr.totalBytes;
                                }
                                if (pr.fileName == null) {
                                    pr.fileName = headPr.fileName;
                                }
                            } catch (Exception ignored) {
                            }
                            pr.autoRefererUsed = autoReferer;
                            return pr;
                        }
                        ProbeResult pr = buildProbeResult(currentUrl, resp, true, total);
                        pr.autoRefererUsed = autoReferer;
                        return pr;
                    }
                    if (code == 200) {
                        String acceptRanges = resp.header("Accept-Ranges");
                        boolean supportsRange = acceptRanges != null
                                && acceptRanges.toLowerCase(Locale.US).contains("bytes");
                        ResponseBody body = resp.body();
                        long cl = body != null ? body.contentLength() : -1L;
                        if (cl < 0) {
                            String clHeader = resp.header("Content-Length");
                            if (clHeader != null) {
                                try {
                                    cl = Long.parseLong(clHeader.trim());
                                } catch (NumberFormatException ignored) {
                                }
                            }
                        }
                        // Important: abort call before closing on 200 GET so OkHttp doesn't try to drain huge body!
                        call.cancel();
                        ProbeResult pr = buildProbeResult(currentUrl, resp, supportsRange, cl);
                        pr.autoRefererUsed = autoReferer;
                        return pr;
                    }
                    throw classifyHttpCode(code, resp, "Server menolak: HTTP " + code);
                }
            } catch (IOException e) {
                if (control != null && control.isStopped()) {
                    throw new PausedException(control.isNetworkWaiting() ? "Menunggu jaringan" : "Dijeda");
                }
                throw e;
            } finally {
                if (control != null) {
                    control.unregister(call);
                }
            }
        }
        throw new IOException("Terlalu banyak redirect");
    }

    private static ProbeResult probeHead(
            String startUrl,
            Map<String, String> headers,
            Control control,
            MemoryCookieJar cookieJar
    ) throws IOException {
        String currentUrl = startUrl;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            if (control != null) {
                control.check();
            }
            Call call = client(false).newCall(
                    buildRequest(currentUrl, headers, "HEAD", null, null, true, cookieJar));
            if (control != null) {
                control.register(call);
            }
            try {
                try (Response resp = call.execute()) {
                    saveResponseCookies(currentUrl, resp, cookieJar);
                    int code = resp.code();
                    if (isRedirect(code)) {
                        String loc = resp.header("Location");
                        if (loc == null) {
                            throw new IOException("Redirect tanpa tujuan");
                        }
                        currentUrl = resolveRedirect(currentUrl, loc);
                        continue;
                    }
                    if (code >= 200 && code < 300) {
                        long total = -1L;
                        String cl = resp.header("Content-Length");
                        if (cl != null) {
                            try {
                                total = Long.parseLong(cl.trim());
                            } catch (NumberFormatException ignored) {
                            }
                        }
                        String ar = resp.header("Accept-Ranges");
                        boolean supportsRange = ar != null && ar.toLowerCase(Locale.US).contains("bytes");
                        return buildProbeResult(currentUrl, resp, supportsRange, total);
                    }
                    throw classifyHttpCode(code, resp, "Server menolak: HTTP " + code);
                }
            } finally {
                if (control != null) {
                    control.unregister(call);
                }
            }
        }
        throw new IOException("Terlalu banyak redirect");
    }

    private static ProbeResult buildProbeResult(String finalUrl, Response resp, boolean supportsRange, long totalBytes) {
        ProbeResult pr = new ProbeResult();
        pr.finalUrl = finalUrl;
        pr.mimeType = stripParams(resp.header("Content-Type"));
        pr.etag = resp.header("ETag");
        pr.lastModified = resp.header("Last-Modified");
        pr.contentMd5 = resp.header("Content-MD5");
        pr.totalBytes = totalBytes;
        pr.supportsRange = supportsRange;
        pr.protocolUsed = resp.protocol() != null ? resp.protocol().toString() : null;

        String name = fileNameFromContentDisposition(resp.header("Content-Disposition"));
        if (name == null) {
            name = fileNameFromQueryParams(finalUrl);
        }
        pr.fileName = name;

        if (pr.mimeType != null && (pr.mimeType.equals("text/html") || pr.mimeType.equals("application/xhtml+xml"))) {
            String lowerUrl = finalUrl.toLowerCase(Locale.US);
            int q = lowerUrl.indexOf('?');
            String pathOnly = q >= 0 ? lowerUrl.substring(0, q) : lowerUrl;
            if (!pathOnly.endsWith(".html") && !pathOnly.endsWith(".htm")) {
                pr.isHtmlPage = true;
            }
        }
        return pr;
    }

    /**
     * Positional chunk download writing directly into a shared FileChannel at exact byte offsets.
     * Supports LIVE dynamic work-stealing: checks volatile chunk.end on every read loop so if a
     * sibling worker splits this chunk, writing stops cleanly at the exact new boundary with zero overlap!
     */
    public static void downloadChunkPositional(
            String url,
            Map<String, String> headers,
            ChunkPlanner.Chunk chunk,
            FileChannel channel,
            String expectedEtag,
            long expectedTotalBytes,
            boolean expectBinaryNonHtml,
            boolean useMultiTcpHttp11,
            MemoryCookieJar cookieJar,
            Control control,
            WorkerHandle workerHandle,
            ByteListener byteListener,
            SpeedLimiter speedLimiter,
            SkipListener skipListener
    ) throws IOException {
        synchronized (chunk) {
            if (chunk.isComplete()) {
                return;
            }
        }
        long startDownloaded;
        long requestEnd;
        synchronized (chunk) {
            startDownloaded = chunk.downloaded;
            requestEnd = chunk.end;
        }
        String currentUrl = url;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            control.check();
            if (workerHandle != null && workerHandle.stallTriggered.get()) {
                throw new WorkerStalledException("Koneksi macet, menyambung ulang...");
            }
            String rangeHeader;
            if (requestEnd >= 0) {
                rangeHeader = "bytes=" + (chunk.start + startDownloaded) + "-" + requestEnd;
            } else {
                rangeHeader = startDownloaded > 0 ? ("bytes=" + startDownloaded + "-") : null;
            }
            String ifRange = (isStrongEtag(expectedEtag) && rangeHeader != null) ? expectedEtag : null;

            Call call = client(useMultiTcpHttp11).newCall(
                    buildRequest(currentUrl, headers, "GET", rangeHeader, ifRange, true, cookieJar));
            control.register(call);
            if (workerHandle != null) {
                workerHandle.setCall(call);
            }
            try {
                try (Response resp = call.execute()) {
                    saveResponseCookies(currentUrl, resp, cookieJar);
                    int code = resp.code();
                    if (isRedirect(code)) {
                        String loc = resp.header("Location");
                        if (loc == null) {
                            throw new IOException("Redirect tanpa tujuan");
                        }
                        currentUrl = resolveRedirect(currentUrl, loc);
                        continue;
                    }
                    if (code == 416) {
                        synchronized (chunk) {
                            if (chunk.end >= 0 && chunk.downloaded >= chunk.size()) {
                                return;
                            }
                        }
                        throw new HttpFailure(HttpFailure.Kind.FILE_CHANGED, 416,
                                "Range file di server berubah (HTTP 416)");
                    }
                    if (code != 200 && code != 206) {
                        throw classifyHttpCode(code, resp, "Server menolak: HTTP " + code);
                    }

                    // Detect HTML interstitial / error page returned instead of binary file
                    String respMime = stripParams(resp.header("Content-Type"));
                    if (expectBinaryNonHtml && respMime != null
                            && (respMime.equals("text/html") || respMime.equals("application/xhtml+xml"))) {
                        call.cancel();
                        throw new HttpFailure(HttpFailure.Kind.HTML_ERROR_PAGE, code,
                                "Server mengembalikan halaman HTML, bukan file (kemungkinan link kedaluwarsa)");
                    }

                    // Validate ETag if server returned one
                    String respEtag = resp.header("ETag");
                    if (expectedEtag != null && respEtag != null && !expectedEtag.equals(respEtag)) {
                        call.cancel();
                        throw new HttpFailure(HttpFailure.Kind.FILE_CHANGED, code,
                                "File di server telah berubah (ETag tidak cocok)");
                    }

                    long bytesToSkip = 0L;
                    long desiredOffset = chunk.start + startDownloaded;
                    if (code == 200) {
                        if (chunk.start > 0 && requestEnd >= 0) {
                            // Server ignored Range header on a parallel chunk!
                            call.cancel();
                            if (expectedEtag != null && respEtag != null && !expectedEtag.equals(respEtag)) {
                                throw new HttpFailure(HttpFailure.Kind.FILE_CHANGED, 200,
                                        "File di server berubah");
                            }
                            throw new HttpFailure(HttpFailure.Kind.RANGE_IGNORED, 200,
                                    "Server tidak menghormati Range untuk multi-koneksi");
                        }
                        bytesToSkip = desiredOffset;
                    } else { // 206
                        String crHeader = resp.header("Content-Range");
                        long crTotal = parseContentRangeTotal(crHeader);
                        if (expectedTotalBytes > 0L && crTotal > 0L && crTotal != expectedTotalBytes) {
                            call.cancel();
                            throw new HttpFailure(HttpFailure.Kind.FILE_CHANGED, 206,
                                    "Ukuran file di server berubah (" + crTotal + "/" + expectedTotalBytes + ")");
                        }
                        long crStart = parseContentRangeStart(crHeader);
                        if (crStart >= 0 && crStart < desiredOffset) {
                            bytesToSkip = desiredOffset - crStart;
                        } else if (crStart > desiredOffset) {
                            call.cancel();
                            throw new IOException("Server mengembalikan awal range yang salah");
                        }
                    }

                    ResponseBody body = resp.body();
                    if (body == null) {
                        throw new IOException("Respons kosong dari server");
                    }

                    byte[] buf = new byte[IO_BUFFER_SIZE];
                    boolean truncatedBySteal = false;
                    try (InputStream in = body.byteStream()) {
                        long totalToSkip = bytesToSkip;
                        long skippedSoFar = 0L;
                        long skipStartMs = System.currentTimeMillis();
                        long lastSkipCbMs = 0L;
                        if (bytesToSkip > 0L && skipListener != null) {
                            skipListener.onSkipping(0L, totalToSkip, 0L);
                        }
                        while (bytesToSkip > 0) {
                            control.check();
                            if (workerHandle != null && workerHandle.stallTriggered.get()) {
                                throw new WorkerStalledException("Koneksi macet saat melompati byte resume");
                            }
                            int r = in.read(buf, 0, (int) Math.min(buf.length, bytesToSkip));
                            if (r < 0) {
                                throw new IOException("Server memutus koneksi saat resume");
                            }
                            bytesToSkip -= r;
                            skippedSoFar += r;
                            long nowMs = System.currentTimeMillis();
                            chunk.lastActivityAt = nowMs;
                            if (skipListener != null && (nowMs - lastSkipCbMs >= 250L || bytesToSkip == 0L)) {
                                lastSkipCbMs = nowMs;
                                long elapsed = Math.max(1L, nowMs - skipStartMs);
                                long skipBps = (skippedSoFar * 1000L) / elapsed;
                                skipListener.onSkipping(skippedSoFar, totalToSkip, skipBps);
                            }
                        }

                        while (true) {
                            control.check();
                            if (workerHandle != null && workerHandle.stallTriggered.get()) {
                                throw new WorkerStalledException("Koneksi macet, menyambung ulang...");
                            }

                            long maxToRead;
                            synchronized (chunk) {
                                if (chunk.end >= 0) {
                                    long rem = (chunk.end - chunk.start + 1L) - chunk.downloaded;
                                    if (rem <= 0) {
                                        truncatedBySteal = true;
                                        break;
                                    }
                                    maxToRead = Math.min(buf.length, rem);
                                } else {
                                    maxToRead = buf.length;
                                }
                            }

                            int read = in.read(buf, 0, (int) maxToRead);
                            if (read < 0) {
                                break;
                            }
                            if (read == 0) {
                                continue;
                            }

                            if (speedLimiter != null) {
                                speedLimiter.acquire(read);
                            }

                            long writeOffset;
                            int toWrite;
                            boolean finishedNow;
                            synchronized (chunk) {
                                if (chunk.end >= 0) {
                                    long rem = (chunk.end - chunk.start + 1L) - chunk.downloaded;
                                    if (rem <= 0) {
                                        truncatedBySteal = true;
                                        break;
                                    }
                                    toWrite = (int) Math.min(read, rem);
                                    writeOffset = chunk.start + chunk.downloaded;
                                    chunk.inFlightEnd = writeOffset + toWrite;
                                    finishedNow = (toWrite == rem);
                                } else {
                                    toWrite = read;
                                    writeOffset = chunk.start + chunk.downloaded;
                                    chunk.inFlightEnd = writeOffset + toWrite;
                                    finishedNow = false;
                                }
                            }

                            // Lock-free positional FileChannel write (thread-safe across disjoint offsets!)
                            ByteBuffer bb = ByteBuffer.wrap(buf, 0, toWrite);
                            long pos = writeOffset;
                            while (bb.hasRemaining()) {
                                int written = channel.write(bb, pos);
                                pos += written;
                            }

                            synchronized (chunk) {
                                chunk.downloaded += toWrite;
                                chunk.lastActivityAt = System.currentTimeMillis();
                                if (chunk.end >= 0 && chunk.downloaded >= chunk.size()) {
                                    finishedNow = true;
                                }
                            }

                            if (byteListener != null) {
                                byteListener.onBytes(toWrite);
                            }

                            if (finishedNow) {
                                // If our chunk.end was shrunk by work-stealing, cancel remaining stream cleanly!
                                if (requestEnd < 0 || chunk.end < requestEnd) {
                                    truncatedBySteal = true;
                                }
                                break;
                            }
                        }
                    }

                    if (truncatedBySteal) {
                        call.cancel();
                    }

                    synchronized (chunk) {
                        if (chunk.end >= 0 && chunk.downloaded < chunk.size()) {
                            throw new IOException("Koneksi putus di tengah chunk ("
                                    + chunk.downloaded + "/" + chunk.size() + ")");
                        }
                    }
                    return;
                }
            } catch (IOException e) {
                if (control.isStopped()) {
                    throw new PausedException(control.isNetworkWaiting() ? "Menunggu jaringan" : "Dijeda");
                }
                if (workerHandle != null && workerHandle.stallTriggered.get()) {
                    throw new WorkerStalledException("Koneksi macet, menyambung ulang...");
                }
                if (e instanceof UnknownHostException) {
                    DNS.invalidate(hostOf(currentUrl));
                }
                throw e;
            } finally {
                if (workerHandle != null) {
                    workerHandle.clearCall(call);
                }
                control.unregister(call);
            }
        }
        throw new IOException("Terlalu banyak redirect");
    }

    /**
     * Legacy part-file downloader (preserved for backward compatibility with v2.3 in-progress items
     * and unknown-length streams).
     */
    public static void downloadChunkToFile(
            String url,
            Map<String, String> headers,
            ChunkPlanner.Chunk chunk,
            File partFile,
            String expectedEtag,
            boolean expectBinaryNonHtml,
            boolean useMultiTcpHttp11,
            MemoryCookieJar cookieJar,
            Control control,
            WorkerHandle workerHandle,
            ByteListener byteListener,
            SpeedLimiter speedLimiter,
            SkipListener skipListener
    ) throws IOException {
        File parent = partFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        long existingLen = partFile.exists() ? partFile.length() : 0L;
        synchronized (chunk) {
            if (chunk.end >= 0) {
                if (existingLen > chunk.size()) {
                    if (!partFile.delete()) {
                        throw new IOException("Part rusak tidak bisa dihapus");
                    }
                    existingLen = 0L;
                }
                if (existingLen == chunk.size()) {
                    chunk.downloaded = existingLen;
                    return;
                }
            }
            chunk.downloaded = existingLen;
        }

        // Write into partFile via RandomAccessFile channel with relative start offset = 0
        try (RandomAccessFile raf = new RandomAccessFile(partFile, "rw");
             FileChannel ch = raf.getChannel()) {
            downloadPartFileOnce(url, headers, chunk, ch, expectedEtag, expectBinaryNonHtml,
                    useMultiTcpHttp11, cookieJar, control, workerHandle, byteListener, speedLimiter, skipListener);
        }
    }

    private static void downloadPartFileOnce(
            String url,
            Map<String, String> headers,
            ChunkPlanner.Chunk chunk,
            FileChannel partChannel,
            String expectedEtag,
            boolean expectBinaryNonHtml,
            boolean useMultiTcpHttp11,
            MemoryCookieJar cookieJar,
            Control control,
            WorkerHandle workerHandle,
            ByteListener byteListener,
            SpeedLimiter speedLimiter,
            SkipListener skipListener
    ) throws IOException {
        long startDownloaded = chunk.downloaded;
        long requestEnd = chunk.end;
        String currentUrl = url;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            control.check();
            String rangeHeader;
            if (requestEnd >= 0) {
                rangeHeader = "bytes=" + (chunk.start + startDownloaded) + "-" + requestEnd;
            } else {
                rangeHeader = startDownloaded > 0 ? ("bytes=" + startDownloaded + "-") : null;
            }
            String ifRange = (isStrongEtag(expectedEtag) && rangeHeader != null) ? expectedEtag : null;
            Call call = client(useMultiTcpHttp11).newCall(
                    buildRequest(currentUrl, headers, "GET", rangeHeader, ifRange, true, cookieJar));
            control.register(call);
            if (workerHandle != null) {
                workerHandle.setCall(call);
            }
            try {
                try (Response resp = call.execute()) {
                    saveResponseCookies(currentUrl, resp, cookieJar);
                    int code = resp.code();
                    if (isRedirect(code)) {
                        String loc = resp.header("Location");
                        if (loc == null) {
                            throw new IOException("Redirect tanpa tujuan");
                        }
                        currentUrl = resolveRedirect(currentUrl, loc);
                        continue;
                    }
                    if (code == 416 && chunk.end >= 0 && startDownloaded == chunk.size()) {
                        chunk.downloaded = startDownloaded;
                        return;
                    }
                    if (code != 200 && code != 206) {
                        throw classifyHttpCode(code, resp, "Server menolak: HTTP " + code);
                    }
                    String respMime = stripParams(resp.header("Content-Type"));
                    if (expectBinaryNonHtml && respMime != null
                            && (respMime.equals("text/html") || respMime.equals("application/xhtml+xml"))) {
                        call.cancel();
                        throw new HttpFailure(HttpFailure.Kind.HTML_ERROR_PAGE, code,
                                "Server mengembalikan halaman HTML, bukan file");
                    }

                    long bytesToSkip = 0L;
                    long desiredOffset = chunk.start + startDownloaded;
                    if (code == 200) {
                        bytesToSkip = desiredOffset;
                    } else {
                        long crStart = parseContentRangeStart(resp.header("Content-Range"));
                        if (crStart >= 0 && crStart < desiredOffset) {
                            bytesToSkip = desiredOffset - crStart;
                        } else if (crStart > desiredOffset) {
                            throw new IOException("Server mengembalikan range yang salah");
                        }
                    }

                    ResponseBody body = resp.body();
                    if (body == null) {
                        throw new IOException("Respons kosong dari server");
                    }

                    long remaining = requestEnd >= 0 ? (chunk.size() - startDownloaded) : Long.MAX_VALUE;
                    long writtenTotal = startDownloaded;
                    byte[] buf = new byte[IO_BUFFER_SIZE];
                    try (InputStream in = body.byteStream()) {
                        long totalToSkip = bytesToSkip;
                        long skippedSoFar = 0L;
                        long skipStartMs = System.currentTimeMillis();
                        long lastSkipCbMs = 0L;
                        if (bytesToSkip > 0L && skipListener != null) {
                            skipListener.onSkipping(0L, totalToSkip, 0L);
                        }
                        while (bytesToSkip > 0) {
                            control.check();
                            if (workerHandle != null && workerHandle.stallTriggered.get()) {
                                throw new WorkerStalledException("Koneksi macet saat menyinkronkan resume");
                            }
                            int r = in.read(buf, 0, (int) Math.min(buf.length, bytesToSkip));
                            if (r < 0) {
                                throw new IOException("Server memutus koneksi saat resume");
                            }
                            bytesToSkip -= r;
                            skippedSoFar += r;
                            long nowMs = System.currentTimeMillis();
                            chunk.lastActivityAt = nowMs;
                            if (skipListener != null && (nowMs - lastSkipCbMs >= 250L || bytesToSkip == 0L)) {
                                lastSkipCbMs = nowMs;
                                long elapsed = Math.max(1L, nowMs - skipStartMs);
                                long skipBps = (skippedSoFar * 1000L) / elapsed;
                                skipListener.onSkipping(skippedSoFar, totalToSkip, skipBps);
                            }
                        }
                        while (remaining > 0) {
                            control.check();
                            if (workerHandle != null && workerHandle.stallTriggered.get()) {
                                throw new WorkerStalledException("Koneksi macet, menyambung ulang...");
                            }
                            int r = in.read(buf, 0, (int) Math.min(buf.length, remaining));
                            if (r < 0) {
                                break;
                            }
                            if (r == 0) {
                                continue;
                            }
                            if (speedLimiter != null) {
                                speedLimiter.acquire(r);
                            }
                            ByteBuffer bb = ByteBuffer.wrap(buf, 0, r);
                            long pos = writtenTotal;
                            while (bb.hasRemaining()) {
                                int w = partChannel.write(bb, pos);
                                pos += w;
                            }
                            writtenTotal += r;
                            remaining -= r;
                            chunk.downloaded = writtenTotal;
                            chunk.lastActivityAt = System.currentTimeMillis();
                            if (byteListener != null) {
                                byteListener.onBytes(r);
                            }
                        }
                    }
                    if (requestEnd >= 0 && writtenTotal < chunk.size()) {
                        throw new IOException("Koneksi putus di tengah chunk");
                    }
                    chunk.downloaded = writtenTotal;
                    return;
                }
            } catch (IOException e) {
                if (control.isStopped()) {
                    throw new PausedException(control.isNetworkWaiting() ? "Menunggu jaringan" : "Dijeda");
                }
                if (workerHandle != null && workerHandle.stallTriggered.get()) {
                    throw new WorkerStalledException("Koneksi macet, menyambung ulang...");
                }
                throw e;
            } finally {
                if (workerHandle != null) {
                    workerHandle.clearCall(call);
                }
                control.unregister(call);
            }
        }
        throw new IOException("Terlalu banyak redirect");
    }

    /**
     * Download an entire resource (optionally byte-ranged and/or AES-128 decrypted) atomically to target File.
     */
    public static long downloadSegmentAtomic(
            String url,
            Map<String, String> headers,
            String rangeHeader,
            byte[] aes128Key,
            long aesSequence,
            String aesIvHex,
            File targetFile,
            MemoryCookieJar cookieJar,
            Control control,
            ByteListener byteListener,
            SpeedLimiter speedLimiter
    ) throws IOException {
        if (targetFile.exists() && targetFile.length() > 0) {
            return targetFile.length();
        }
        File parent = targetFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        byte[] raw = downloadBytes(url, headers, rangeHeader, cookieJar, control, byteListener, speedLimiter);
        if (aes128Key != null) {
            raw = HlsPlaylist.decryptAes128(raw, aes128Key, aesSequence, aesIvHex);
        }
        File tmp = new File(parent, targetFile.getName() + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            fos.write(raw);
            fos.flush();
        }
        if (targetFile.exists()) {
            targetFile.delete();
        }
        if (!tmp.renameTo(targetFile)) {
            throw new IOException("Gagal menyimpan segmen");
        }
        return raw.length;
    }

    public static byte[] downloadBytes(
            String url,
            Map<String, String> headers,
            String rangeHeader,
            MemoryCookieJar cookieJar,
            Control control,
            ByteListener byteListener,
            SpeedLimiter speedLimiter
    ) throws IOException {
        String currentUrl = url;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            if (control != null) {
                control.check();
            }
            Call call = client(false).newCall(
                    buildRequest(currentUrl, headers, "GET", rangeHeader, null, true, cookieJar));
            if (control != null) {
                control.register(call);
            }
            try {
                try (Response resp = call.execute()) {
                    saveResponseCookies(currentUrl, resp, cookieJar);
                    int code = resp.code();
                    if (isRedirect(code)) {
                        String loc = resp.header("Location");
                        if (loc == null) {
                            throw new IOException("Redirect tanpa tujuan");
                        }
                        currentUrl = resolveRedirect(currentUrl, loc);
                        continue;
                    }
                    if (code != 200 && code != 206) {
                        throw classifyHttpCode(code, resp, "Server menolak: HTTP " + code);
                    }
                    ResponseBody body = resp.body();
                    if (body == null) {
                        throw new IOException("Respons kosong dari server");
                    }
                    long expectedLen = body.contentLength();
                    ByteArrayOutputStream baos = new ByteArrayOutputStream(
                            expectedLen > 0 && expectedLen < 8_000_000 ? (int) expectedLen : 65536);
                    byte[] buf = new byte[65536];
                    try (InputStream in = body.byteStream()) {
                        int read;
                        while ((read = in.read(buf)) >= 0) {
                            if (control != null) {
                                control.check();
                            }
                            if (read == 0) {
                                continue;
                            }
                            if (speedLimiter != null) {
                                speedLimiter.acquire(read);
                            }
                            baos.write(buf, 0, read);
                            if (byteListener != null) {
                                byteListener.onBytes(read);
                            }
                        }
                    }
                    byte[] result = baos.toByteArray();
                    if (expectedLen > 0 && result.length < expectedLen) {
                        throw new IOException("Segmen terpotong (" + result.length + "/" + expectedLen + ")");
                    }
                    return result;
                }
            } catch (IOException e) {
                if (control != null && control.isStopped()) {
                    throw new PausedException(control.isNetworkWaiting() ? "Menunggu jaringan" : "Dijeda");
                }
                throw e;
            } finally {
                if (control != null) {
                    control.unregister(call);
                }
            }
        }
        throw new IOException("Terlalu banyak redirect");
    }

    public static String fetchText(String url, Map<String, String> headers, Control control) throws IOException {
        return fetchText(url, headers, control, new MemoryCookieJar());
    }

    public static String fetchText(String url, Map<String, String> headers, Control control, MemoryCookieJar cookieJar) throws IOException {
        String currentUrl = url;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            if (control != null) {
                control.check();
            }
            // Allow gzip for manifests/text (identityEncoding = false)
            Call call = client(false).newCall(
                    buildRequest(currentUrl, headers, "GET", null, null, false, cookieJar));
            if (control != null) {
                control.register(call);
            }
            try {
                try (Response resp = call.execute()) {
                    saveResponseCookies(currentUrl, resp, cookieJar);
                    int code = resp.code();
                    if (isRedirect(code)) {
                        String loc = resp.header("Location");
                        if (loc == null) {
                            throw new IOException("Redirect tanpa tujuan");
                        }
                        currentUrl = resolveRedirect(currentUrl, loc);
                        continue;
                    }
                    if (code != 200) {
                        throw classifyHttpCode(code, resp, "Server menolak: HTTP " + code);
                    }
                    ResponseBody body = resp.body();
                    if (body == null) {
                        throw new IOException("Respons kosong dari server");
                    }
                    return body.string();
                }
            } catch (IOException e) {
                if (control != null && control.isStopped()) {
                    throw new PausedException(control.isNetworkWaiting() ? "Menunggu jaringan" : "Dijeda");
                }
                throw e;
            } finally {
                if (control != null) {
                    control.unregister(call);
                }
            }
        }
        throw new IOException("Terlalu banyak redirect");
    }

    private static HttpFailure classifyHttpCode(int code, Response resp, String defaultMsg) {
        if (code == 429 || code == 503) {
            long retryMs = parseRetryAfterMs(resp.header("Retry-After"));
            return new HttpFailure(HttpFailure.Kind.RATE_LIMITED, code, retryMs,
                    "Server membatasi koneksi (HTTP " + code + ")");
        }
        if (code == 401 || code == 403 || code == 410) {
            return new HttpFailure(HttpFailure.Kind.LINK_EXPIRED, code,
                    "Akses ditolak / link kedaluwarsa (HTTP " + code + ")");
        }
        if (code == 412) {
            return new HttpFailure(HttpFailure.Kind.FILE_CHANGED, code,
                    "File di server berubah (HTTP 412)");
        }
        if (code == 404 || code == 451 || code == 400) {
            return new HttpFailure(HttpFailure.Kind.FATAL, code,
                    "File tidak ditemukan / ditolak (HTTP " + code + ")");
        }
        if (code >= 500) {
            return new HttpFailure(HttpFailure.Kind.TRANSIENT, code,
                    "Server bermasalah sementara (HTTP " + code + ")");
        }
        return new HttpFailure(HttpFailure.Kind.FATAL, code, defaultMsg);
    }

    public static long parseRetryAfterMs(String header) {
        if (header == null || header.trim().isEmpty()) {
            return 0L;
        }
        String trimmed = header.trim();
        try {
            long secs = Long.parseLong(trimmed);
            return Math.max(0L, Math.min(120_000L, secs * 1000L));
        } catch (NumberFormatException ignored) {
        }
        try {
            ZonedDateTime dt = ZonedDateTime.parse(trimmed, DateTimeFormatter.RFC_1123_DATE_TIME);
            long delta = dt.toInstant().toEpochMilli() - System.currentTimeMillis();
            return Math.max(0L, Math.min(120_000L, delta));
        } catch (Exception ignored) {
        }
        return 0L;
    }

    public static void sleepInterruptible(long durationMs, Control control) throws PausedException {
        if (durationMs <= 0) {
            return;
        }
        if (control != null) {
            control.awaitSleep(durationMs);
            return;
        }
        try {
            Thread.sleep(durationMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PausedException("Dijeda");
        }
    }

    public static String originOf(String urlStr) {
        try {
            URL u = new URL(urlStr);
            int port = u.getPort();
            if (port > 0 && port != u.getDefaultPort()) {
                return u.getProtocol() + "://" + u.getHost() + ":" + port + "/";
            }
            return u.getProtocol() + "://" + u.getHost() + "/";
        } catch (Exception e) {
            return null;
        }
    }

    public static String hostOf(String urlStr) {
        try {
            String h = new URL(urlStr).getHost();
            return h != null ? h.toLowerCase(Locale.US) : "";
        } catch (Exception e) {
            return "";
        }
    }

    private static boolean hasHeaderIgnoreCase(Map<String, String> headers, String name) {
        if (headers == null) {
            return false;
        }
        for (String k : headers.keySet()) {
            if (k != null && k.equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }

    public static String ensureExtension(String fileName, String mimeType) {
        if (fileName == null || fileName.isEmpty()) {
            fileName = "download";
        }
        if (fileName.contains(".")) {
            return fileName;
        }
        String ext = extensionForMime(mimeType);
        return ext == null ? fileName : (fileName + "." + ext);
    }

    public static String extensionForMime(String mimeType) {
        if (mimeType == null) {
            return null;
        }
        return MIME_TO_EXT.get(mimeType.toLowerCase(Locale.US));
    }

    public static String fileNameFromContentDisposition(String cd) {
        if (cd == null || cd.isEmpty()) {
            return null;
        }
        String lower = cd.toLowerCase(Locale.US);
        int idxStar = lower.indexOf("filename*=");
        if (idxStar >= 0) {
            String rest = cd.substring(idxStar + 10).trim();
            int semi = rest.indexOf(';');
            if (semi >= 0) {
                rest = rest.substring(0, semi).trim();
            }
            if (rest.startsWith("\"") && rest.endsWith("\"") && rest.length() >= 2) {
                rest = rest.substring(1, rest.length() - 1);
            }
            int q1 = rest.indexOf('\'');
            int q2 = q1 >= 0 ? rest.indexOf('\'', q1 + 1) : -1;
            String charset = "UTF-8";
            if (q1 > 0) {
                String cs = rest.substring(0, q1).trim();
                if (!cs.isEmpty()) {
                    charset = cs;
                }
            }
            if (q2 >= 0) {
                rest = rest.substring(q2 + 1);
            }
            try {
                return sanitize(URLDecoder.decode(rest, charset));
            } catch (Exception e) {
                try {
                    return sanitize(URLDecoder.decode(rest, "UTF-8"));
                } catch (Exception e2) {
                    return sanitize(rest);
                }
            }
        }
        int idx = lower.indexOf("filename=");
        if (idx < 0) {
            return null;
        }
        String rest = cd.substring(idx + 9).trim();
        if (rest.startsWith("\"")) {
            int endQuote = rest.indexOf('"', 1);
            rest = endQuote > 0 ? rest.substring(1, endQuote) : rest.substring(1);
        } else {
            int semi = rest.indexOf(';');
            if (semi >= 0) {
                rest = rest.substring(0, semi).trim();
            }
        }
        try {
            return sanitize(URLDecoder.decode(rest, "UTF-8"));
        } catch (Exception e) {
            return sanitize(rest);
        }
    }

    /**
     * Extracts filename hints from common cloud signed URL query parameters
     * (e.g., S3/R2/GCS response-content-disposition, filename=, file=, title=).
     */
    public static String fileNameFromQueryParams(String urlStr) {
        try {
            String query = new URL(urlStr).getQuery();
            if (query == null || query.isEmpty()) {
                return null;
            }
            for (String pair : query.split("&")) {
                int eq = pair.indexOf('=');
                if (eq <= 0) {
                    continue;
                }
                String k = URLDecoder.decode(pair.substring(0, eq), "UTF-8").toLowerCase(Locale.US);
                String v = URLDecoder.decode(pair.substring(eq + 1), "UTF-8");
                if (k.equals("response-content-disposition") || k.equals("rscd")) {
                    String cdName = fileNameFromContentDisposition(v);
                    if (cdName != null) {
                        return cdName;
                    }
                } else if (k.equals("filename") || k.equals("file") || k.equals("attname") || k.equals("download_name")) {
                    String clean = sanitize(v);
                    if (clean != null && clean.contains(".")) {
                        return clean;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public static String fileNameFromUrl(String urlStr) {
        String fromQuery = fileNameFromQueryParams(urlStr);
        if (fromQuery != null) {
            return fromQuery;
        }
        try {
            String path = new URL(urlStr).getPath();
            if (path == null || path.endsWith("/")) {
                return null;
            }
            String seg = path.substring(path.lastIndexOf('/') + 1);
            if (seg.isEmpty()) {
                return null;
            }
            return sanitize(URLDecoder.decode(seg, "UTF-8"));
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean isStrongEtag(String etag) {
        if (etag == null) {
            return false;
        }
        String t = etag.trim();
        return !t.isEmpty() && !t.startsWith("W/") && !t.startsWith("w/");
    }

    private static boolean isRedirect(int code) {
        return code == 301 || code == 302 || code == 303 || code == 307 || code == 308;
    }

    static long parseContentRangeStart(String header) {
        if (header == null) {
            return -1L;
        }
        try {
            int sp = header.indexOf(' ');
            String rest = sp >= 0 ? header.substring(sp + 1) : header;
            int dash = rest.indexOf('-');
            if (dash < 0) {
                return -1L;
            }
            return Long.parseLong(rest.substring(0, dash).trim());
        } catch (Exception e) {
            return -1L;
        }
    }

    static long parseContentRangeTotal(String header) {
        if (header == null) {
            return -1L;
        }
        int slash = header.lastIndexOf('/');
        if (slash < 0) {
            return -1L;
        }
        String tail = header.substring(slash + 1).trim();
        if (tail.equals("*")) {
            return -1L;
        }
        try {
            return Long.parseLong(tail);
        } catch (NumberFormatException e) {
            return -1L;
        }
    }

    private static String resolveRedirect(String base, String location) throws IOException {
        return new URL(new URL(base), location).toString();
    }

    public static String sanitize(String raw) {
        if (raw == null) {
            return null;
        }
        String clean = raw.replaceAll("[\\\\/:*?\"<>|\\u0000-\\u001F]", "_").trim();
        while (clean.startsWith(".")) {
            clean = clean.substring(1);
        }
        if (clean.isEmpty()) {
            return null;
        }
        if (clean.length() <= 180) {
            return clean;
        }
        int dot = clean.lastIndexOf('.');
        String ext = dot > 0 ? clean.substring(dot) : "";
        return clean.substring(0, Math.min(180 - ext.length(), clean.length())) + ext;
    }

    public static String stripParams(String contentType) {
        if (contentType == null) {
            return null;
        }
        int semi = contentType.indexOf(';');
        if (semi >= 0) {
            contentType = contentType.substring(0, semi);
        }
        return contentType.trim().toLowerCase(Locale.US);
    }

    public static List<String> extractAllUrls(String text) {
        List<String> result = new ArrayList<>();
        if (text == null || text.trim().isEmpty()) {
            return result;
        }
        Matcher m = Pattern.compile("https?://[^\\s\"'<>\\]\\)]+").matcher(text);
        while (m.find()) {
            String u = m.group();
            // Strip trailing punctuation often attached in chat messages
            while (u.length() > 10 && (u.endsWith(".") || u.endsWith(",") || u.endsWith(";"))) {
                u = u.substring(0, u.length() - 1);
            }
            if (!result.contains(u)) {
                result.add(u);
            }
        }
        return result;
    }
}
