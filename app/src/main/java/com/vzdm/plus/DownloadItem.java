package com.vzdm.plus;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class DownloadItem {
    public enum Status {
        QUEUED,
        DOWNLOADING,
        WAITING_NETWORK,
        MERGING,
        PAUSED,
        COMPLETED,
        FAILED
    }

    public String id = UUID.randomUUID().toString();
    public String url;
    public String finalUrl;
    public String fileName;
    public String mimeType;
    public String etag;
    public String lastModified;
    public String expectedSha256;
    public String computedSha256;
    public Boolean checksumMatched; // null if no expectedSha256
    public String savedRelativePath;
    public String error;
    public String completedUri;
    public String pendingUri;

    public long totalBytes = -1L;
    public int threads = 8;
    public int priority = 0;
    public boolean supportsRange = false;
    public boolean probed = false;
    public boolean isHls = false;
    public boolean useSingleFile = true;
    public boolean hlsFmp4 = false;
    public boolean hlsEncrypted = false;
    public double hlsDurationSec = 0.0d;
    public String hlsVariantLabel;
    public int hlsSegmentCount = 0;

    public Status status = Status.QUEUED;
    public long createdAt = System.currentTimeMillis();
    public long queueOrder = 0L;
    public long completedAt = 0L;

    public Map<String, String> headers = new LinkedHashMap<>();
    public List<ChunkPlanner.Chunk> chunks = new ArrayList<>();
    public List<String> hlsSegments = new ArrayList<>();

    // Transient live telemetry
    public transient long speedBps = 0L;
    public transient long avgSpeedBps = 0L;
    public transient long peakSpeedBps = 0L;
    public transient long downloadedCache = 0L;
    public transient int activeWorkers = 0;
    public transient int allowedWorkers = 0;
    public transient int stealCount = 0;
    public transient int mergePercent = 0;
    public transient int hlsDoneSegments = 0;
    public transient String statusDetail = null;
    public final transient List<String> eventLog = new ArrayList<>();

    public synchronized void addLog(String message) {
        if (message == null || message.isEmpty()) {
            return;
        }
        String ts = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
        this.eventLog.add(ts + " • " + message);
        while (this.eventLog.size() > 20) {
            this.eventLog.remove(0);
        }
    }

    public synchronized List<String> copyLogs() {
        return new ArrayList<>(this.eventLog);
    }

    public long downloadedBytes() {
        if (this.status == Status.COMPLETED && this.totalBytes > 0) {
            return this.totalBytes;
        }
        if (this.isHls) {
            return Math.max(0L, this.downloadedCache);
        }
        long sum = 0L;
        List<ChunkPlanner.Chunk> list = this.chunks;
        if (list != null) {
            for (int i = 0; i < list.size(); i++) {
                sum += list.get(i).downloaded;
            }
        }
        if (sum == 0L && this.downloadedCache > 0L) {
            return this.downloadedCache;
        }
        return sum;
    }

    public int completedHlsSegments() {
        if (this.hlsDoneSegments > 0) {
            return this.hlsDoneSegments;
        }
        int done = 0;
        List<ChunkPlanner.Chunk> list = this.chunks;
        if (list != null) {
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).downloaded > 0) {
                    done++;
                }
            }
        }
        return done;
    }

    public int totalHlsSegments() {
        if (this.hlsSegmentCount > 0) {
            return this.hlsSegmentCount;
        }
        if (this.hlsSegments != null && !this.hlsSegments.isEmpty()) {
            return this.hlsSegments.size();
        }
        return this.chunks != null ? this.chunks.size() : 0;
    }

    public long estimatedTotalBytes() {
        if (this.totalBytes > 0) {
            return this.totalBytes;
        }
        if (this.isHls) {
            int done = completedHlsSegments();
            int total = totalHlsSegments();
            if (done > 0 && total > 0 && this.downloadedCache > 0) {
                return (this.downloadedCache * total) / done;
            }
        }
        return -1L;
    }

    public long etaSeconds() {
        if (this.speedBps <= 0) {
            return -1L;
        }
        long estTotal = estimatedTotalBytes();
        if (estTotal <= 0) {
            return -1L;
        }
        long rem = estTotal - downloadedBytes();
        if (rem <= 0) {
            return 0L;
        }
        return rem / this.speedBps;
    }

    public int percent() {
        if (this.status == Status.COMPLETED) {
            return 100;
        }
        if (this.status == Status.MERGING) {
            return Math.max(0, Math.min(100, this.mergePercent));
        }
        if (this.isHls) {
            int total = totalHlsSegments();
            if (total > 0) {
                return (int) Math.min(100L, (completedHlsSegments() * 100L) / total);
            }
            return -1;
        }
        if (this.totalBytes <= 0) {
            return -1;
        }
        return (int) Math.min(100L, (downloadedBytes() * 100L) / this.totalBytes);
    }

    public String resumeLabel() {
        if (this.isHls) {
            StringBuilder sb = new StringBuilder("HLS");
            if (this.hlsEncrypted) sb.append(" · AES-128");
            if (this.hlsFmp4) sb.append(" · fMP4");
            if (this.hlsVariantLabel != null && !this.hlsVariantLabel.isEmpty()) {
                sb.append(" · ").append(this.hlsVariantLabel);
            }
            return sb.toString();
        }
        if (!this.probed) {
            return "Otomatis";
        }
        if (this.supportsRange) {
            return this.useSingleFile ? "Range · Work-steal" : "Range";
        }
        return "1 koneksi";
    }

    public boolean resumeLimited() {
        return this.probed && !this.isHls && !this.supportsRange;
    }

    public static DownloadItem fromJson(JSONObject obj) throws JSONException {
        DownloadItem item = new DownloadItem();
        item.id = obj.optString("id", item.id);
        item.url = obj.optString("url", null);
        item.finalUrl = obj.optString("finalUrl", null);
        item.fileName = obj.optString("fileName", null);
        item.mimeType = obj.optString("mimeType", null);
        item.etag = obj.optString("etag", null);
        item.lastModified = obj.optString("lastModified", null);
        item.expectedSha256 = obj.optString("expectedSha256", null);
        item.computedSha256 = obj.optString("computedSha256", null);
        if (obj.has("checksumMatched") && !obj.isNull("checksumMatched")) {
            item.checksumMatched = obj.optBoolean("checksumMatched");
        }
        item.savedRelativePath = obj.optString("savedRelativePath", null);
        item.totalBytes = obj.optLong("totalBytes", -1L);
        item.threads = obj.optInt("threads", 8);
        item.priority = obj.optInt("priority", 0);
        item.supportsRange = obj.optBoolean("supportsRange", false);
        item.probed = obj.optBoolean("probed", false);
        item.isHls = obj.optBoolean("isHls", false);
        // Legacy v2.3 JSON won't have useSingleFile: default false so legacy part_0000 resumes smoothly!
        item.useSingleFile = obj.optBoolean("useSingleFile", false);
        item.hlsFmp4 = obj.optBoolean("hlsFmp4", false);
        item.hlsEncrypted = obj.optBoolean("hlsEncrypted", false);
        item.hlsDurationSec = obj.optDouble("hlsDurationSec", 0.0d);
        item.hlsVariantLabel = obj.optString("hlsVariantLabel", null);
        item.hlsSegmentCount = obj.optInt("hlsSegmentCount", 0);

        try {
            item.status = Status.valueOf(obj.optString("status", "PAUSED"));
        } catch (Exception e) {
            item.status = Status.PAUSED;
        }
        if (item.status == Status.DOWNLOADING || item.status == Status.MERGING) {
            item.status = Status.PAUSED;
        }
        item.error = obj.optString("error", null);
        item.completedUri = obj.optString("completedUri", null);
        item.pendingUri = obj.optString("pendingUri", null);
        item.createdAt = obj.optLong("createdAt", System.currentTimeMillis());
        item.queueOrder = obj.optLong("queueOrder", item.createdAt);
        item.completedAt = obj.optLong("completedAt", 0L);

        JSONObject hdrs = obj.optJSONObject("headers");
        if (hdrs != null) {
            JSONArray names = hdrs.names();
            if (names != null) {
                for (int i = 0; i < names.length(); i++) {
                    String k = names.optString(i);
                    item.headers.put(k, hdrs.optString(k));
                }
            }
        }
        JSONArray chArr = obj.optJSONArray("chunks");
        if (chArr != null) {
            for (int i = 0; i < chArr.length(); i++) {
                JSONObject c = chArr.optJSONObject(i);
                if (c != null) {
                    item.chunks.add(new ChunkPlanner.Chunk(
                            c.optLong("s"),
                            c.optLong("e", -1L),
                            c.optLong("d")));
                }
            }
        }
        JSONArray segArr = obj.optJSONArray("hlsSegments");
        if (segArr != null) {
            for (int i = 0; i < segArr.length(); i++) {
                item.hlsSegments.add(segArr.optString(i));
            }
        }
        return item;
    }

    public JSONObject toJson() throws JSONException {
        JSONObject obj = new JSONObject();
        obj.put("id", this.id);
        obj.put("url", this.url);
        obj.put("finalUrl", this.finalUrl);
        obj.put("fileName", this.fileName);
        obj.put("mimeType", this.mimeType);
        obj.put("etag", this.etag);
        obj.put("lastModified", this.lastModified);
        obj.put("expectedSha256", this.expectedSha256);
        obj.put("computedSha256", this.computedSha256);
        if (this.checksumMatched != null) {
            obj.put("checksumMatched", this.checksumMatched.booleanValue());
        }
        obj.put("savedRelativePath", this.savedRelativePath);
        obj.put("totalBytes", this.totalBytes);
        obj.put("threads", this.threads);
        obj.put("priority", this.priority);
        obj.put("supportsRange", this.supportsRange);
        obj.put("probed", this.probed);
        obj.put("isHls", this.isHls);
        obj.put("useSingleFile", this.useSingleFile);
        obj.put("hlsFmp4", this.hlsFmp4);
        obj.put("hlsEncrypted", this.hlsEncrypted);
        obj.put("hlsDurationSec", this.hlsDurationSec);
        obj.put("hlsVariantLabel", this.hlsVariantLabel);
        obj.put("hlsSegmentCount", this.hlsSegmentCount);

        Status persistedStatus = (this.status == Status.DOWNLOADING || this.status == Status.MERGING)
                ? Status.PAUSED
                : this.status;
        obj.put("status", persistedStatus.name());
        obj.put("error", this.error);
        obj.put("completedUri", this.completedUri);
        obj.put("pendingUri", this.pendingUri);
        obj.put("createdAt", this.createdAt);
        obj.put("queueOrder", this.queueOrder);
        obj.put("completedAt", this.completedAt);

        JSONObject hdrs = new JSONObject();
        for (Map.Entry<String, String> entry : this.headers.entrySet()) {
            hdrs.put(entry.getKey(), entry.getValue());
        }
        obj.put("headers", hdrs);

        JSONArray chArr = new JSONArray();
        List<ChunkPlanner.Chunk> snap = new ArrayList<>(this.chunks);
        for (ChunkPlanner.Chunk c : snap) {
            JSONObject cj = new JSONObject();
            cj.put("s", c.start);
            cj.put("e", c.end);
            cj.put("d", c.downloaded);
            chArr.put(cj);
        }
        obj.put("chunks", chArr);

        JSONArray segArr = new JSONArray();
        for (String seg : this.hlsSegments) {
            segArr.put(seg);
        }
        obj.put("hlsSegments", segArr);
        return obj;
    }
}
