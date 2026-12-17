package com.vzdm.plus;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.media.MediaScannerConnection;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.StatFs;
import android.provider.MediaStore;
import android.webkit.MimeTypeMap;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class DownloadEngine {
    private static DownloadEngine instance;

    private final Context app;
    private final DownloadStore store;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, HttpCore.Control> active = new ConcurrentHashMap<>();
    private final AdaptiveController.TokenBucketLimiter globalLimiter;
    private final AtomicLong queueSeq = new AtomicLong(0L);
    private PowerManager.WakeLock wakeLock;

    private DownloadEngine(Context context) {
        this.app = context.getApplicationContext();
        this.store = DownloadStore.get(this.app);
        this.globalLimiter = new AdaptiveController.TokenBucketLimiter(() -> Settings.speedLimitKbps(this.app));
        long maxQ = System.currentTimeMillis();
        for (DownloadItem it : this.store.items()) {
            if (it.queueOrder > maxQ) maxQ = it.queueOrder;
            if (it.createdAt > maxQ) maxQ = it.createdAt;
        }
        this.queueSeq.set(maxQ);
        initWakeLock();
        registerNetworkCallback();
    }

    private long nextQueueOrder() {
        long now = System.currentTimeMillis();
        while (true) {
            long cur = this.queueSeq.get();
            long next = Math.max(now, cur + 1L);
            if (this.queueSeq.compareAndSet(cur, next)) {
                return next;
            }
        }
    }

    public static long effectiveQueueOrder(DownloadItem item) {
        if (item == null) return Long.MAX_VALUE;
        return item.queueOrder > 0L ? item.queueOrder : item.createdAt;
    }

    public synchronized int queuePosition(String id) {
        if (id == null) return -1;
        List<DownloadItem> queued = new ArrayList<>();
        for (DownloadItem it : this.store.items()) {
            if (it.status == DownloadItem.Status.QUEUED && !this.active.containsKey(it.id)) {
                queued.add(it);
            }
        }
        Collections.sort(queued, (a, b) -> {
            int p = Integer.compare(b.priority, a.priority);
            if (p != 0) return p;
            return Long.compare(effectiveQueueOrder(a), effectiveQueueOrder(b));
        });
        for (int i = 0; i < queued.size(); i++) {
            if (id.equals(queued.get(i).id)) {
                return i + 1;
            }
        }
        return -1;
    }

    public static synchronized DownloadEngine get(Context context) {
        if (instance == null) {
            instance = new DownloadEngine(context);
        }
        return instance;
    }

    private void initWakeLock() {
        try {
            PowerManager pm = (PowerManager) this.app.getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                this.wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VZDMPlus:DownloadEngine");
                this.wakeLock.setReferenceCounted(false);
            }
        } catch (Exception ignored) {
        }
    }

    private synchronized void updateWakeLock() {
        try {
            if (this.wakeLock == null) {
                return;
            }
            if (!this.active.isEmpty()) {
                if (!this.wakeLock.isHeld()) {
                    this.wakeLock.acquire(4L * 60L * 60L * 1000L);
                }
            } else if (this.wakeLock.isHeld()) {
                this.wakeLock.release();
            }
        } catch (Exception ignored) {
        }
    }

    private void applyHttpSettings() {
        HttpCore.retryCount = Settings.retryCount(this.app);
        HttpCore.timeoutMs = Settings.timeoutSeconds(this.app) * 1000;
        HttpCore.preferHttp11MultiTcp = Settings.http11MultiTcp(this.app);
        HttpCore.autoRefererOn403 = Settings.autoReferer(this.app);
        HttpCore.ignoreSslErrors = Settings.ignoreSslErrors(this.app);
        HttpCore.syncDohSettings(this.app);
    }

    static void deleteRecursive(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursive(child);
            }
        }
        file.delete();
    }

    private void ensureService() {
        try {
            this.app.startForegroundService(new Intent(this.app, DownloadService.class));
        } catch (Exception ignored) {
        }
    }

    private void notifyUi() {
        this.main.post(this.store::notifyChanged);
    }

    private String friendlyError(Throwable exc) {
        String msg = exc.getMessage();
        return (msg == null || msg.trim().isEmpty()) ? exc.getClass().getSimpleName() : msg;
    }

    public File partDir(String id) {
        File base = this.app.getExternalFilesDir(null);
        if (base == null) {
            base = this.app.getFilesDir();
        }
        return new File(new File(base, "parts"), id);
    }

    public long availableStorageBytes(File dir) {
        try {
            File target = dir;
            while (target != null && !target.exists()) {
                target = target.getParentFile();
            }
            if (target == null) {
                target = Environment.getExternalStorageDirectory();
            }
            StatFs sf = new StatFs(target.getAbsolutePath());
            return sf.getAvailableBytes();
        } catch (Exception e) {
            return Long.MAX_VALUE;
        }
    }

    private void ensureSufficientStorage(File dir, long neededBytes, String stageLabel) throws IOException {
        if (neededBytes <= 0) {
            return;
        }
        long avail = availableStorageBytes(dir);
        // Keep a 32 MB safety cushion so Android OS stays healthy
        long required = neededBytes + (32L * 1024L * 1024L);
        if (avail < required) {
            throw new IOException("Ruang penyimpanan tidak cukup saat " + stageLabel
                    + " (butuh " + Fmt.bytes(neededBytes) + ", tersedia " + Fmt.bytes(avail) + ")");
        }
    }

    public boolean isNetworkConnected() {
        try {
            ConnectivityManager cm = (ConnectivityManager) this.app.getSystemService(ConnectivityManager.class);
            if (cm == null) {
                return true;
            }
            Network net = cm.getActiveNetwork();
            if (net == null) {
                return false;
            }
            NetworkCapabilities caps = cm.getNetworkCapabilities(net);
            return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Exception e) {
            return true;
        }
    }

    public boolean isOnWifi() {
        try {
            ConnectivityManager cm = (ConnectivityManager) this.app.getSystemService(ConnectivityManager.class);
            if (cm == null) {
                return true;
            }
            Network net = cm.getActiveNetwork();
            if (net == null) {
                return false;
            }
            NetworkCapabilities caps = cm.getNetworkCapabilities(net);
            if (caps != null) {
                return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                        || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET);
            }
            return false;
        } catch (Exception e) {
            return true;
        }
    }

    private boolean isNetworkAllowedForDownload() {
        if (!isNetworkConnected()) {
            return false;
        }
        return !Settings.wifiOnly(this.app) || isOnWifi();
    }

    private void registerNetworkCallback() {
        try {
            ConnectivityManager cm = (ConnectivityManager) this.app.getSystemService(ConnectivityManager.class);
            if (cm == null) {
                return;
            }
            NetworkRequest req = new NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build();
            cm.registerNetworkCallback(req, new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network network) {
                    onNetworkStateChanged();
                }

                @Override
                public void onCapabilitiesChanged(Network network, NetworkCapabilities caps) {
                    onNetworkStateChanged();
                }

                @Override
                public void onLost(Network network) {
                    // Slight delay so WiFi->Cellular handoff settles cleanly
                    main.postDelayed(DownloadEngine.this::onNetworkStateChanged, 1200L);
                }
            });
        } catch (Exception ignored) {
        }
    }

    public synchronized void onNetworkStateChanged() {
        boolean allowed = isNetworkAllowedForDownload();
        if (!allowed) {
            // Protect cellular data on wifiOnly OR gracefully park active downloads on network drop!
            boolean shouldPark = Settings.wifiOnly(this.app) || Settings.autoResumeNetwork(this.app);
            if (shouldPark && !this.active.isEmpty()) {
                for (Map.Entry<String, HttpCore.Control> e : this.active.entrySet()) {
                    e.getValue().pauseForNetwork();
                }
            }
            notifyUi();
            return;
        }
        // Network is back & allowed -> automatically wake WAITING_NETWORK items!
        boolean wokeAny = false;
        for (DownloadItem item : this.store.items()) {
            if (item.status == DownloadItem.Status.WAITING_NETWORK) {
                item.status = DownloadItem.Status.QUEUED;
                item.statusDetail = null;
                item.addLog("Jaringan kembali — otomatis melanjutkan");
                wokeAny = true;
            }
        }
        if (wokeAny) {
            this.store.saveNow();
            notifyUi();
            ensureService();
        }
        pump();
    }

    public synchronized void pump() {
        applyHttpSettings();
        if (!isNetworkAllowedForDownload()) {
            notifyUi();
            return;
        }
        int maxConcurrent = Settings.maxConcurrent(this.app);
        while (this.active.size() < maxConcurrent) {
            DownloadItem best = null;
            long bestOrder = Long.MAX_VALUE;
            for (DownloadItem item : this.store.items()) {
                if (item.status == DownloadItem.Status.QUEUED && !this.active.containsKey(item.id)) {
                    long itemOrder = effectiveQueueOrder(item);
                    if (best == null
                            || item.priority > best.priority
                            || (item.priority == best.priority && itemOrder < bestOrder)) {
                        best = item;
                        bestOrder = itemOrder;
                    }
                }
            }
            if (best == null) {
                break;
            }
            final DownloadItem target = best;
            final HttpCore.Control control = new HttpCore.Control();
            this.active.put(target.id, control);
            updateWakeLock();
            new Thread(() -> runDownload(target, control),
                    "dm-" + target.id.substring(0, Math.min(8, target.id.length()))).start();
        }
    }

    private void runDownload(DownloadItem item, HttpCore.Control control) {
        if (control.isStopped()) {
            this.active.remove(item.id, control);
            pump();
            return;
        }
        item.status = DownloadItem.Status.DOWNLOADING;
        item.error = null;
        item.speedBps = 0L;
        item.activeWorkers = 0;
        item.allowedWorkers = item.threads;
        item.statusDetail = item.downloadedBytes() > 0L
                ? "Membaca berkas unduhan sebelumnya..."
                : "Menghubungkan ke server...";
        this.store.saveNow();
        notifyUi();

        try {
            if (item.isHls || HlsPlaylist.isHlsUrl(item.url) || DashPlaylist.isDashUrl(item.url)) {
                runHlsItem(item, control);
            } else {
                boolean switchedToHls = runFileItem(item, control);
                if (switchedToHls) {
                    runHlsItem(item, control);
                }
            }
            item.status = DownloadItem.Status.COMPLETED;
            item.completedAt = System.currentTimeMillis();
            item.speedBps = 0L;
            item.activeWorkers = 0;
            item.statusDetail = null;
            item.error = null;
            item.addLog("Download selesai (" + Fmt.bytes(item.totalBytes) + ")");
            notifyFinished(item, true);
        } catch (HttpCore.PausedException pe) {
            if (this.store.byId(item.id) != null) {
                if (control.isNetworkWaiting()) {
                    item.status = DownloadItem.Status.WAITING_NETWORK;
                    item.statusDetail = Settings.wifiOnly(this.app) && !isOnWifi()
                            ? "Menunggu WiFi..."
                            : "Menunggu jaringan...";
                    item.addLog("Dijeda otomatis (menunggu jaringan/WiFi)");
                } else if (item.status != DownloadItem.Status.QUEUED) {
                    item.status = DownloadItem.Status.PAUSED;
                    item.statusDetail = null;
                }
            }
            item.speedBps = 0L;
            item.activeWorkers = 0;
        } catch (Exception e) {
            if (control.isNetworkWaiting()) {
                if (this.store.byId(item.id) != null) {
                    item.status = DownloadItem.Status.WAITING_NETWORK;
                    item.statusDetail = Settings.wifiOnly(this.app) && !isOnWifi()
                            ? "Menunggu WiFi..."
                            : "Menunggu jaringan...";
                }
            } else if (control.isStopped()) {
                if (this.store.byId(item.id) != null && item.status != DownloadItem.Status.QUEUED) {
                    item.status = DownloadItem.Status.PAUSED;
                    item.statusDetail = null;
                }
            } else if (Settings.autoResumeNetwork(this.app) && !isNetworkConnected()) {
                // Network vanished right as an IOException happened -> park cleanly instead of FAILED!
                if (this.store.byId(item.id) != null) {
                    item.status = DownloadItem.Status.WAITING_NETWORK;
                    item.statusDetail = "Koneksi terputus, menunggu jaringan...";
                    item.addLog("Jaringan putus — menunggu koneksi kembali");
                }
            } else {
                item.status = DownloadItem.Status.FAILED;
                item.error = friendlyError(e);
                item.statusDetail = null;
                item.addLog("Gagal: " + item.error);
                notifyFinished(item, false);
            }
            item.speedBps = 0L;
            item.activeWorkers = 0;
        } finally {
            syncItemFromDisk(item);
            this.active.remove(item.id, control);
            updateWakeLock();
            this.store.saveNow();
            notifyUi();
            pump();
        }
    }

    private boolean runFileItem(final DownloadItem item, HttpCore.Control control) throws IOException {
        File pDir = partDir(item.id);
        SmartTransferRunner.FileTransferState state = new SmartTransferRunner.FileTransferState();
        state.originalUrl = item.url;
        state.finalUrl = item.finalUrl;
        state.headers.putAll(item.headers);
        state.fileName = item.fileName;
        state.mimeType = item.mimeType;
        state.etag = item.etag;
        state.lastModified = item.lastModified;
        state.totalBytes = item.totalBytes;
        state.threads = item.threads;
        state.chunkSizeMb = Settings.chunkSizeMb(this.app);
        state.supportsRange = item.supportsRange;
        state.probed = item.probed;
        state.useSingleFile = item.useSingleFile;
        state.workStealingEnabled = Settings.workStealing(this.app);
        state.adaptiveConcurrencyEnabled = Settings.adaptiveConcurrency(this.app);
        state.chunks = item.chunks;
        state.partDir = pDir;

        // Pre-flight check if total size is already known
        if (state.totalBytes > 0) {
            long existing = SmartTransferRunner.syncDiskProgress(state);
            long remaining = Math.max(0L, state.totalBytes - existing);
            ensureSufficientStorage(pDir, remaining, "mengunduh");
        }

        final long[] lastUiNotify = {0L};
        long verifiedBytes = SmartTransferRunner.executeFile(state, control, this.globalLimiter,
                new SmartTransferRunner.TransferListener() {
                    @Override
                    public void onStateUpdated(SmartTransferRunner.FileTransferState st) {
                        item.finalUrl = st.finalUrl;
                        if (st.fileName != null && !st.fileName.trim().isEmpty()) {
                            String unique = uniqueDisplayName(st.fileName, item.id);
                            item.fileName = unique;
                            st.fileName = unique;
                        }
                        item.mimeType = st.mimeType;
                        item.etag = st.etag;
                        item.lastModified = st.lastModified;
                        item.totalBytes = st.totalBytes;
                        item.supportsRange = st.supportsRange;
                        item.probed = st.probed;
                        item.useSingleFile = st.useSingleFile;
                        item.chunks = st.chunks;
                        item.headers.clear();
                        item.headers.putAll(st.headers);
                        if (st.isHlsDetected) {
                            item.isHls = true;
                            item.url = st.originalUrl;
                        }
                        store.saveNow();
                        notifyUi();
                    }

                    @Override
                    public void onMetrics(long downloadedBytes, long currentBps, long avgBps, long peakBps,
                                          int activeWorkers, int allowedWorkers, int stealCount, String detail) {
                        if (control.isStopped()) {
                            return;
                        }
                        String prevDetail = item.statusDetail;
                        item.downloadedCache = downloadedBytes;
                        item.speedBps = currentBps;
                        item.avgSpeedBps = avgBps;
                        item.peakSpeedBps = peakBps;
                        item.activeWorkers = activeWorkers;
                        item.allowedWorkers = allowedWorkers;
                        item.stealCount = stealCount;
                        item.statusDetail = detail;
                        boolean detailChanged = (prevDetail == null ? detail != null : !prevDetail.equals(detail));
                        long now = System.currentTimeMillis();
                        if (detailChanged || now - lastUiNotify[0] >= 350L) {
                            lastUiNotify[0] = now;
                            store.saveThrottled();
                            notifyUi();
                        }
                    }

                    @Override
                    public void onStatus(String detail) {
                        if (control.isStopped()) {
                            return;
                        }
                        item.statusDetail = detail;
                        lastUiNotify[0] = System.currentTimeMillis();
                        notifyUi();
                    }

                    @Override
                    public void onLog(String message) {
                        item.addLog(message);
                    }
                });

        if (state.isHlsDetected || verifiedBytes < 0) {
            return true; // Caller hands off to runHlsItem
        }

        item.totalBytes = verifiedBytes;
        item.chunks = state.chunks;
        finishToDownloads(item, pDir, state.useSingleFile, false, state.chunks.size());
        return false;
    }

    private void runHlsItem(final DownloadItem item, HttpCore.Control control) throws IOException {
        item.isHls = true;
        File pDir = partDir(item.id);

        SmartTransferRunner.HlsTransferState state = new SmartTransferRunner.HlsTransferState();
        state.playlistUrl = item.url;
        state.dashVariantId = item.hlsVariantLabel;
        state.headers.putAll(item.headers);
        state.threads = item.threads;
        state.adaptiveConcurrencyEnabled = Settings.adaptiveConcurrency(this.app);
        state.partDir = pDir;
        state.segmentTracker = item.chunks;

        final long[] lastUiNotify = {0L};
        long totalBytes = SmartTransferRunner.executeHls(state, control, this.globalLimiter,
                new SmartTransferRunner.HlsListener() {
                    @Override
                    public void onHlsProbed(HlsPlaylist.MediaPlaylist media, List<ChunkPlanner.Chunk> tracker) {
                        item.chunks = tracker;
                        item.hlsSegmentCount = media.segments.size();
                        item.hlsFmp4 = media.isFmp4;
                        item.hlsEncrypted = media.hasEncryption;
                        item.hlsDurationSec = media.totalDurationSec;
                        item.probed = true;

                        String ext = media.isFmp4 ? ".mp4" : ".ts";
                        item.mimeType = media.isFmp4 ? "video/mp4" : "video/mp2t";
                        if (item.fileName == null || item.fileName.trim().isEmpty()) {
                            String base = HttpCore.fileNameFromUrl(item.url);
                            if (base != null) {
                                base = base.replaceAll("(?i)\\.(m3u8?|mpd)$", "");
                            }
                            if (base == null || base.isEmpty()) {
                                base = "video";
                            }
                            item.fileName = base + ext;
                        } else if (item.fileName.toLowerCase(Locale.US).endsWith(".m3u8")
                                || item.fileName.toLowerCase(Locale.US).endsWith(".m3u")
                                || item.fileName.toLowerCase(Locale.US).endsWith(".mpd")) {
                            item.fileName = item.fileName.replaceAll("(?i)\\.(m3u8?|mpd)$", "") + ext;
                        } else if (media.isFmp4 && item.fileName.toLowerCase(Locale.US).endsWith(".ts")) {
                            item.fileName = item.fileName.substring(0, item.fileName.length() - 3) + ".mp4";
                        }
                        item.fileName = uniqueDisplayName(item.fileName, item.id);

                        store.saveNow();
                        notifyUi();
                    }

                    @Override
                    public void onHlsMetrics(long downloadedBytes, int completedSegments, int totalSegments,
                                             long currentBps, long avgBps, long peakBps,
                                             int activeWorkers, String detail) {
                        if (control.isStopped()) {
                            return;
                        }
                        String prevDetail = item.statusDetail;
                        item.downloadedCache = downloadedBytes;
                        item.hlsDoneSegments = completedSegments;
                        item.hlsSegmentCount = totalSegments;
                        item.speedBps = currentBps;
                        item.avgSpeedBps = avgBps;
                        item.peakSpeedBps = peakBps;
                        item.activeWorkers = activeWorkers;
                        item.statusDetail = detail;
                        boolean detailChanged = (prevDetail == null ? detail != null : !prevDetail.equals(detail));
                        long now = System.currentTimeMillis();
                        if (detailChanged || now - lastUiNotify[0] >= 350L) {
                            lastUiNotify[0] = now;
                            store.saveThrottled();
                            notifyUi();
                        }
                    }

                    @Override
                    public void onHlsStatus(String detail) {
                        if (control.isStopped()) {
                            return;
                        }
                        item.statusDetail = detail;
                        lastUiNotify[0] = System.currentTimeMillis();
                        notifyUi();
                    }

                    @Override
                    public void onLog(String message) {
                        item.addLog(message);
                    }
                });

        item.totalBytes = totalBytes;
        finishToDownloads(item, pDir, false, state.media != null && state.media.initMapUrl != null,
                state.media != null ? state.media.segments.size() : item.chunks.size());
    }

    private void finishToDownloads(
            final DownloadItem item,
            File partDir,
            boolean singleFile,
            boolean hasHlsInit,
            int partCount
    ) throws IOException {
        item.status = DownloadItem.Status.MERGING;
        item.mergePercent = 0;
        item.speedBps = 0L;
        item.statusDetail = "Menyimpan ke folder Download...";
        notifyUi();

        String mime = item.mimeType;
        if (mime == null) {
            String ext = MimeTypeMap.getFileExtensionFromUrl(item.fileName);
            mime = ext != null ? MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.toLowerCase(Locale.US)) : null;
            if (mime == null) {
                mime = "application/octet-stream";
            }
            item.mimeType = mime;
        }

        String sub = Settings.subfolder(this.app);
        if (Settings.autoCategorize(this.app)) {
            String cat = Fmt.categoryFor(item.fileName, mime);
            sub = sub.isEmpty() ? cat : (sub + "/" + cat);
        }
        String relPath = Environment.DIRECTORY_DOWNLOADS + (sub.isEmpty() ? "" : "/" + sub);
        item.savedRelativePath = relPath;

        ensureSufficientStorage(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                item.totalBytes, "menyimpan ke Download");

        boolean wantSha = Settings.autoSha256(this.app)
                || (item.expectedSha256 != null && !item.expectedSha256.trim().isEmpty());

        SmartTransferRunner.CopyProgress copyCb = (copied, total) -> {
            int pct = total > 0 ? (int) Math.min(100L, (copied * 100L) / total) : 100;
            item.mergePercent = pct;
            item.statusDetail = "Menyimpan " + pct + "%...";
            notifyUi();
        };

        String computedHash;
        ContentResolver resolver = this.app.getContentResolver();
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Downloads.DISPLAY_NAME, item.fileName);
            cv.put(MediaStore.Downloads.MIME_TYPE, mime);
            cv.put(MediaStore.Downloads.RELATIVE_PATH, relPath);
            cv.put(MediaStore.Downloads.IS_PENDING, 1);

            Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) {
                throw new IOException("Gagal membuat file di folder Download");
            }
            item.pendingUri = uri.toString();
            this.store.saveNow();

            try {
                try (OutputStream out = resolver.openOutputStream(uri)) {
                    if (out == null) {
                        throw new IOException("Gagal menulis ke folder Download");
                    }
                    computedHash = SmartTransferRunner.copyToOutput(
                            partDir, singleFile, hasHlsInit, partCount, item.totalBytes, wantSha, out, copyCb);
                }
                ContentValues doneCv = new ContentValues();
                doneCv.put(MediaStore.Downloads.IS_PENDING, 0);
                resolver.update(uri, doneCv, null, null);
                item.completedUri = uri.toString();
                item.pendingUri = null;
            } catch (IOException e) {
                try {
                    resolver.delete(uri, null, null);
                } catch (Exception ignored) {
                }
                throw e;
            }
        } else {
            File dlRoot = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            File targetDir = sub.isEmpty() ? dlRoot : new File(dlRoot, sub);
            if (!targetDir.exists()) {
                targetDir.mkdirs();
            }
            File outFile = uniqueFile(targetDir, item.fileName);
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                computedHash = SmartTransferRunner.copyToOutput(
                        partDir, singleFile, hasHlsInit, partCount, item.totalBytes, wantSha, fos, copyCb);
            }
            MediaScannerConnection.scanFile(this.app,
                    new String[]{outFile.getAbsolutePath()}, new String[]{mime}, null);
            item.completedUri = Uri.fromFile(outFile).toString();
        }

        if (computedHash != null) {
            item.computedSha256 = computedHash;
            if (item.expectedSha256 != null && !item.expectedSha256.trim().isEmpty()) {
                boolean matched = computedHash.equalsIgnoreCase(item.expectedSha256.trim());
                item.checksumMatched = matched;
                item.addLog(matched
                        ? "SHA-256 cocok"
                        : "SHA-256 tidak cocok (" + computedHash.substring(0, 12) + "...)");
            } else {
                item.addLog("SHA-256: " + computedHash.substring(0, 16) + "...");
            }
        }

        deleteRecursive(partDir);
    }

    private void syncItemFromDisk(DownloadItem item) {
        if (item.isHls) {
            return;
        }
        SmartTransferRunner.FileTransferState st = new SmartTransferRunner.FileTransferState();
        st.useSingleFile = item.useSingleFile;
        st.chunks = item.chunks;
        st.partDir = partDir(item.id);
        item.downloadedCache = SmartTransferRunner.syncDiskProgress(st);
    }

    private File uniqueFile(File dir, String name) {
        File candidate = new File(dir, name);
        if (!candidate.exists()) {
            return candidate;
        }
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int i = 1; i < 1000; i++) {
            candidate = new File(dir, stem + " (" + i + ")" + ext);
            if (!candidate.exists()) {
                return candidate;
            }
        }
        return candidate;
    }

    private void notifyFinished(DownloadItem item, boolean success) {
        if (!Settings.notifyComplete(this.app)) {
            return;
        }
        try {
            NotificationManager nm = (NotificationManager) this.app.getSystemService(NotificationManager.class);
            if (nm == null) {
                return;
            }
            if (nm.getNotificationChannel("complete") == null) {
                nm.createNotificationChannel(
                        new NotificationChannel("complete", "Download selesai", NotificationManager.IMPORTANCE_DEFAULT));
            }
            Intent intent = new Intent(this.app, MainActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent pi = PendingIntent.getActivity(this.app, item.id.hashCode(), intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

            int defaults = 0;
            if (Settings.notifySound(this.app)) defaults |= Notification.DEFAULT_SOUND;
            if (Settings.notifyVibrate(this.app)) defaults |= Notification.DEFAULT_VIBRATE;

            String title = success ? "Download selesai" : "Download gagal";
            if (success && Boolean.FALSE.equals(item.checksumMatched)) {
                title = "Selesai (SHA-256 tidak cocok!)";
            }
            Notification n = new Notification.Builder(this.app, "complete")
                    .setSmallIcon(success ? android.R.drawable.stat_sys_download_done : android.R.drawable.stat_notify_error)
                    .setContentTitle(title)
                    .setContentText(item.fileName != null ? item.fileName : item.url)
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .setDefaults(defaults)
                    .build();
            nm.notify(Math.abs(item.id.hashCode() % 1000) + 2000, n);
        } catch (Exception ignored) {
        }
    }

    // === Public Control API ===

    public DownloadItem add(String url, String fileName, int threads, Map<String, String> headers) {
        return add(url, fileName, threads, headers, null, null);
    }

    public DownloadItem add(
            String url,
            String fileName,
            int threads,
            Map<String, String> headers,
            String expectedSha256,
            String hlsVariantLabel
    ) {
        return addInternal(url, null, fileName, threads, headers, expectedSha256, hlsVariantLabel,
                -1L, null, null, null, true);
    }

    public DownloadItem addProbed(
            String url,
            String probedFinalUrl,
            String fileName,
            int threads,
            Map<String, String> headers,
            String expectedSha256,
            String hlsVariantLabel,
            long knownSize,
            String knownMime,
            Boolean knownSupportsRange,
            String knownEtag,
            boolean startNow
    ) {
        return addInternal(url, probedFinalUrl, fileName, threads, headers, expectedSha256, hlsVariantLabel,
                knownSize, knownMime, knownSupportsRange, knownEtag, startNow);
    }

    public DownloadItem addSaved(
            String url,
            String fileName,
            int threads,
            Map<String, String> headers,
            String expectedSha256,
            String hlsVariantLabel,
            long knownSize,
            String knownMime
    ) {
        return addInternal(url, null, fileName, threads, headers, expectedSha256, hlsVariantLabel,
                knownSize, knownMime, null, null, false);
    }

    private synchronized DownloadItem addInternal(
            String url,
            String probedFinalUrl,
            String fileName,
            int threads,
            Map<String, String> headers,
            String expectedSha256,
            String hlsVariantLabel,
            long knownSize,
            String knownMime,
            Boolean knownSupportsRange,
            String knownEtag,
            boolean startNow
    ) {
        DownloadItem item = new DownloadItem();
        item.url = url.trim();
        String rawName = (fileName == null || fileName.trim().isEmpty()) ? null : HttpCore.sanitize(fileName.trim());
        item.fileName = rawName != null ? uniqueDisplayName(rawName, item.id) : null;
        item.threads = Math.max(1, Math.min(32, threads));
        item.isHls = HlsPlaylist.isHlsUrl(item.url) || DashPlaylist.isDashUrl(item.url);
        item.useSingleFile = !item.isHls;
        item.expectedSha256 = (expectedSha256 == null || expectedSha256.trim().isEmpty()) ? null : expectedSha256.trim();
        item.hlsVariantLabel = hlsVariantLabel;
        if (knownSize > 0L) item.totalBytes = knownSize;
        if (knownMime != null && !knownMime.isEmpty()) item.mimeType = knownMime;
        if (probedFinalUrl != null && !probedFinalUrl.isEmpty()) item.finalUrl = probedFinalUrl;
        if (knownEtag != null && !knownEtag.isEmpty()) item.etag = knownEtag;
        if (!item.isHls && knownSupportsRange != null && knownMime != null
                && !knownMime.contains("text/html") && !knownMime.contains("xhtml")) {
            item.supportsRange = knownSupportsRange;
            item.probed = true;
            if (!item.supportsRange || item.totalBytes <= 0L) {
                item.useSingleFile = false;
                List<ChunkPlanner.Chunk> single = new ArrayList<>();
                single.add(new ChunkPlanner.Chunk(0L, item.totalBytes > 0L ? item.totalBytes - 1L : -1L, 0L));
                item.chunks = single;
            } else {
                item.useSingleFile = true;
                item.chunks = ChunkPlanner.plan(item.totalBytes, item.threads,
                        Settings.chunkSizeMb(this.app), Settings.workStealing(this.app));
            }
        }
        if (headers != null) {
            item.headers.putAll(headers);
        }
        String customUa = Settings.customUserAgent(this.app);
        if (!customUa.isEmpty() && !item.headers.containsKey("User-Agent")) {
            item.headers.put("User-Agent", customUa);
        }
        long seq = nextQueueOrder();
        item.createdAt = seq;
        if (startNow) {
            item.status = DownloadItem.Status.QUEUED;
            item.queueOrder = seq;
            item.addLog("Ditambahkan ke antrean (" + item.threads + " koneksi)");
            this.store.add(item);
            ensureService();
            pump();
        } else {
            item.status = DownloadItem.Status.PAUSED;
            item.queueOrder = 0L;
            item.addLog("Disimpan untuk diunduh nanti (" + item.threads + " koneksi)");
            this.store.add(item);
            notifyUi();
        }
        return item;
    }

    public int addBatch(List<String> urls, int threads, Map<String, String> headers) {
        return addBatchInternal(urls, threads, headers, true);
    }

    public int addBatchSaved(List<String> urls, int threads, Map<String, String> headers) {
        return addBatchInternal(urls, threads, headers, false);
    }

    private synchronized int addBatchInternal(List<String> urls, int threads, Map<String, String> headers, boolean startNow) {
        int added = 0;
        for (String u : urls) {
            if (u != null && !u.trim().isEmpty()) {
                addInternal(u.trim(), null, null, threads, headers, null, null,
                        -1L, null, null, null, startNow);
                added++;
            }
        }
        return added;
    }

    public DownloadItem findDuplicate(String url) {
        return this.store.findByUrl(url);
    }

    public synchronized void pause(String id) {
        DownloadItem item = this.store.byId(id);
        if (item == null) {
            return;
        }
        HttpCore.Control ctrl = this.active.get(id);
        if (ctrl != null) {
            ctrl.stop(false);
        }
        if (item.status == DownloadItem.Status.QUEUED
                || item.status == DownloadItem.Status.DOWNLOADING
                || item.status == DownloadItem.Status.WAITING_NETWORK) {
            item.status = DownloadItem.Status.PAUSED;
            item.speedBps = 0L;
            item.activeWorkers = 0;
            item.statusDetail = null;
            this.store.saveNow();
            notifyUi();
        }
    }

    public void pauseAll() {
        for (DownloadItem item : this.store.items()) {
            if (item.status == DownloadItem.Status.DOWNLOADING
                    || item.status == DownloadItem.Status.QUEUED
                    || item.status == DownloadItem.Status.WAITING_NETWORK) {
                pause(item.id);
            }
        }
    }

    public synchronized void resume(String id) {
        DownloadItem item = this.store.byId(id);
        if (item == null || item.status == DownloadItem.Status.COMPLETED) {
            return;
        }
        HttpCore.Control existing = this.active.get(id);
        if (existing != null && !existing.isStopped()) {
            return;
        }
        item.status = DownloadItem.Status.QUEUED;
        item.queueOrder = nextQueueOrder();
        item.error = null;
        item.statusDetail = existing != null
                ? "Menyiapkan kelanjutan..."
                : (item.downloadedBytes() > 0L ? "Membaca berkas unduhan sebelumnya..." : "Menyiapkan koneksi...");
        this.store.saveNow();
        notifyUi();
        ensureService();
        if (existing == null) {
            pump();
        }
    }

    public synchronized int resumeAll() {
        List<DownloadItem> targets = new ArrayList<>();
        for (DownloadItem item : this.store.items()) {
            if (item.status == DownloadItem.Status.PAUSED
                    || item.status == DownloadItem.Status.FAILED
                    || item.status == DownloadItem.Status.WAITING_NETWORK) {
                targets.add(item);
            }
        }
        Collections.sort(targets, (a, b) -> Long.compare(a.createdAt, b.createdAt));
        for (DownloadItem item : targets) {
            item.status = DownloadItem.Status.QUEUED;
            item.queueOrder = nextQueueOrder();
            item.error = null;
            item.statusDetail = item.downloadedBytes() > 0L
                    ? "Membaca berkas unduhan sebelumnya..."
                    : "Menyiapkan koneksi...";
        }
        int count = targets.size();
        if (count > 0) {
            this.store.saveNow();
            notifyUi();
            ensureService();
            pump();
        }
        return count;
    }

    public synchronized int retryAllFailed() {
        List<DownloadItem> targets = new ArrayList<>();
        for (DownloadItem item : this.store.items()) {
            if (item.status == DownloadItem.Status.FAILED) {
                targets.add(item);
            }
        }
        Collections.sort(targets, (a, b) -> Long.compare(a.createdAt, b.createdAt));
        for (DownloadItem item : targets) {
            item.status = DownloadItem.Status.QUEUED;
            item.queueOrder = nextQueueOrder();
            item.error = null;
            item.statusDetail = item.downloadedBytes() > 0L
                    ? "Membaca berkas unduhan sebelumnya..."
                    : "Menyiapkan koneksi...";
        }
        int count = targets.size();
        if (count > 0) {
            this.store.saveNow();
            notifyUi();
            ensureService();
            pump();
        }
        return count;
    }

    /**
     * IDM-style "Refresh Download Address": replaces an expired signed URL while keeping
     * all downloaded chunks/bytes intact, then automatically resumes!
     */
    public boolean updateUrl(String id, String newUrl) {
        DownloadItem item = this.store.byId(id);
        if (item == null || newUrl == null || newUrl.trim().isEmpty()) {
            return false;
        }
        pause(id);
        item.url = newUrl.trim();
        item.finalUrl = null;
        item.error = null;
        item.etag = null; // Allow fresh CDN ETag while size verification protects integrity!
        item.addLog("Link sumber diperbarui manual (resume utuh)");
        this.store.saveNow();
        notifyUi();
        resume(id);
        return true;
    }

    public void updateThreads(String id, int newThreads) {
        DownloadItem item = this.store.byId(id);
        if (item == null) {
            return;
        }
        item.threads = Math.max(1, Math.min(32, newThreads));
        item.addLog("Jumlah koneksi diubah ke " + item.threads);
        this.store.saveNow();
        notifyUi();
    }

    public void prioritize(String id) {
        DownloadItem item = this.store.byId(id);
        if (item == null || item.status == DownloadItem.Status.COMPLETED) {
            return;
        }
        int maxP = 0;
        for (DownloadItem other : this.store.items()) {
            if (other.priority > maxP) {
                maxP = other.priority;
            }
        }
        item.priority = maxP + 1;
        item.addLog("Diprioritaskan ke antrean paling atas");
        this.store.saveNow();
        if (item.status == DownloadItem.Status.PAUSED || item.status == DownloadItem.Status.FAILED) {
            resume(id);
        } else {
            notifyUi();
            pump();
        }
    }

    public String computeSha256ForCompleted(DownloadItem item) throws IOException {
        if (item == null || item.completedUri == null) {
            throw new IOException("File selesai tidak tersedia");
        }
        try (InputStream in = this.app.getContentResolver().openInputStream(Uri.parse(item.completedUri))) {
            if (in == null) {
                throw new IOException("Gagal membuka file");
            }
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[262144];
            int r;
            while ((r = in.read(buf)) >= 0) {
                if (r > 0) {
                    md.update(buf, 0, r);
                }
            }
            String hex = SmartTransferRunner.toHex(md.digest());
            item.computedSha256 = hex;
            if (item.expectedSha256 != null && !item.expectedSha256.trim().isEmpty()) {
                item.checksumMatched = hex.equalsIgnoreCase(item.expectedSha256.trim());
            }
            this.store.saveNow();
            notifyUi();
            return hex;
        } catch (IOException ioe) {
            throw ioe;
        } catch (Exception e) {
            throw new IOException("Gagal menghitung SHA-256: " + e.getMessage(), e);
        }
    }

    public void delete(final DownloadItem item, final boolean deleteFinalFile) {
        HttpCore.Control ctrl = this.active.get(item.id);
        if (ctrl != null) {
            ctrl.stop(true);
        }
        this.store.remove(item);
        new Thread(() -> {
            long deadline = System.currentTimeMillis() + 15_000L;
            while (this.active.containsKey(item.id) && System.currentTimeMillis() < deadline) {
                try {
                    Thread.sleep(100L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            for (int i = 0; i < 5; i++) {
                deleteRecursive(partDir(item.id));
                deleteRecursive(new File(this.app.getCacheDir(), item.id));
                File extCache = this.app.getExternalCacheDir();
                if (extCache != null) {
                    deleteRecursive(new File(extCache, item.id));
                }
                if (!partDir(item.id).exists()) {
                    break;
                }
                try {
                    Thread.sleep(250L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            if (item.pendingUri != null) {
                try {
                    this.app.getContentResolver().delete(Uri.parse(item.pendingUri), null, null);
                } catch (Exception ignored) {
                }
            }
            if (deleteFinalFile && item.completedUri != null) {
                try {
                    this.app.getContentResolver().delete(Uri.parse(item.completedUri), null, null);
                } catch (Exception ignored) {
                }
            }
        }, "dm-delete").start();
    }

    public void deleteBatch(final List<DownloadItem> items, final boolean deleteFinalFiles) {
        if (items == null || items.isEmpty()) {
            return;
        }
        final List<DownloadItem> snapshot = new ArrayList<>(items);
        for (DownloadItem item : snapshot) {
            HttpCore.Control ctrl = this.active.get(item.id);
            if (ctrl != null) {
                ctrl.stop(true);
            }
            this.store.removeSilent(item);
        }
        this.store.saveNow();
        notifyUi();

        new Thread(() -> {
            for (DownloadItem item : snapshot) {
                long deadline = System.currentTimeMillis() + 8_000L;
                while (this.active.containsKey(item.id) && System.currentTimeMillis() < deadline) {
                    try {
                        Thread.sleep(80L);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
                for (int i = 0; i < 4; i++) {
                    deleteRecursive(partDir(item.id));
                    deleteRecursive(new File(this.app.getCacheDir(), item.id));
                    File extCache = this.app.getExternalCacheDir();
                    if (extCache != null) {
                        deleteRecursive(new File(extCache, item.id));
                    }
                    if (!partDir(item.id).exists()) {
                        break;
                    }
                    try {
                        Thread.sleep(200L);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
                if (item.pendingUri != null) {
                    try {
                        this.app.getContentResolver().delete(Uri.parse(item.pendingUri), null, null);
                    } catch (Exception ignored) {
                    }
                }
                if (deleteFinalFiles && item.completedUri != null) {
                    try {
                        this.app.getContentResolver().delete(Uri.parse(item.completedUri), null, null);
                    } catch (Exception ignored) {
                    }
                }
            }
        }, "dm-delete-batch").start();
    }

    public void pauseBatch(List<DownloadItem> items) {
        if (items == null) return;
        for (DownloadItem item : items) {
            pause(item.id);
        }
    }

    public synchronized void resumeBatch(List<DownloadItem> items) {
        if (items == null) return;
        List<DownloadItem> targets = new ArrayList<>();
        for (DownloadItem item : items) {
            if (item.status == DownloadItem.Status.PAUSED
                    || item.status == DownloadItem.Status.FAILED
                    || item.status == DownloadItem.Status.WAITING_NETWORK) {
                targets.add(item);
            }
        }
        Collections.sort(targets, (a, b) -> Long.compare(a.createdAt, b.createdAt));
        for (DownloadItem item : targets) {
            item.status = DownloadItem.Status.QUEUED;
            item.queueOrder = nextQueueOrder();
            item.error = null;
            item.statusDetail = item.downloadedBytes() > 0L
                    ? "Membaca berkas unduhan sebelumnya..."
                    : "Menyiapkan koneksi...";
        }
        if (!targets.isEmpty()) {
            this.store.saveNow();
            notifyUi();
            ensureService();
            pump();
        }
    }

    private static final Pattern NUMBERED_STEM = Pattern.compile("^(.*)\\s\\((\\d+)\\)$");

    /**
     * Generates a distinct filename if any existing download (active, paused, failed, or completed)
     * already uses the same name, e.g. "file.zip" -> "file (2).zip" -> "file (3).zip".
     */
    public synchronized String uniqueDisplayName(String desired, String excludeId) {
        String clean = HttpCore.sanitize(desired);
        if (clean == null || clean.isEmpty()) {
            clean = "download";
        }
        Set<String> used = new HashSet<>();
        for (DownloadItem it : this.store.items()) {
            if (excludeId != null && excludeId.equals(it.id)) {
                continue;
            }
            if (it.fileName != null && !it.fileName.isEmpty()) {
                used.add(it.fileName.toLowerCase(Locale.US));
            }
        }
        if (!used.contains(clean.toLowerCase(Locale.US))) {
            return clean;
        }

        String stem;
        String ext;
        String lower = clean.toLowerCase(Locale.US);
        if (lower.endsWith(".tar.gz") || lower.endsWith(".tar.xz") || lower.endsWith(".tar.bz2") || lower.endsWith(".tar.zst")) {
            int idx = lower.lastIndexOf(".tar.");
            stem = clean.substring(0, idx);
            ext = clean.substring(idx);
        } else {
            int dot = clean.lastIndexOf('.');
            if (dot > 0 && dot < clean.length() - 1) {
                stem = clean.substring(0, dot);
                ext = clean.substring(dot);
            } else {
                stem = clean;
                ext = "";
            }
        }

        Matcher m = NUMBERED_STEM.matcher(stem);
        if (m.matches()) {
            stem = m.group(1);
        }

        for (int n = 2; n < 10000; n++) {
            String candidate = stem + " (" + n + ")" + ext;
            if (!used.contains(candidate.toLowerCase(Locale.US))) {
                return candidate;
            }
        }
        return stem + " (" + (System.currentTimeMillis() % 100000L) + ")" + ext;
    }

    private File partsRootDir() {
        File base = this.app.getExternalFilesDir(null);
        if (base == null) {
            base = this.app.getFilesDir();
        }
        return new File(base, "parts");
    }

    private static long dirSize(File f) {
        if (f == null || !f.exists()) return 0L;
        if (f.isFile()) return f.length();
        long sum = 0L;
        File[] children = f.listFiles();
        if (children != null) {
            for (File c : children) {
                sum += dirSize(c);
            }
        }
        return sum;
    }

    private static void clearDirContents(File dir) {
        if (dir == null || !dir.exists() || !dir.isDirectory()) return;
        File[] children = dir.listFiles();
        if (children != null) {
            for (File c : children) {
                deleteRecursive(c);
            }
        }
    }

    public long appCacheSizeBytes() {
        long total = dirSize(this.app.getCacheDir());
        total += dirSize(this.app.getExternalCacheDir());

        // Also count orphan part folders whose download IDs are no longer in DownloadStore
        Set<String> liveIds = new HashSet<>();
        for (DownloadItem it : this.store.items()) {
            liveIds.add(it.id);
        }
        File pRoot = partsRootDir();
        File[] partDirs = pRoot.exists() ? pRoot.listFiles() : null;
        if (partDirs != null) {
            for (File d : partDirs) {
                if (!liveIds.contains(d.getName()) && !this.active.containsKey(d.getName())) {
                    total += dirSize(d);
                }
            }
        }
        return total;
    }

    /**
     * Clears app internal/external cache, orphan temp part folders (never touching active/paused items),
     * crash log, and idle HTTP connections. Returns total bytes freed.
     */
    public long clearAppCache() {
        long before = appCacheSizeBytes();
        clearDirContents(this.app.getCacheDir());
        clearDirContents(this.app.getExternalCacheDir());

        Set<String> liveIds = new HashSet<>();
        for (DownloadItem it : this.store.items()) {
            liveIds.add(it.id);
        }
        File pRoot = partsRootDir();
        File[] partDirs = pRoot.exists() ? pRoot.listFiles() : null;
        if (partDirs != null) {
            for (File d : partDirs) {
                if (!liveIds.contains(d.getName()) && !this.active.containsKey(d.getName())) {
                    deleteRecursive(d);
                }
            }
        }
        CrashLog.readAndClear(this.app);
        HttpCore.clearIdleCache();

        long after = appCacheSizeBytes();
        return Math.max(0L, before - after);
    }

    public int clearCompleted() {
        int count = 0;
        for (DownloadItem item : this.store.items()) {
            if (item.status == DownloadItem.Status.COMPLETED) {
                this.store.remove(item);
                deleteRecursive(partDir(item.id));
                count++;
            }
        }
        return count;
    }

    public List<DownloadItem> activeItems() {
        List<DownloadItem> list = new ArrayList<>();
        for (DownloadItem item : this.store.items()) {
            if (item.status == DownloadItem.Status.DOWNLOADING || item.status == DownloadItem.Status.MERGING) {
                list.add(item);
            }
        }
        return list;
    }

    public List<DownloadItem> waitingItems() {
        List<DownloadItem> list = new ArrayList<>();
        for (DownloadItem item : this.store.items()) {
            if (item.status == DownloadItem.Status.WAITING_NETWORK) {
                list.add(item);
            }
        }
        return list;
    }

    public long totalSpeedBps() {
        long sum = 0L;
        for (DownloadItem item : this.store.items()) {
            if (item.status == DownloadItem.Status.DOWNLOADING) {
                sum += item.speedBps;
            }
        }
        return sum;
    }

    public boolean hasActiveOrQueued() {
        for (DownloadItem item : this.store.items()) {
            if (item.status == DownloadItem.Status.DOWNLOADING
                    || item.status == DownloadItem.Status.MERGING
                    || item.status == DownloadItem.Status.QUEUED
                    || item.status == DownloadItem.Status.WAITING_NETWORK) {
                return true;
            }
        }
        return false;
    }
}
