package com.vzdm.plus;

import java.io.IOException;
import java.net.URL;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public final class HlsPlaylist {
    private HlsPlaylist() {
    }

    public static final class Variant {
        public final String url;
        public final long bandwidth;
        public final int width;
        public final int height;
        public final double frameRate;
        public final String codecs;
        public final String name;
        public final String audioGroup;

        public Variant(String url, long bandwidth, int width, int height,
                       double frameRate, String codecs, String name, String audioGroup) {
            this.url = url;
            this.bandwidth = bandwidth;
            this.width = width;
            this.height = height;
            this.frameRate = frameRate;
            this.codecs = codecs;
            this.name = name;
            this.audioGroup = audioGroup;
        }

        public String label() {
            StringBuilder sb = new StringBuilder();
            if (height > 0) {
                sb.append(height).append("p");
                if (frameRate >= 48.0d) {
                    sb.append(Math.round(frameRate));
                }
            } else if (name != null && !name.isEmpty()) {
                sb.append(name);
            } else {
                sb.append("Stream");
            }
            if (bandwidth > 0) {
                sb.append(" • ").append(Fmt.bitrate(bandwidth));
            }
            return sb.toString();
        }
    }

    public static final class Segment {
        public final String url;
        public final double durationSec;
        public final long sequence;
        public final long byteRangeLength;
        public final long byteRangeOffset;
        public final String keyMethod;
        public final String keyUri;
        public final String ivHex;

        public Segment(String url, double durationSec, long sequence,
                       long byteRangeLength, long byteRangeOffset,
                       String keyMethod, String keyUri, String ivHex) {
            this.url = url;
            this.durationSec = durationSec;
            this.sequence = sequence;
            this.byteRangeLength = byteRangeLength;
            this.byteRangeOffset = byteRangeOffset;
            this.keyMethod = keyMethod;
            this.keyUri = keyUri;
            this.ivHex = ivHex;
        }

        public boolean isAes128() {
            return "AES-128".equalsIgnoreCase(keyMethod) && keyUri != null && !keyUri.isEmpty();
        }

        public String rangeHeader() {
            if (byteRangeLength <= 0 || byteRangeOffset < 0) {
                return null;
            }
            long end = byteRangeOffset + byteRangeLength - 1;
            return "bytes=" + byteRangeOffset + "-" + end;
        }
    }

    public static final class MediaPlaylist {
        public String playlistUrl;
        public final List<Segment> segments = new ArrayList<>();
        public double totalDurationSec = 0.0d;
        public boolean hasEncryption = false;
        public boolean isFmp4 = false;
        public String initMapUrl = null;
        public long initByteRangeLength = -1L;
        public long initByteRangeOffset = -1L;
        public boolean isLive = false;
        public boolean hasUnsupportedDrm = false;
        public String drmMethod = null;
    }

    public static boolean isHlsUrl(String url) {
        if (url == null) {
            return false;
        }
        String lower = url.toLowerCase(Locale.US);
        int q = lower.indexOf('?');
        if (q >= 0) {
            lower = lower.substring(0, q);
        }
        int hash = lower.indexOf('#');
        if (hash >= 0) {
            lower = lower.substring(0, hash);
        }
        return lower.endsWith(".m3u8") || lower.endsWith(".m3u");
    }

    public static boolean isMasterPlaylist(String text) {
        return text != null && text.contains("#EXT-X-STREAM-INF");
    }

    public static List<Variant> parseVariants(String text, String baseUrl) throws IOException {
        List<Variant> list = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return list;
        }
        String[] lines = text.split("\\r?\\n");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (!line.startsWith("#EXT-X-STREAM-INF:")) {
                continue;
            }
            Map<String, String> attrs = parseAttributes(line.substring("#EXT-X-STREAM-INF:".length()));
            long bw = parseLongSafe(attrs.get("BANDWIDTH"), parseLongSafe(attrs.get("AVERAGE-BANDWIDTH"), 0L));
            int w = 0;
            int h = 0;
            String res = attrs.get("RESOLUTION");
            if (res != null) {
                int x = res.toLowerCase(Locale.US).indexOf('x');
                if (x > 0) {
                    w = (int) parseLongSafe(res.substring(0, x), 0L);
                    h = (int) parseLongSafe(res.substring(x + 1), 0L);
                }
            }
            double fps = parseDoubleSafe(attrs.get("FRAME-RATE"), 0.0d);
            String codecs = attrs.get("CODECS");
            String name = attrs.get("NAME");
            String audio = attrs.get("AUDIO");

            String uriLine = null;
            for (int j = i + 1; j < lines.length; j++) {
                String cand = lines[j].trim();
                if (cand.isEmpty()) {
                    continue;
                }
                if (cand.startsWith("#")) {
                    break;
                }
                uriLine = cand;
                i = j;
                break;
            }
            if (uriLine != null) {
                list.add(new Variant(resolve(baseUrl, uriLine), bw, w, h, fps, codecs, name, audio));
            }
        }
        Collections.sort(list, (a, b) -> {
            int cmpH = Integer.compare(b.height, a.height);
            if (cmpH != 0) {
                return cmpH;
            }
            int cmpBw = Long.compare(b.bandwidth, a.bandwidth);
            if (cmpBw != 0) {
                return cmpBw;
            }
            return Double.compare(b.frameRate, a.frameRate);
        });
        return list;
    }

    public static String bestVariant(String text, String baseUrl) throws IOException {
        List<Variant> variants = parseVariants(text, baseUrl);
        return variants.isEmpty() ? null : variants.get(0).url;
    }

    public static boolean hasSeparateAudioTrack(String masterText) {
        if (masterText == null) {
            return false;
        }
        for (String raw : masterText.split("\\r?\\n")) {
            String line = raw.trim();
            if (line.startsWith("#EXT-X-MEDIA:") && line.contains("TYPE=AUDIO") && line.contains("URI=")) {
                return true;
            }
        }
        return false;
    }

    public static MediaPlaylist parseMedia(String text, String baseUrl) throws IOException {
        if (text == null || text.trim().isEmpty()) {
            throw new IOException("Playlist HLS kosong");
        }
        MediaPlaylist mp = new MediaPlaylist();
        mp.playlistUrl = baseUrl;

        long mediaSequence = 0L;
        long currentSeq = 0L;
        boolean hasEndList = false;
        String currentKeyMethod = "NONE";
        String currentKeyUri = null;
        String currentKeyIv = null;
        double pendingDuration = 0.0d;
        long pendingRangeLen = -1L;
        long pendingRangeOffset = -1L;
        long lastRangeEnd = 0L;

        String[] lines = text.split("\\r?\\n");
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty()) {
                continue;
            }
            if (line.startsWith("#EXT-X-MEDIA-SEQUENCE:")) {
                mediaSequence = parseLongSafe(line.substring("#EXT-X-MEDIA-SEQUENCE:".length()).trim(), 0L);
                currentSeq = mediaSequence;
            } else if (line.startsWith("#EXT-X-ENDLIST")) {
                hasEndList = true;
            } else if (line.startsWith("#EXT-X-KEY:")) {
                Map<String, String> attrs = parseAttributes(line.substring("#EXT-X-KEY:".length()));
                String method = attrs.get("METHOD");
                if (method == null || "NONE".equalsIgnoreCase(method)) {
                    currentKeyMethod = "NONE";
                    currentKeyUri = null;
                    currentKeyIv = null;
                } else if ("AES-128".equalsIgnoreCase(method)) {
                    String uri = attrs.get("URI");
                    if (uri == null || uri.isEmpty()) {
                        throw new IOException("Kunci AES-128 HLS tidak memiliki URI");
                    }
                    currentKeyMethod = "AES-128";
                    currentKeyUri = resolve(baseUrl, uri);
                    currentKeyIv = attrs.get("IV");
                    mp.hasEncryption = true;
                } else {
                    mp.hasUnsupportedDrm = true;
                    mp.drmMethod = method;
                    throw new IOException("Stream HLS terproteksi DRM (" + method + ") tidak dapat diunduh");
                }
            } else if (line.startsWith("#EXT-X-MAP:")) {
                Map<String, String> attrs = parseAttributes(line.substring("#EXT-X-MAP:".length()));
                String uri = attrs.get("URI");
                if (uri != null && !uri.isEmpty() && mp.initMapUrl == null) {
                    mp.initMapUrl = resolve(baseUrl, uri);
                    mp.isFmp4 = true;
                    String br = attrs.get("BYTERANGE");
                    if (br != null) {
                        long[] parsed = parseByteRange(br, 0L);
                        mp.initByteRangeLength = parsed[0];
                        mp.initByteRangeOffset = parsed[1];
                    }
                }
            } else if (line.startsWith("#EXT-X-BYTERANGE:")) {
                String spec = line.substring("#EXT-X-BYTERANGE:".length()).trim();
                long[] parsed = parseByteRange(spec, lastRangeEnd);
                pendingRangeLen = parsed[0];
                pendingRangeOffset = parsed[1];
                if (pendingRangeLen > 0 && pendingRangeOffset >= 0) {
                    lastRangeEnd = pendingRangeOffset + pendingRangeLen;
                }
            } else if (line.startsWith("#EXTINF:")) {
                String rest = line.substring("#EXTINF:".length());
                int comma = rest.indexOf(',');
                if (comma >= 0) {
                    rest = rest.substring(0, comma);
                }
                pendingDuration = parseDoubleSafe(rest.trim(), 0.0d);
            } else if (!line.startsWith("#")) {
                String segUrl = resolve(baseUrl, line);
                if (!mp.isFmp4) {
                    String lowerSeg = segUrl.toLowerCase(Locale.US);
                    int q = lowerSeg.indexOf('?');
                    if (q >= 0) {
                        lowerSeg = lowerSeg.substring(0, q);
                    }
                    if (lowerSeg.endsWith(".m4s") || lowerSeg.endsWith(".mp4")) {
                        mp.isFmp4 = true;
                    }
                }
                mp.segments.add(new Segment(
                        segUrl, pendingDuration, currentSeq,
                        pendingRangeLen, pendingRangeOffset,
                        currentKeyMethod, currentKeyUri, currentKeyIv
                ));
                mp.totalDurationSec += Math.max(0.0d, pendingDuration);
                currentSeq++;
                pendingDuration = 0.0d;
                pendingRangeLen = -1L;
                pendingRangeOffset = -1L;
            }
        }

        if (!hasEndList) {
            mp.isLive = true;
            throw new IOException("Ini live stream HLS (tanpa akhir), belum didukung");
        }
        if (mp.segments.isEmpty()) {
            throw new IOException("Playlist HLS kosong");
        }
        return mp;
    }

    public static List<String> segments(String text, String baseUrl) throws IOException {
        MediaPlaylist mp = parseMedia(text, baseUrl);
        List<String> urls = new ArrayList<>(mp.segments.size());
        for (Segment s : mp.segments) {
            urls.add(s.url);
        }
        return urls;
    }

    public static byte[] decryptAes128(byte[] encrypted, byte[] key16, long sequence, String ivHex) throws IOException {
        if (key16 == null || key16.length != 16) {
            throw new IOException("Kunci AES-128 HLS tidak valid (bukan 16 byte)");
        }
        byte[] iv = buildIv(sequence, ivHex);
        try {
            Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key16, "AES"), new IvParameterSpec(iv));
            return cipher.doFinal(encrypted);
        } catch (Exception e) {
            throw new IOException("Gagal dekripsi segmen HLS AES-128: " + e.getMessage(), e);
        }
    }

    private static byte[] buildIv(long sequence, String ivHex) {
        byte[] iv = new byte[16];
        if (ivHex != null && !ivHex.isEmpty()) {
            String hex = ivHex.trim();
            if (hex.startsWith("0x") || hex.startsWith("0X")) {
                hex = hex.substring(2);
            }
            if (hex.length() < 32) {
                StringBuilder pad = new StringBuilder(32);
                for (int i = hex.length(); i < 32; i++) {
                    pad.append('0');
                }
                hex = pad.append(hex).toString();
            } else if (hex.length() > 32) {
                hex = hex.substring(hex.length() - 32);
            }
            for (int i = 0; i < 16; i++) {
                int hi = Character.digit(hex.charAt(i * 2), 16);
                int lo = Character.digit(hex.charAt(i * 2 + 1), 16);
                iv[i] = (byte) (((hi < 0 ? 0 : hi) << 4) | (lo < 0 ? 0 : lo));
            }
            return iv;
        }
        // RFC 8216 Section 5.2: 128-bit big-endian unsigned integer media sequence number
        ByteBuffer.wrap(iv, 8, 8).putLong(sequence);
        return iv;
    }

    public static String resolve(String baseUrl, String relative) throws IOException {
        return new URL(new URL(baseUrl), relative).toString();
    }

    private static long[] parseByteRange(String spec, long fallbackOffset) {
        int at = spec.indexOf('@');
        if (at >= 0) {
            long len = parseLongSafe(spec.substring(0, at).trim(), -1L);
            long off = parseLongSafe(spec.substring(at + 1).trim(), -1L);
            return new long[]{len, off};
        }
        long len = parseLongSafe(spec.trim(), -1L);
        return new long[]{len, fallbackOffset};
    }

    static Map<String, String> parseAttributes(String attrLine) {
        Map<String, String> map = new LinkedHashMap<>();
        int n = attrLine.length();
        int i = 0;
        while (i < n) {
            while (i < n && (attrLine.charAt(i) == ' ' || attrLine.charAt(i) == ',')) {
                i++;
            }
            int eq = attrLine.indexOf('=', i);
            if (eq < 0) {
                break;
            }
            String key = attrLine.substring(i, eq).trim().toUpperCase(Locale.US);
            i = eq + 1;
            if (i >= n) {
                break;
            }
            String val;
            if (attrLine.charAt(i) == '"') {
                i++;
                int endQuote = attrLine.indexOf('"', i);
                if (endQuote < 0) {
                    val = attrLine.substring(i);
                    i = n;
                } else {
                    val = attrLine.substring(i, endQuote);
                    i = endQuote + 1;
                }
            } else {
                int comma = attrLine.indexOf(',', i);
                if (comma < 0) {
                    val = attrLine.substring(i).trim();
                    i = n;
                } else {
                    val = attrLine.substring(i, comma).trim();
                    i = comma + 1;
                }
            }
            map.put(key, val);
        }
        return map;
    }

    private static long parseLongSafe(String s, long def) {
        if (s == null || s.isEmpty()) {
            return def;
        }
        try {
            return Long.parseLong(s.trim());
        } catch (Exception e) {
            return def;
        }
    }

    private static double parseDoubleSafe(String s, double def) {
        if (s == null || s.isEmpty()) {
            return def;
        }
        try {
            return Double.parseDouble(s.trim());
        } catch (Exception e) {
            return def;
        }
    }
}
