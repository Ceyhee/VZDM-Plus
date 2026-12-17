package com.vzdm.plus;

import java.io.IOException;
import java.io.StringReader;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserFactory;

/**
 * Pure-Android MPEG-DASH (.mpd) manifest parser for VZDM+.
 * Supports SegmentTemplate ($Number$, $Time$, $RepresentationID$, $Bandwidth$),
 * SegmentTimeline (<S t="" d="" r=""/>), SegmentList (<Initialization> + <SegmentURL>),
 * and single-file <BaseURL> representations, producing MediaPlaylist compatible with
 * SmartTransferRunner's parallel fMP4 downloader & merger.
 */
public final class DashPlaylist {
    private DashPlaylist() {
    }

    public static final class Representation {
        public String id = "";
        public String mimeType = "";
        public String codecs = "";
        public long bandwidth = 0L;
        public int width = 0;
        public int height = 0;
        public double durationSec = 0.0d;
        public String directBaseUrl = null;
        public String initUrl = null;
        public final List<HlsPlaylist.Segment> segments = new ArrayList<>();
        public boolean isAudioOnly = false;
        public boolean hasMuxedAudio = false;

        public String label() {
            StringBuilder sb = new StringBuilder();
            if (height > 0) {
                sb.append(height).append("p");
            } else if (!id.isEmpty()) {
                sb.append(id);
            } else {
                sb.append("DASH");
            }
            if (bandwidth > 0) {
                sb.append(" · ").append(Fmt.bitrate(bandwidth));
            }
            return sb.toString();
        }

        public HlsPlaylist.MediaPlaylist toMediaPlaylist(String mpdUrl) {
            HlsPlaylist.MediaPlaylist mp = new HlsPlaylist.MediaPlaylist();
            mp.playlistUrl = mpdUrl;
            mp.isFmp4 = true;
            mp.initMapUrl = this.initUrl;
            mp.totalDurationSec = this.durationSec;
            mp.segments.addAll(this.segments);
            return mp;
        }
    }

    public static final class ParsedMpd {
        public double durationSec = 0.0d;
        public boolean hasSeparateAudio = false;
        public final List<Representation> videoReps = new ArrayList<>();
        public final List<Representation> audioReps = new ArrayList<>();
    }

    private static final class TemplateSpec {
        String initialization = null;
        String media = null;
        long timescale = 1L;
        long duration = 0L;
        long startNumber = 1L;
        final List<long[]> timeline = new ArrayList<>(); // [t, d, r]
    }

    private static final class SegListSpec {
        String initialization = null;
        final List<String> mediaUrls = new ArrayList<>();
    }

    public static boolean isDashUrl(String url) {
        if (url == null) return false;
        String lower = url.toLowerCase(Locale.US);
        int q = lower.indexOf('?');
        if (q >= 0) lower = lower.substring(0, q);
        int hash = lower.indexOf('#');
        if (hash >= 0) lower = lower.substring(0, hash);
        return lower.endsWith(".mpd");
    }

    public static boolean isDashMime(String mime) {
        if (mime == null) return false;
        String lower = mime.toLowerCase(Locale.US);
        return lower.contains("dash+xml") || lower.contains("application/dash");
    }

    public static boolean isDashXml(String text) {
        if (text == null) return false;
        String head = text.length() > 800 ? text.substring(0, 800) : text;
        return head.contains("<MPD") || head.contains("<mpd");
    }

    public static ParsedMpd parse(String xml, String mpdUrl) throws IOException {
        if (xml == null || !isDashXml(xml)) {
            throw new IOException("Manifest DASH (.mpd) tidak valid");
        }
        ParsedMpd result = new ParsedMpd();
        try {
            XmlPullParserFactory factory = XmlPullParserFactory.newInstance();
            factory.setNamespaceAware(false);
            XmlPullParser p = factory.newPullParser();
            p.setInput(new StringReader(xml));

            String mpdBase = mpdUrl;
            String periodBase = null;
            String adaptBase = null;
            String repBase = null;

            String adaptMime = "";
            String adaptContentType = "";
            int adaptW = 0;
            int adaptH = 0;
            TemplateSpec adaptTpl = null;
            SegListSpec adaptList = null;

            Representation curRep = null;
            TemplateSpec repTpl = null;
            SegListSpec repList = null;
            TemplateSpec activeTpl = null;
            SegListSpec activeList = null;

            boolean inPeriod = false;
            boolean inAdapt = false;
            boolean inRep = false;
            boolean inBaseUrl = false;
            StringBuilder baseUrlBuf = new StringBuilder();

            int ev = p.getEventType();
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    String tag = stripNs(p.getName());
                    if ("MPD".equalsIgnoreCase(tag)) {
                        double dur = parseIsoDurationSec(p.getAttributeValue(null, "mediaPresentationDuration"));
                        if (dur > 0) result.durationSec = dur;
                    } else if ("Period".equalsIgnoreCase(tag)) {
                        inPeriod = true;
                        periodBase = null;
                        double pDur = parseIsoDurationSec(p.getAttributeValue(null, "duration"));
                        if (pDur > 0 && result.durationSec <= 0) result.durationSec = pDur;
                    } else if ("AdaptationSet".equalsIgnoreCase(tag)) {
                        inAdapt = true;
                        adaptBase = null;
                        adaptMime = safe(p.getAttributeValue(null, "mimeType"));
                        adaptContentType = safe(p.getAttributeValue(null, "contentType"));
                        adaptW = parseInt(p.getAttributeValue(null, "width"), 0);
                        adaptH = parseInt(p.getAttributeValue(null, "height"), 0);
                        adaptTpl = null;
                        adaptList = null;
                    } else if ("Representation".equalsIgnoreCase(tag)) {
                        inRep = true;
                        repBase = null;
                        repTpl = null;
                        repList = null;
                        curRep = new Representation();
                        curRep.id = safe(p.getAttributeValue(null, "id"));
                        curRep.mimeType = nonEmpty(p.getAttributeValue(null, "mimeType"), adaptMime);
                        curRep.codecs = safe(p.getAttributeValue(null, "codecs"));
                        curRep.bandwidth = parseLong(p.getAttributeValue(null, "bandwidth"), 0L);
                        curRep.width = parseInt(p.getAttributeValue(null, "width"), adaptW);
                        curRep.height = parseInt(p.getAttributeValue(null, "height"), adaptH);
                        curRep.durationSec = result.durationSec;
                        String lowMime = curRep.mimeType.toLowerCase(Locale.US);
                        String lowCt = adaptContentType.toLowerCase(Locale.US);
                        curRep.isAudioOnly = lowMime.startsWith("audio/") || "audio".equals(lowCt);
                        String lowCodecs = curRep.codecs.toLowerCase(Locale.US);
                        curRep.hasMuxedAudio = !curRep.isAudioOnly
                                && (lowCodecs.contains("mp4a") || lowCodecs.contains("opus") || lowCodecs.contains("ac-3"));
                    } else if ("BaseURL".equalsIgnoreCase(tag)) {
                        inBaseUrl = true;
                        baseUrlBuf.setLength(0);
                    } else if ("SegmentTemplate".equalsIgnoreCase(tag)) {
                        TemplateSpec tpl = new TemplateSpec();
                        tpl.initialization = p.getAttributeValue(null, "initialization");
                        tpl.media = p.getAttributeValue(null, "media");
                        tpl.timescale = Math.max(1L, parseLong(p.getAttributeValue(null, "timescale"), 1L));
                        tpl.duration = parseLong(p.getAttributeValue(null, "duration"), 0L);
                        tpl.startNumber = parseLong(p.getAttributeValue(null, "startNumber"), 1L);
                        if (inRep) {
                            repTpl = tpl;
                        } else if (inAdapt) {
                            adaptTpl = tpl;
                        }
                        activeTpl = tpl;
                    } else if ("S".equalsIgnoreCase(tag) && activeTpl != null) {
                        long t = parseLong(p.getAttributeValue(null, "t"), -1L);
                        long d = parseLong(p.getAttributeValue(null, "d"), 0L);
                        long r = parseLong(p.getAttributeValue(null, "r"), 0L);
                        if (d > 0) {
                            activeTpl.timeline.add(new long[]{t, d, r});
                        }
                    } else if ("SegmentList".equalsIgnoreCase(tag)) {
                        SegListSpec sl = new SegListSpec();
                        if (inRep) repList = sl;
                        else if (inAdapt) adaptList = sl;
                        activeList = sl;
                    } else if ("Initialization".equalsIgnoreCase(tag) && activeList != null) {
                        String src = p.getAttributeValue(null, "sourceURL");
                        if (src != null && !src.isEmpty()) activeList.initialization = src;
                    } else if ("SegmentURL".equalsIgnoreCase(tag) && activeList != null) {
                        String med = p.getAttributeValue(null, "media");
                        if (med != null && !med.isEmpty()) activeList.mediaUrls.add(med);
                    }
                } else if (ev == XmlPullParser.TEXT) {
                    if (inBaseUrl) {
                        baseUrlBuf.append(p.getText());
                    }
                } else if (ev == XmlPullParser.END_TAG) {
                    String tag = stripNs(p.getName());
                    if ("BaseURL".equalsIgnoreCase(tag)) {
                        inBaseUrl = false;
                        String raw = baseUrlBuf.toString().trim();
                        if (!raw.isEmpty()) {
                            String parentBase = firstNonEmpty(repBase, adaptBase, periodBase, mpdBase);
                            String resolved = resolveUrl(parentBase, raw);
                            if (inRep) repBase = resolved;
                            else if (inAdapt) adaptBase = resolved;
                            else if (inPeriod) periodBase = resolved;
                            else mpdBase = resolved;
                        }
                    } else if ("SegmentTemplate".equalsIgnoreCase(tag)) {
                        activeTpl = null;
                    } else if ("SegmentList".equalsIgnoreCase(tag)) {
                        activeList = null;
                    } else if ("Representation".equalsIgnoreCase(tag) && curRep != null) {
                        String base = firstNonEmpty(repBase, adaptBase, periodBase, mpdBase);
                        TemplateSpec tpl = mergeTemplates(adaptTpl, repTpl);
                        SegListSpec sl = repList != null ? repList : adaptList;
                        populateRepresentation(curRep, base, tpl, sl, result.durationSec);
                        if (curRep.isAudioOnly) {
                            if (curRep.directBaseUrl != null || !curRep.segments.isEmpty()) {
                                result.audioReps.add(curRep);
                            }
                        } else {
                            if (curRep.directBaseUrl != null || !curRep.segments.isEmpty()) {
                                result.videoReps.add(curRep);
                            }
                        }
                        curRep = null;
                        inRep = false;
                    } else if ("AdaptationSet".equalsIgnoreCase(tag)) {
                        inAdapt = false;
                        adaptTpl = null;
                        adaptList = null;
                    } else if ("Period".equalsIgnoreCase(tag)) {
                        inPeriod = false;
                    }
                }
                ev = p.next();
            }
        } catch (IOException ioe) {
            throw ioe;
        } catch (Exception e) {
            throw new IOException("Gagal membaca manifest DASH: " + e.getMessage(), e);
        }

        Collections.sort(result.videoReps, (a, b) -> {
            int cmp = Integer.compare(b.height, a.height);
            if (cmp != 0) return cmp;
            return Long.compare(b.bandwidth, a.bandwidth);
        });
        Collections.sort(result.audioReps, (a, b) -> Long.compare(b.bandwidth, a.bandwidth));

        if (!result.audioReps.isEmpty()) {
            boolean anyMuxed = false;
            for (Representation r : result.videoReps) {
                if (r.hasMuxedAudio || (r.initUrl != null && r.initUrl.toLowerCase(Locale.US).contains("-a1"))) {
                    anyMuxed = true;
                    break;
                }
            }
            result.hasSeparateAudio = !anyMuxed;
        }
        return result;
    }

    public static Representation pickRepresentation(ParsedMpd parsed, String preferredIdOrLabel) {
        if (parsed == null || parsed.videoReps.isEmpty()) return null;
        if (preferredIdOrLabel != null && !preferredIdOrLabel.trim().isEmpty()) {
            String key = preferredIdOrLabel.trim();
            if (key.startsWith("dash:")) key = key.substring(5);
            for (Representation r : parsed.videoReps) {
                if (key.equals(r.id) || key.equalsIgnoreCase(r.label())) {
                    return r;
                }
            }
        }
        return parsed.videoReps.get(0);
    }

    private static TemplateSpec mergeTemplates(TemplateSpec parent, TemplateSpec child) {
        if (parent == null) return child;
        if (child == null) return parent;
        TemplateSpec out = new TemplateSpec();
        out.initialization = child.initialization != null ? child.initialization : parent.initialization;
        out.media = child.media != null ? child.media : parent.media;
        out.timescale = child.timescale > 1L ? child.timescale : parent.timescale;
        out.duration = child.duration > 0L ? child.duration : parent.duration;
        out.startNumber = child.startNumber != 1L ? child.startNumber : parent.startNumber;
        out.timeline.addAll(!child.timeline.isEmpty() ? child.timeline : parent.timeline);
        return out;
    }

    private static void populateRepresentation(Representation rep, String baseUrl,
                                               TemplateSpec tpl, SegListSpec sl, double totalDurSec) {
        if (tpl != null && tpl.media != null && !tpl.media.isEmpty()) {
            if (tpl.initialization != null && !tpl.initialization.isEmpty()) {
                rep.initUrl = resolveUrl(baseUrl, expandTemplate(tpl.initialization, rep.id, rep.bandwidth, 0L, 0L));
            }
            if (!tpl.timeline.isEmpty()) {
                long curTime = 0L;
                long num = tpl.startNumber;
                double durSum = 0.0d;
                for (long[] entry : tpl.timeline) {
                    if (entry[0] >= 0L) curTime = entry[0];
                    long d = entry[1];
                    long repeat = entry[2];
                    long count = (repeat >= 0L) ? (repeat + 1L) : 1L;
                    // Guard against malformed huge repeat values
                    if (count > 10000L) count = 10000L;
                    for (long k = 0; k < count && rep.segments.size() < 12000; k++) {
                        String segRel = expandTemplate(tpl.media, rep.id, rep.bandwidth, num, curTime);
                        String segUrl = resolveUrl(baseUrl, segRel);
                        double segDur = (double) d / (double) Math.max(1L, tpl.timescale);
                        rep.segments.add(new HlsPlaylist.Segment(segUrl, segDur, num, -1L, -1L, null, null, null));
                        curTime += d;
                        num++;
                        durSum += segDur;
                    }
                }
                if (durSum > 0 && rep.durationSec <= 0) rep.durationSec = durSum;
            } else if (tpl.duration > 0L && totalDurSec > 0.0d) {
                double segDur = (double) tpl.duration / (double) Math.max(1L, tpl.timescale);
                int segCount = Math.max(1, Math.min(12000, (int) Math.ceil(totalDurSec / Math.max(0.1d, segDur))));
                long num = tpl.startNumber;
                for (int i = 0; i < segCount; i++) {
                    long curTime = i * tpl.duration;
                    String segRel = expandTemplate(tpl.media, rep.id, rep.bandwidth, num, curTime);
                    String segUrl = resolveUrl(baseUrl, segRel);
                    rep.segments.add(new HlsPlaylist.Segment(segUrl, segDur, num, -1L, -1L, null, null, null));
                    num++;
                }
            }
        } else if (sl != null && !sl.mediaUrls.isEmpty()) {
            if (sl.initialization != null && !sl.initialization.isEmpty()) {
                rep.initUrl = resolveUrl(baseUrl, sl.initialization);
            }
            long seq = 0L;
            for (String rel : sl.mediaUrls) {
                rep.segments.add(new HlsPlaylist.Segment(resolveUrl(baseUrl, rel), 0.0d, seq++, -1L, -1L, null, null, null));
            }
        } else if (baseUrl != null && !baseUrl.isEmpty() && !isDashUrl(baseUrl)) {
            rep.directBaseUrl = baseUrl;
        }
    }

    private static String expandTemplate(String tpl, String repId, long bandwidth, long number, long time) {
        if (tpl == null) return "";
        String s = tpl.replace("$$", "\u0000");
        s = s.replace("$RepresentationID$", repId != null ? repId : "");
        s = s.replace("$Bandwidth$", String.valueOf(bandwidth));
        s = replaceFormattedToken(s, "Number", number);
        s = replaceFormattedToken(s, "Time", time);
        return s.replace("\u0000", "$");
    }

    private static String replaceFormattedToken(String input, String token, long value) {
        String plain = "$" + token + "$";
        if (input.contains(plain)) {
            input = input.replace(plain, String.valueOf(value));
        }
        Pattern pat = Pattern.compile("\\$" + token + "%0?(\\d+)d\\$");
        Matcher m = pat.matcher(input);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            int width = parseInt(m.group(1), 1);
            String formatted = String.format(Locale.US, "%0" + Math.max(1, Math.min(12, width)) + "d", value);
            m.appendReplacement(sb, Matcher.quoteReplacement(formatted));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    public static double parseIsoDurationSec(String iso) {
        if (iso == null || iso.trim().isEmpty()) return 0.0d;
        Matcher m = Pattern.compile("PT(?:(\\d+(?:\\.\\d+)?)H)?(?:(\\d+(?:\\.\\d+)?)M)?(?:(\\d+(?:\\.\\d+)?)S)?",
                Pattern.CASE_INSENSITIVE).matcher(iso.trim());
        if (!m.find()) return 0.0d;
        double total = 0.0d;
        if (m.group(1) != null) total += parseDouble(m.group(1)) * 3600.0d;
        if (m.group(2) != null) total += parseDouble(m.group(2)) * 60.0d;
        if (m.group(3) != null) total += parseDouble(m.group(3));
        return total;
    }

    private static String resolveUrl(String base, String rel) {
        if (rel == null || rel.isEmpty()) return base;
        if (rel.startsWith("http://") || rel.startsWith("https://")) return rel;
        try {
            return new URL(new URL(base), rel).toString();
        } catch (Exception e) {
            return rel;
        }
    }

    private static String stripNs(String name) {
        if (name == null) return "";
        int colon = name.indexOf(':');
        return colon >= 0 ? name.substring(colon + 1) : name;
    }

    private static String safe(String s) {
        return s == null ? "" : s.trim();
    }

    private static String nonEmpty(String a, String b) {
        return (a != null && !a.trim().isEmpty()) ? a.trim() : safe(b);
    }

    private static String firstNonEmpty(String... vals) {
        for (String v : vals) {
            if (v != null && !v.trim().isEmpty()) return v.trim();
        }
        return "";
    }

    private static int parseInt(String s, int def) {
        if (s == null) return def;
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return def;
        }
    }

    private static long parseLong(String s, long def) {
        if (s == null) return def;
        try {
            return Long.parseLong(s.trim());
        } catch (Exception e) {
            return def;
        }
    }

    private static double parseDouble(String s) {
        try {
            return Double.parseDouble(s.trim());
        } catch (Exception e) {
            return 0.0d;
        }
    }
}
