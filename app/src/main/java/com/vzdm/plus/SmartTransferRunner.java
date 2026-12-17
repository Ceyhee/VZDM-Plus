package com.vzdm.plus;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.channels.FileChannel;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Pure-JVM high-intelligence transfer executor for both HTTP files (single-file positional
 * FileChannel + dynamic work-stealing + AIMD concurrency + stall watchdog + signed-URL refresh +
 * ETag safety + Range fallback) and HLS streams (AES-128 decryption + fMP4 init map + byte-range).
 */
public final class SmartTransferRunner {
    private SmartTransferRunner() {
    }

    public static final class FileTransferState {
        public String originalUrl;
        public String finalUrl;
        public Map<String, String> headers = new LinkedHashMap<>();
        public String fileName;
        public String mimeType;
        public String etag;
        public String lastModified;
        public long totalBytes = -1L;
        public int threads = 8;
        public int chunkSizeMb = 0;
        public boolean supportsRange = false;
        public boolean probed = false;
        public boolean useSingleFile = true;
        public boolean workStealingEnabled = true;
        public boolean adaptiveConcurrencyEnabled = true;
        public boolean isHlsDetected = false;
        public List<ChunkPlanner.Chunk> chunks = new ArrayList<>();
        public File partDir;
        public long customMinSplitHalfBytes = 0L; // 0 = auto
    }

    public interface TransferListener {
        void onStateUpdated(FileTransferState state);
        void onMetrics(long downloadedBytes, long currentBps, long avgBps, long peakBps,
                       int activeWorkers, int allowedWorkers, int stealCount, String detail);
        default void onStatus(String detail) {}
        void onLog(String message);
    }

    private static final class FileChangedRestart extends IOException {
        FileChangedRestart(String msg) {
            super(msg);
        }
    }

    private static final class RangeFallbackRestart extends IOException {
        RangeFallbackRestart(String msg) {
            super(msg);
        }
    }

    public static File dataPartFile(File partDir) {
        return new File(partDir, "data.part");
    }

    public static File legacyPartFile(File partDir, int index) {
        return new File(partDir, String.format(Locale.US, "part_%04d", index));
    }

    public static boolean hasLegacyParts(File partDir) {
        return partDir != null && legacyPartFile(partDir, 0).exists();
    }

    /**
     * Executes a complete smart file download into partDir (either single positional data.part
     * or legacy part_XXXX files). Returns the final verified total bytes.
     */
    public static long executeFile(
            FileTransferState state,
            HttpCore.Control control,
            AdaptiveController.TokenBucketLimiter limiter,
            TransferListener listener
    ) throws IOException {
        HttpCore.MemoryCookieJar cookieJar = new HttpCore.MemoryCookieJar();
        AdaptiveController.HostProfile hostProfile = AdaptiveController.profileFor(state.originalUrl);

        // Apply learned host auto-Referer immediately if no Referer was supplied
        if (HttpCore.autoRefererOn403 && hostProfile.autoReferer != null && !hasHeader(state.headers, "Referer")) {
            state.headers.put("Referer", hostProfile.autoReferer);
        }

        boolean fileChangedRetried = false;
        boolean rangeFallbackRetried = false;

        while (true) {
            control.check();
            try {
                return executeFileAttempt(state, cookieJar, hostProfile, control, limiter, listener);
            } catch (FileChangedRestart fcr) {
                if (fileChangedRetried) {
                    throw new IOException("File di server terus berubah saat diunduh");
                }
                fileChangedRetried = true;
                control.resetAbort();
                emitStatus(listener, "Berkas di server berubah · Mengulang bersih dari 0%...");
                log(listener, "File di server berubah (ETag/ukuran beda) — ulang bersih dari awal");
                resetPartFilesAndChunks(state);
                state.probed = false;
                state.etag = null;
                state.lastModified = null;
            } catch (RangeFallbackRestart rfr) {
                if (rangeFallbackRetried) {
                    throw new IOException("Server menolak permintaan Range secara konsisten");
                }
                rangeFallbackRetried = true;
                control.resetAbort();
                emitStatus(listener, "Server tolak Range · Beralih ke 1 koneksi...");
                log(listener, "Server mengabaikan Range — beralih otomatis ke mode 1 koneksi");
                resetPartFilesAndChunks(state);
                state.supportsRange = false;
                state.useSingleFile = false;
                state.chunks = new ArrayList<>();
                state.chunks.add(new ChunkPlanner.Chunk(0L, state.totalBytes > 0 ? state.totalBytes - 1L : -1L, 0L));
                notifyState(listener, state);
            }
        }
    }

    private static long executeFileAttempt(
            final FileTransferState state,
            final HttpCore.MemoryCookieJar cookieJar,
            final AdaptiveController.HostProfile hostProfile,
            final HttpCore.Control control,
            final AdaptiveController.TokenBucketLimiter limiter,
            final TransferListener listener
    ) throws IOException {
        // 1. Initial probe if not yet probed
        if (!state.probed || state.chunks.isEmpty()) {
            emitStatus(listener, "Menghubungkan & memeriksa metadata berkas...");
            log(listener, "Memeriksa metadata file di server...");
            HttpCore.ProbeResult probe = HttpCore.probe(state.originalUrl, state.headers, control, cookieJar);
            if (probe.autoRefererUsed != null) {
                state.headers.put("Referer", probe.autoRefererUsed);
                hostProfile.autoReferer = probe.autoRefererUsed;
                log(listener, "Auto-Referer diterapkan untuk melewati blokir 403");
            }
            state.finalUrl = probe.finalUrl;
            state.totalBytes = probe.totalBytes;
            state.supportsRange = probe.supportsRange;
            state.mimeType = probe.mimeType;
            state.etag = probe.etag;
            state.lastModified = probe.lastModified;

            if (probe.mimeType != null && (probe.mimeType.contains("mpegurl")
                    || probe.mimeType.contains("vnd.apple")
                    || DashPlaylist.isDashMime(probe.mimeType)
                    || DashPlaylist.isDashUrl(probe.finalUrl))) {
                state.isHlsDetected = true;
                state.originalUrl = probe.finalUrl;
                notifyState(listener, state);
                return -1L; // Caller switches to HLS/DASH segmented runner
            }

            if (state.fileName == null) {
                state.fileName = probe.fileName != null ? probe.fileName : HttpCore.fileNameFromUrl(probe.finalUrl);
            }
            state.fileName = HttpCore.ensureExtension(
                    state.fileName != null ? state.fileName : "download", state.mimeType);

            if (state.chunks.isEmpty()) {
                if (!state.supportsRange || state.totalBytes <= 0) {
                    state.useSingleFile = false;
                    List<ChunkPlanner.Chunk> single = new ArrayList<>();
                    single.add(new ChunkPlanner.Chunk(0L, state.totalBytes > 0 ? state.totalBytes - 1L : -1L, 0L));
                    state.chunks = single;
                } else {
                    state.useSingleFile = true;
                    state.chunks = ChunkPlanner.plan(state.totalBytes, state.threads, state.chunkSizeMb, state.workStealingEnabled);
                }
            }
            state.probed = true;
            log(listener, "Terdeteksi: " + (state.totalBytes > 0 ? Fmt.bytes(state.totalBytes) : "ukuran tak diketahui")
                    + (state.supportsRange ? " • Range OK" : " • Non-Range")
                    + (state.useSingleFile ? " • Smart Single-File" : " • Stream"));
            notifyState(listener, state);
        }

        if (!state.partDir.exists()) {
            state.partDir.mkdirs();
        }

        // Preserve backward compatibility with v2.3 legacy part_0000 files
        if (state.useSingleFile && !dataPartFile(state.partDir).exists() && hasLegacyParts(state.partDir)) {
            state.useSingleFile = false;
        }

        // Sync existing downloaded progress safely from disk
        if (state.probed) {
            emitStatus(listener, "Membaca berkas unduhan sebelumnya...");
        }
        long existingBytes = syncDiskProgress(state);
        control.check();

        // Fast Resume: skip redundant blocking pre-resume probe when finalUrl is already known!
        // Workers validate Content-Range total & ETag on their very first 206 response and
        // automatically invoke tryRefreshExpiredUrl() on 403/410/HTML without delaying start.
        if (existingBytes > 0 && state.finalUrl == null && state.originalUrl != null) {
            int pct = state.totalBytes > 0 ? (int) Math.min(100L, (existingBytes * 100L) / state.totalBytes) : -1;
            emitStatus(listener, "Melanjutkan dari " + Fmt.bytes(existingBytes)
                    + (pct >= 0 ? " (" + pct + "%)" : "") + " · Memeriksa tautan server...");
            try {
                HttpCore.ProbeResult reprobe = HttpCore.probe(state.originalUrl, state.headers, control, cookieJar);
                if (reprobe.autoRefererUsed != null) {
                    state.headers.put("Referer", reprobe.autoRefererUsed);
                    hostProfile.autoReferer = reprobe.autoRefererUsed;
                }
                if (isRemoteFileChanged(state, reprobe)) {
                    throw new FileChangedRestart("Remote file changed on resume");
                }
                if (reprobe.finalUrl != null && !reprobe.finalUrl.equals(state.finalUrl)) {
                    state.finalUrl = reprobe.finalUrl;
                    log(listener, "Link redirect diperbarui otomatis sebelum resume");
                }
                if (reprobe.etag != null && state.etag == null) {
                    state.etag = reprobe.etag;
                }
                notifyState(listener, state);
            } catch (FileChangedRestart | HttpCore.PausedException e) {
                throw e;
            } catch (Exception ignored) {
                // Keep existing finalUrl if pre-resume re-probe fails transiently
            }
        }

        final boolean expectBinaryNonHtml = state.mimeType != null
                && !state.mimeType.equals("text/html")
                && !state.mimeType.equals("application/xhtml+xml");

        final AtomicReference<String> activeUrlRef = new AtomicReference<>(
                state.finalUrl != null ? state.finalUrl : state.originalUrl);
        final Object refreshLock = new Object();
        final AtomicLong lastRefreshAt = new AtomicLong(0L);

        // 3. Single-file positional FileChannel mode vs Legacy multi-part / unknown-length mode
        if (state.useSingleFile && state.supportsRange && state.totalBytes > 0) {
            return runPositionalWorkers(state, existingBytes, activeUrlRef, refreshLock, lastRefreshAt,
                    expectBinaryNonHtml, cookieJar, hostProfile, control, limiter, listener);
        } else {
            return runLegacyPartWorkers(state, existingBytes, activeUrlRef, refreshLock, lastRefreshAt,
                    expectBinaryNonHtml, cookieJar, hostProfile, control, limiter, listener);
        }
    }

    private static long runPositionalWorkers(
            final FileTransferState state,
            final long existingBytes,
            final AtomicReference<String> activeUrlRef,
            final Object refreshLock,
            final AtomicLong lastRefreshAt,
            final boolean expectBinaryNonHtml,
            final HttpCore.MemoryCookieJar cookieJar,
            final AdaptiveController.HostProfile hostProfile,
            final HttpCore.Control control,
            final AdaptiveController.TokenBucketLimiter limiter,
            final TransferListener listener
    ) throws IOException {
        File dataFile = dataPartFile(state.partDir);
        final int maxWorkers = ChunkPlanner.effectiveThreads(state.totalBytes, state.threads, 0);
        final AdaptiveController.ConcurrencyBrain brain =
                new AdaptiveController.ConcurrencyBrain(maxWorkers, state.adaptiveConcurrencyEnabled, hostProfile);
        final ChunkPlanner.DynamicScheduler scheduler = state.customMinSplitHalfBytes > 0
                ? new ChunkPlanner.DynamicScheduler(state.chunks, state.workStealingEnabled && maxWorkers > 1,
                        state.totalBytes, state.customMinSplitHalfBytes)
                : new ChunkPlanner.DynamicScheduler(state.chunks, state.workStealingEnabled && maxWorkers > 1,
                        state.totalBytes);

        final Map<Integer, ChunkPlanner.Chunk> activeChunks = new ConcurrentHashMap<>();
        final Map<Integer, HttpCore.WorkerHandle> workerHandles = new ConcurrentHashMap<>();
        final AtomicReference<IOException> fatalError = new AtomicReference<>();
        final String initialConnectDetail;
        if (existingBytes > 0L) {
            int pct = state.totalBytes > 0L ? (int) Math.min(100L, (existingBytes * 100L) / state.totalBytes) : -1;
            initialConnectDetail = "Melanjutkan dari " + Fmt.bytes(existingBytes)
                    + (pct >= 0 ? " (" + pct + "%)" : "") + " · Menyambung " + maxWorkers + " koneksi...";
        } else {
            initialConnectDetail = "Menyambung " + maxWorkers + " koneksi ke server...";
        }
        final AtomicReference<String> statusDetail = new AtomicReference<>(initialConnectDetail);
        final AtomicBoolean firstBytesArrived = new AtomicBoolean(false);
        final AtomicBoolean doneSignal = new AtomicBoolean(false);
        final AtomicInteger globalFailureCount = new AtomicInteger(0);

        emitStatus(listener, initialConnectDetail);

        final HttpCore.SkipListener skipListener = (skipped, totalSkip, skipBps) -> {
            String msg = "Server tanpa Range · Melewati " + Fmt.bytes(skipped) + " / " + Fmt.bytes(totalSkip)
                    + (skipBps > 0L ? (" (" + Fmt.speed(skipBps) + ")") : "");
            statusDetail.set(msg);
            emitStatus(listener, msg);
        };

        final AdaptiveController.SmartSpeedTracker speedTracker = new AdaptiveController.SmartSpeedTracker(
                (delta, curBps, avgBps, pkBps) -> {
                    if (delta > 0L && firstBytesArrived.compareAndSet(false, true)) {
                        statusDetail.compareAndSet(initialConnectDetail, null);
                    }
                    if (listener != null) {
                        listener.onMetrics(
                                sumDownloaded(scheduler.snapshot()),
                                curBps, avgBps, pkBps,
                                activeChunks.size(), brain.allowedThreads(),
                                scheduler.stealCount(), statusDetail.get()
                        );
                    }
                });

        try (RandomAccessFile raf = new RandomAccessFile(dataFile, "rw");
             FileChannel channel = raf.getChannel()) {

            // Watchdog thread: smooth speed decay + stall detection every 500ms/1000ms
            Thread watchdog = new Thread(() -> {
                int ticks = 0;
                while (!doneSignal.get() && !control.isStopped() && fatalError.get() == null) {
                    try {
                        Thread.sleep(500L);
                    } catch (InterruptedException e) {
                        break;
                    }
                    if (doneSignal.get() || control.isStopped()) {
                        break;
                    }
                    long curBps = speedTracker.tick();
                    ticks++;
                    if (ticks % 2 == 0) {
                        boolean limited = limiter != null && isSpeedLimitedCheck(limiter);
                        int resets = AdaptiveController.detectAndResetStalls(
                                activeChunks, workerHandles, curBps,
                                HttpCore.timeoutMs, brain.isInBackoff(), limited);
                        if (resets > 0) {
                            statusDetail.set("Menyambung ulang " + resets + " koneksi macet...");
                            log(listener, "Watchdog mereset " + resets + " koneksi macet");
                        }
                    }
                }
            }, "vzdm-watchdog");
            watchdog.setDaemon(true);
            watchdog.start();

            CountDownLatch latch = new CountDownLatch(maxWorkers);
            for (int w = 0; w < maxWorkers; w++) {
                final int wid = w;
                HttpCore.WorkerHandle handle = new HttpCore.WorkerHandle(wid);
                workerHandles.put(wid, handle);

                new Thread(() -> {
                    int localRetries = 0;
                    try {
                        while (fatalError.get() == null) {
                            control.check();

                            // Respect global rate-limit backoff politely
                            long backoff = brain.backoffRemainingMs();
                            if (backoff > 0L) {
                                statusDetail.set("Tunggu batas server (" + Math.max(1L, backoff / 1000L) + "d) • "
                                        + brain.allowedThreads() + " koneksi");
                                HttpCore.sleepInterruptible(Math.min(backoff, 500L), control);
                                continue;
                            }

                            // Respect AIMD adaptive concurrency cap
                            if (!brain.isWorkerPermitted(wid)) {
                                if (!scheduler.hasUnfinishedWork()) {
                                    return;
                                }
                                HttpCore.sleepInterruptible(400L, control);
                                continue;
                            }

                            ChunkPlanner.Chunk chunk = scheduler.acquireWork(wid);
                            if (chunk == null) {
                                if (!scheduler.hasUnfinishedWork()) {
                                    return;
                                }
                                // Wait briefly in case a sibling releases a chunk or becomes stealable
                                HttpCore.sleepInterruptible(200L, control);
                                continue;
                            }

                            handle.stallTriggered.set(false);
                            activeChunks.put(wid, chunk);
                            if (scheduler.stealCount() > 0 && statusDetail.get() == null) {
                                statusDetail.set("Work-steal aktif (" + scheduler.stealCount() + "×)");
                            }
                            boolean useHttp11 = brain.shouldUseMultiTcpHttp11();
                            try {
                                HttpCore.downloadChunkPositional(
                                        activeUrlRef.get(),
                                        state.headers,
                                        chunk,
                                        channel,
                                        state.etag,
                                        state.totalBytes,
                                        expectBinaryNonHtml,
                                        useHttp11,
                                        cookieJar,
                                        control,
                                        handle,
                                        speedTracker,
                                        limiter != null ? limiter.forControl(control) : null,
                                        skipListener
                                );
                                scheduler.markDone(chunk, wid);
                                brain.onChunkSuccess();
                                localRetries = 0;
                                if (scheduler.stealCount() > 0) {
                                    statusDetail.set("Work-steal aktif (" + scheduler.stealCount() + "×)");
                                } else {
                                    statusDetail.set(null);
                                }
                            } catch (HttpCore.PausedException pe) {
                                scheduler.releaseForRetry(chunk, wid);
                                fatalError.compareAndSet(null, pe);
                                return;
                            } catch (HttpCore.WorkerStalledException wse) {
                                scheduler.releaseForRetry(chunk, wid);
                                handle.stallTriggered.set(false);
                                // Immediate reconnect on a fresh socket without wasting retry budget
                            } catch (HttpCore.HttpFailure hf) {
                                scheduler.releaseForRetry(chunk, wid);
                                if (hf.kind == HttpCore.HttpFailure.Kind.FILE_CHANGED) {
                                    fatalError.compareAndSet(null, new FileChangedRestart(hf.getMessage()));
                                    control.abort();
                                    return;
                                } else if (hf.kind == HttpCore.HttpFailure.Kind.RANGE_IGNORED) {
                                    fatalError.compareAndSet(null, new RangeFallbackRestart(hf.getMessage()));
                                    control.abort();
                                    return;
                                } else if (hf.kind == HttpCore.HttpFailure.Kind.FATAL) {
                                    fatalError.compareAndSet(null, hf);
                                    control.abort();
                                    return;
                                } else if (hf.kind == HttpCore.HttpFailure.Kind.RATE_LIMITED) {
                                    localRetries++;
                                    long wait = brain.onRateLimited(hf.retryAfterMs, localRetries);
                                    log(listener, "HTTP " + hf.httpCode + " — turunkan ke "
                                            + brain.allowedThreads() + " koneksi, jeda " + Math.max(1L, wait / 1000L) + "d");
                                    if (localRetries > Math.max(HttpCore.retryCount, 6)) {
                                        fatalError.compareAndSet(null, hf);
                                        control.abort();
                                        return;
                                    }
                                } else if (hf.kind == HttpCore.HttpFailure.Kind.LINK_EXPIRED
                                        || hf.kind == HttpCore.HttpFailure.Kind.HTML_ERROR_PAGE) {
                                    statusDetail.set("Tautan kedaluwarsa (HTTP " + hf.httpCode + ") · Memperbarui tautan...");
                                    emitStatus(listener, statusDetail.get());
                                    boolean refreshed = tryRefreshExpiredUrl(
                                            state, activeUrlRef, refreshLock, lastRefreshAt,
                                            cookieJar, hostProfile, control, listener, hf.httpCode);
                                    if (refreshed) {
                                        statusDetail.set("Tautan diperbarui · Menyambung ulang...");
                                        emitStatus(listener, statusDetail.get());
                                        localRetries = 0;
                                    } else {
                                        IOException expiredErr = new IOException(
                                                "Link kedaluwarsa/ditolak (HTTP " + hf.httpCode
                                                        + "). Buka detail item lalu pilih 'Perbarui link' untuk lanjut.");
                                        fatalError.compareAndSet(null, expiredErr);
                                        control.abort();
                                        return;
                                    }
                                } else {
                                    // TRANSIENT HTTP 5xx
                                    brain.onTransientError(useHttp11);
                                    localRetries++;
                                    if (localRetries > HttpCore.retryCount) {
                                        fatalError.compareAndSet(null, hf);
                                        control.abort();
                                        return;
                                    }
                                    long wait = AdaptiveController.ConcurrencyBrain.computeBackoffWithJitter(localRetries - 1, 1000L, 15_000L);
                                    statusDetail.set("Coba ulang (" + localRetries + "/" + HttpCore.retryCount + ")...");
                                    HttpCore.sleepInterruptible(wait, control);
                                }
                            } catch (IOException ioe) {
                                scheduler.releaseForRetry(chunk, wid);
                                if (control.isStopped()) {
                                    fatalError.compareAndSet(null, new HttpCore.PausedException(
                                            control.isNetworkWaiting() ? "Menunggu jaringan" : "Dijeda"));
                                    return;
                                }
                                brain.onTransientError(useHttp11);
                                localRetries++;
                                globalFailureCount.incrementAndGet();
                                if (localRetries > HttpCore.retryCount) {
                                    fatalError.compareAndSet(null, ioe);
                                    control.abort();
                                    return;
                                }
                                long wait = AdaptiveController.ConcurrencyBrain.computeBackoffWithJitter(localRetries - 1, 900L, 15_000L);
                                statusDetail.set("Koneksi putus, ulang (" + localRetries + "/" + HttpCore.retryCount + ")...");
                                HttpCore.sleepInterruptible(wait, control);
                            } finally {
                                activeChunks.remove(wid);
                            }
                        }
                    } catch (HttpCore.PausedException pe) {
                        fatalError.compareAndSet(null, pe);
                    } catch (Exception ex) {
                        fatalError.compareAndSet(null, new IOException(
                                ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName(), ex));
                        control.abort();
                    } finally {
                        latch.countDown();
                    }
                }, "vzdm-w" + wid).start();
            }

            try {
                latch.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new HttpCore.PausedException("Dijeda");
            } finally {
                doneSignal.set(true);
                watchdog.interrupt();
                state.chunks = scheduler.snapshot();
                notifyState(listener, state);
            }

            IOException err = fatalError.get();
            if (err != null) {
                throw err;
            }
            control.check();

            channel.force(true);
        }

        // Strict integrity check across all chunks and final file length
        if (!scheduler.isAllComplete()) {
            throw new IOException("Sebagian chunk belum lengkap, coba resume");
        }
        long covered = 0L;
        for (ChunkPlanner.Chunk c : state.chunks) {
            covered += c.downloaded;
        }
        if (covered != state.totalBytes) {
            throw new IOException("Ukuran file tidak cocok (" + covered + "/" + state.totalBytes + ")");
        }
        long actualFileLen = dataFile.length();
        if (actualFileLen < state.totalBytes) {
            throw new IOException("File sementara tidak utuh (" + actualFileLen + "/" + state.totalBytes + ")");
        }
        if (actualFileLen > state.totalBytes) {
            try (RandomAccessFile raf = new RandomAccessFile(dataFile, "rw")) {
                raf.setLength(state.totalBytes);
            }
        }
        if (scheduler.stealCount() > 0) {
            log(listener, "Selesai dengan " + scheduler.stealCount() + "× dynamic work-stealing");
        }
        return state.totalBytes;
    }

    private static long runLegacyPartWorkers(
            final FileTransferState state,
            final long existingBytes,
            final AtomicReference<String> activeUrlRef,
            final Object refreshLock,
            final AtomicLong lastRefreshAt,
            final boolean expectBinaryNonHtml,
            final HttpCore.MemoryCookieJar cookieJar,
            final AdaptiveController.HostProfile hostProfile,
            final HttpCore.Control control,
            final AdaptiveController.TokenBucketLimiter limiter,
            final TransferListener listener
    ) throws IOException {
        final int totalChunks = state.chunks.size();
        final int workers = ChunkPlanner.effectiveThreads(state.totalBytes, state.threads, totalChunks);
        final AdaptiveController.ConcurrencyBrain brain =
                new AdaptiveController.ConcurrencyBrain(workers, state.adaptiveConcurrencyEnabled, hostProfile);
        final AtomicInteger nextIndex = new AtomicInteger(0);
        final AtomicReference<IOException> fatalError = new AtomicReference<>();
        final String initialConnectDetail;
        if (existingBytes > 0L) {
            int pct = state.totalBytes > 0L ? (int) Math.min(100L, (existingBytes * 100L) / state.totalBytes) : -1;
            initialConnectDetail = (!state.supportsRange
                    ? ("Server tanpa Range · Menyambung untuk sinkron " + Fmt.bytes(existingBytes) + (pct >= 0 ? " (" + pct + "%)" : "") + "...")
                    : ("Melanjutkan dari " + Fmt.bytes(existingBytes) + (pct >= 0 ? " (" + pct + "%)" : "") + " · Menyambung server..."));
        } else {
            initialConnectDetail = "Menyambung ke server...";
        }
        final AtomicReference<String> statusDetail = new AtomicReference<>(initialConnectDetail);
        final AtomicBoolean firstBytesArrived = new AtomicBoolean(false);
        final Map<Integer, ChunkPlanner.Chunk> activeChunks = new ConcurrentHashMap<>();
        final Map<Integer, HttpCore.WorkerHandle> handles = new ConcurrentHashMap<>();
        final AtomicBoolean doneSignal = new AtomicBoolean(false);

        emitStatus(listener, initialConnectDetail);

        final HttpCore.SkipListener skipListener = (skipped, totalSkip, skipBps) -> {
            String msg = "Server tanpa Range · Melewati " + Fmt.bytes(skipped) + " / " + Fmt.bytes(totalSkip)
                    + (skipBps > 0L ? (" (" + Fmt.speed(skipBps) + ")") : "");
            statusDetail.set(msg);
            emitStatus(listener, msg);
        };

        final AdaptiveController.SmartSpeedTracker speedTracker = new AdaptiveController.SmartSpeedTracker(
                (delta, curBps, avgBps, pkBps) -> {
                    if (delta > 0L && firstBytesArrived.compareAndSet(false, true)) {
                        statusDetail.set(null);
                    }
                    if (listener != null) {
                        listener.onMetrics(
                                sumDownloaded(state.chunks),
                                curBps, avgBps, pkBps,
                                activeChunks.size(), brain.allowedThreads(),
                                0, statusDetail.get());
                    }
                });

        Thread watchdog = new Thread(() -> {
            int ticks = 0;
            while (!doneSignal.get() && !control.isStopped() && fatalError.get() == null) {
                try {
                    Thread.sleep(500L);
                } catch (InterruptedException e) {
                    break;
                }
                if (doneSignal.get() || control.isStopped()) {
                    break;
                }
                long bps = speedTracker.tick();
                ticks++;
                if (ticks % 2 == 0) {
                    AdaptiveController.detectAndResetStalls(activeChunks, handles, bps,
                            HttpCore.timeoutMs, brain.isInBackoff(), false);
                }
            }
        }, "vzdm-legacy-watchdog");
        watchdog.setDaemon(true);
        watchdog.start();

        CountDownLatch latch = new CountDownLatch(workers);
        for (int w = 0; w < workers; w++) {
            final int wid = w;
            HttpCore.WorkerHandle handle = new HttpCore.WorkerHandle(wid);
            handles.put(wid, handle);
            new Thread(() -> {
                try {
                    while (fatalError.get() == null) {
                        control.check();
                        int idx = nextIndex.getAndIncrement();
                        if (idx >= totalChunks) {
                            return;
                        }
                        ChunkPlanner.Chunk chunk = state.chunks.get(idx);
                        if (chunk.isComplete()) {
                            continue;
                        }
                        File pf = legacyPartFile(state.partDir, idx);
                        activeChunks.put(wid, chunk);
                        int attempt = 0;
                        try {
                            while (true) {
                                control.check();
                                long bo = brain.backoffRemainingMs();
                                if (bo > 0L) {
                                    HttpCore.sleepInterruptible(bo, control);
                                }
                                handle.stallTriggered.set(false);
                                chunk.lastActivityAt = System.currentTimeMillis();
                                try {
                                    HttpCore.downloadChunkToFile(
                                            activeUrlRef.get(),
                                            state.headers,
                                            chunk,
                                            pf,
                                            state.etag,
                                            expectBinaryNonHtml,
                                            workers > 1 && brain.shouldUseMultiTcpHttp11(),
                                            cookieJar,
                                            control,
                                            handle,
                                            speedTracker,
                                            limiter != null ? limiter.forControl(control) : null,
                                            skipListener);
                                    brain.onChunkSuccess();
                                    break;
                                } catch (HttpCore.PausedException pe) {
                                    throw pe;
                                } catch (HttpCore.WorkerStalledException wse) {
                                    handle.stallTriggered.set(false);
                                } catch (HttpCore.HttpFailure hf) {
                                    if (hf.kind == HttpCore.HttpFailure.Kind.FILE_CHANGED) {
                                        throw new FileChangedRestart(hf.getMessage());
                                    } else if (hf.kind == HttpCore.HttpFailure.Kind.FATAL) {
                                        throw hf;
                                    } else if (hf.kind == HttpCore.HttpFailure.Kind.RATE_LIMITED) {
                                        attempt++;
                                        long wait = brain.onRateLimited(hf.retryAfterMs, attempt);
                                        if (attempt > Math.max(HttpCore.retryCount, 6)) {
                                            throw hf;
                                        }
                                        HttpCore.sleepInterruptible(wait, control);
                                    } else if (hf.kind == HttpCore.HttpFailure.Kind.LINK_EXPIRED
                                            || hf.kind == HttpCore.HttpFailure.Kind.HTML_ERROR_PAGE) {
                                        if (tryRefreshExpiredUrl(state, activeUrlRef, refreshLock, lastRefreshAt,
                                                cookieJar, hostProfile, control, listener, hf.httpCode)) {
                                            attempt = 0;
                                        } else {
                                            throw new IOException("Link kedaluwarsa/ditolak (HTTP " + hf.httpCode + ")");
                                        }
                                    } else {
                                        attempt++;
                                        if (attempt > HttpCore.retryCount) {
                                            throw hf;
                                        }
                                        HttpCore.sleepInterruptible(
                                                AdaptiveController.ConcurrencyBrain.computeBackoffWithJitter(attempt - 1, 1000L, 15_000L),
                                                control);
                                    }
                                } catch (IOException ioe) {
                                    if (control.isStopped()) {
                                        throw new HttpCore.PausedException("Dijeda");
                                    }
                                    attempt++;
                                    if (attempt > HttpCore.retryCount) {
                                        throw ioe;
                                    }
                                    HttpCore.sleepInterruptible(
                                            AdaptiveController.ConcurrencyBrain.computeBackoffWithJitter(attempt - 1, 1000L, 15_000L),
                                            control);
                                }
                            }
                        } finally {
                            activeChunks.remove(wid);
                        }
                    }
                } catch (IOException ioe) {
                    fatalError.compareAndSet(null, ioe);
                    if (!(ioe instanceof HttpCore.PausedException)) {
                        control.abort();
                    }
                } finally {
                    latch.countDown();
                }
            }, "vzdm-lw" + wid).start();
        }

        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new HttpCore.PausedException("Dijeda");
        } finally {
            doneSignal.set(true);
            watchdog.interrupt();
        }

        IOException err = fatalError.get();
        if (err != null) {
            throw err;
        }
        control.check();

        long total = 0L;
        for (int i = 0; i < totalChunks; i++) {
            File pf = legacyPartFile(state.partDir, i);
            if (!pf.exists()) {
                throw new IOException("Bagian file hilang, coba resume");
            }
            total += pf.length();
        }
        if (state.totalBytes > 0 && total != state.totalBytes) {
            throw new IOException("Ukuran file tidak cocok (" + total + "/" + state.totalBytes + ")");
        }
        state.totalBytes = total;
        return total;
    }

    /**
     * Synchronized single-flight refresh of expired signed redirect URLs (e.g., S3/R2/CDN 403/410)
     * or hotlink 403 auto-Referer injection.
     */
    private static boolean tryRefreshExpiredUrl(
            FileTransferState state,
            AtomicReference<String> activeUrlRef,
            Object refreshLock,
            AtomicLong lastRefreshAt,
            HttpCore.MemoryCookieJar cookieJar,
            AdaptiveController.HostProfile hostProfile,
            HttpCore.Control control,
            TransferListener listener,
            int failedCode
    ) throws IOException {
        synchronized (refreshLock) {
            long now = System.currentTimeMillis();
            // If another sibling thread ALREADY refreshed within the last 3 seconds, just reuse it!
            if ((now - lastRefreshAt.get()) < 3000L) {
                return true;
            }
            String oldActive = activeUrlRef.get();
            String triggerUrl = HttpCore.getHeaderIgnoreCase(state.headers, HttpCore.HDR_ORIGIN_TRIGGER_URL);
            String refreshTarget = (triggerUrl != null && triggerUrl.startsWith("http"))
                    ? triggerUrl
                    : state.originalUrl;
            try {
                // First try auto-Referer if 403 and no Referer yet
                if (failedCode == 403 && HttpCore.autoRefererOn403 && !hasHeader(state.headers, "Referer")) {
                    String origin = HttpCore.originOf(refreshTarget);
                    if (origin != null) {
                        state.headers.put("Referer", origin);
                        hostProfile.autoReferer = origin;
                        log(listener, "Mencoba Auto-Referer setelah HTTP 403...");
                    }
                }
                HttpCore.ProbeResult fresh = HttpCore.probe(refreshTarget, state.headers, control, cookieJar);
                if (fresh.isHtmlPage) {
                    return false;
                }
                if (isRemoteFileChanged(state, fresh)) {
                    throw new FileChangedRestart("Remote file changed during URL refresh");
                }
                if (fresh.finalUrl != null && (!fresh.finalUrl.equals(oldActive) || fresh.autoRefererUsed != null)) {
                    state.finalUrl = fresh.finalUrl;
                    activeUrlRef.set(fresh.finalUrl);
                    lastRefreshAt.set(System.currentTimeMillis());
                    notifyState(listener, state);
                    log(listener, "URL terotentikasi berhasil diperbarui otomatis");
                    return true;
                }
                // Even if URL text stayed identical, fresh probe may have refreshed session cookies!
                if (fresh.finalUrl != null && !cookieJar.loadForRequest(okhttp3.HttpUrl.parse(fresh.finalUrl)).isEmpty()) {
                    lastRefreshAt.set(System.currentTimeMillis());
                    log(listener, "Cookie sesi diperbarui otomatis");
                    return true;
                }
            } catch (FileChangedRestart | HttpCore.PausedException e) {
                throw e;
            } catch (Exception ignored) {
            }
            return false;
        }
    }

    private static boolean isRemoteFileChanged(FileTransferState state, HttpCore.ProbeResult probe) {
        if (state.totalBytes > 0 && probe.totalBytes > 0 && state.totalBytes != probe.totalBytes) {
            return true;
        }
        if (state.etag != null && probe.etag != null && !state.etag.equals(probe.etag)) {
            return true;
        }
        return false;
    }

    public static long syncDiskProgress(FileTransferState state) {
        if (state.partDir == null) {
            return 0L;
        }
        if (state.useSingleFile) {
            File df = dataPartFile(state.partDir);
            long fileLen = df.exists() ? df.length() : 0L;
            long sum = 0L;
            for (ChunkPlanner.Chunk c : state.chunks) {
                synchronized (c) {
                    if (fileLen <= c.start) {
                        c.downloaded = 0L;
                    } else {
                        long maxPossible = fileLen - c.start;
                        if (c.end >= 0) {
                            maxPossible = Math.min(maxPossible, c.size());
                        }
                        if (c.downloaded > maxPossible) {
                            c.downloaded = maxPossible;
                        }
                        if (c.downloaded < 0) {
                            c.downloaded = 0L;
                        }
                    }
                    c.inFlightEnd = c.start + c.downloaded;
                    sum += c.downloaded;
                }
            }
            return sum;
        } else {
            long sum = 0L;
            for (int i = 0; i < state.chunks.size(); i++) {
                File pf = legacyPartFile(state.partDir, i);
                ChunkPlanner.Chunk c = state.chunks.get(i);
                synchronized (c) {
                    long len = pf.exists() ? pf.length() : 0L;
                    if (c.end >= 0) {
                        len = Math.min(len, c.size());
                    }
                    c.downloaded = len;
                    sum += len;
                }
            }
            return sum;
        }
    }

    private static void resetPartFilesAndChunks(FileTransferState state) {
        if (state.partDir != null && state.partDir.exists()) {
            File[] files = state.partDir.listFiles();
            if (files != null) {
                for (File f : files) {
                    f.delete();
                }
            }
        }
        state.chunks = new ArrayList<>();
    }

    /**
     * Executes an advanced HLS download with full support for:
     * - Master playlist variant selection (already resolved or auto-best)
     * - AES-128-CBC encrypted segments (key caching + per-segment IV/sequence decryption)
     * - fMP4 / CMAF initialization maps (#EXT-X-MAP)
     * - Byte-range segments (#EXT-X-BYTERANGE)
     * - Parallel workers with AIMD rate-limit handling & automatic playlist refresh on 403/410
     */
    public static final class HlsTransferState {
        public String playlistUrl;
        public String dashVariantId = null;
        public Map<String, String> headers = new LinkedHashMap<>();
        public int threads = 8;
        public boolean adaptiveConcurrencyEnabled = true;
        public File partDir;
        public HlsPlaylist.MediaPlaylist media;
        public List<ChunkPlanner.Chunk> segmentTracker = new ArrayList<>();
    }

    public interface HlsListener {
        void onHlsProbed(HlsPlaylist.MediaPlaylist media, List<ChunkPlanner.Chunk> segmentTracker);
        void onHlsMetrics(long downloadedBytes, int completedSegments, int totalSegments,
                          long currentBps, long avgBps, long peakBps, int activeWorkers, String detail);
        default void onHlsStatus(String detail) {}
        void onLog(String message);
    }

    public static File hlsInitFile(File partDir) {
        return new File(partDir, "part_init");
    }

    public static long executeHls(
            final HlsTransferState state,
            final HttpCore.Control control,
            final AdaptiveController.TokenBucketLimiter limiter,
            final HlsListener listener
    ) throws IOException {
        final HttpCore.MemoryCookieJar cookieJar = new HttpCore.MemoryCookieJar();
        final AdaptiveController.HostProfile hostProfile = AdaptiveController.profileFor(state.playlistUrl);
        if (HttpCore.autoRefererOn403 && hostProfile.autoReferer != null && !hasHeader(state.headers, "Referer")) {
            state.headers.put("Referer", hostProfile.autoReferer);
        }

        if (!state.partDir.exists()) {
            state.partDir.mkdirs();
        }

        // Fetch and parse HLS (.m3u8) or DASH (.mpd) manifest if not already loaded
        if (state.media == null) {
            boolean isDashReq = DashPlaylist.isDashUrl(state.playlistUrl);
            if (listener != null) {
                listener.onHlsStatus(isDashReq ? "Memuat manifest DASH (.mpd)..." : "Memuat daftar segmen HLS...");
            }
            String text = HttpCore.fetchText(state.playlistUrl, state.headers, control, cookieJar);
            if (isDashReq || DashPlaylist.isDashXml(text)) {
                DashPlaylist.ParsedMpd parsed = DashPlaylist.parse(text, state.playlistUrl);
                DashPlaylist.Representation rep = DashPlaylist.pickRepresentation(parsed, state.dashVariantId);
                if (rep == null || rep.segments.isEmpty()) {
                    throw new IOException("Tidak ada segmen video di manifest DASH");
                }
                state.media = rep.toMediaPlaylist(state.playlistUrl);
            } else {
                if (HlsPlaylist.isMasterPlaylist(text)) {
                    String best = HlsPlaylist.bestVariant(text, state.playlistUrl);
                    if (best != null) {
                        state.playlistUrl = best;
                        text = HttpCore.fetchText(best, state.headers, control, cookieJar);
                    }
                }
                state.media = HlsPlaylist.parseMedia(text, state.playlistUrl);
            }
            if (state.segmentTracker.size() != state.media.segments.size()) {
                state.segmentTracker = new ArrayList<>(state.media.segments.size());
                for (int i = 0; i < state.media.segments.size(); i++) {
                    state.segmentTracker.add(new ChunkPlanner.Chunk(i, i, 0L));
                }
            }
            if (listener != null) {
                listener.onHlsProbed(state.media, state.segmentTracker);
                listener.onLog((isDashReq || DashPlaylist.isDashXml(text) ? "DASH siap: " : "HLS siap: ")
                        + state.media.segments.size() + " segmen • "
                        + Fmt.duration(state.media.totalDurationSec)
                        + (state.media.hasEncryption ? " • AES-128" : "")
                        + (state.media.isFmp4 ? " • fMP4" : " • TS"));
            }
        }

        final int totalSegs = state.media.segments.size();
        final AtomicLong downloadedBytes = new AtomicLong(0L);
        final AtomicInteger completedSegs = new AtomicInteger(0);

        // Download fMP4 initialization segment (#EXT-X-MAP) first if present
        if (state.media.initMapUrl != null) {
            File initFile = hlsInitFile(state.partDir);
            if (!initFile.exists() || initFile.length() == 0) {
                String initRange = (state.media.initByteRangeLength > 0 && state.media.initByteRangeOffset >= 0)
                        ? ("bytes=" + state.media.initByteRangeOffset + "-"
                        + (state.media.initByteRangeOffset + state.media.initByteRangeLength - 1L))
                        : null;
                long initBytes = HttpCore.downloadSegmentAtomic(
                        state.media.initMapUrl, state.headers, initRange,
                        null, 0L, null, initFile, cookieJar, control, null,
                        limiter != null ? limiter.forControl(control) : null);
                downloadedBytes.addAndGet(initBytes);
            } else {
                downloadedBytes.addAndGet(initFile.length());
            }
        }

        // Sync already downloaded segments
        if (listener != null) {
            listener.onHlsStatus("Memeriksa segmen HLS tersimpan...");
        }
        for (int i = 0; i < totalSegs; i++) {
            File pf = legacyPartFile(state.partDir, i);
            if (pf.exists() && pf.length() > 0) {
                state.segmentTracker.get(i).downloaded = 1L;
                state.segmentTracker.get(i).state = ChunkPlanner.STATE_DONE;
                downloadedBytes.addAndGet(pf.length());
                completedSegs.incrementAndGet();
            } else {
                state.segmentTracker.get(i).downloaded = 0L;
                state.segmentTracker.get(i).state = ChunkPlanner.STATE_PENDING;
            }
        }

        final ConcurrentHashMap<String, byte[]> keyCache = new ConcurrentHashMap<>();
        final int workers = Math.max(1, Math.min(state.threads, Math.min(12, totalSegs)));
        final AdaptiveController.ConcurrencyBrain brain =
                new AdaptiveController.ConcurrencyBrain(workers, state.adaptiveConcurrencyEnabled, hostProfile);
        final AtomicInteger nextSeg = new AtomicInteger(0);
        final AtomicInteger activeWorkers = new AtomicInteger(0);
        final AtomicReference<IOException> fatalError = new AtomicReference<>();
        final String initHlsDetail = completedSegs.get() > 0
                ? ("Melanjutkan HLS (" + completedSegs.get() + "/" + totalSegs + " segmen) · Menyambung...")
                : (state.media.hasEncryption ? "Dekripsi AES-128 aktif" : "Menyambung segmen HLS...");
        final AtomicReference<String> detailRef = new AtomicReference<>(initHlsDetail);
        final AtomicBoolean firstHlsBytes = new AtomicBoolean(false);
        final AtomicBoolean doneSignal = new AtomicBoolean(false);
        final Object playlistRefreshLock = new Object();
        final AtomicLong lastPlaylistRefreshAt = new AtomicLong(0L);

        if (listener != null) {
            listener.onHlsStatus(initHlsDetail);
        }

        final AdaptiveController.SmartSpeedTracker speedTracker = new AdaptiveController.SmartSpeedTracker(
                (delta, curBps, avgBps, pkBps) -> {
                    long totalB = downloadedBytes.addAndGet(delta);
                    if (delta > 0L && firstHlsBytes.compareAndSet(false, true)) {
                        detailRef.set(state.media.hasEncryption ? "Dekripsi AES-128 aktif" : null);
                    }
                    if (listener != null) {
                        listener.onHlsMetrics(totalB, completedSegs.get(), totalSegs,
                                curBps, avgBps, pkBps, activeWorkers.get(), detailRef.get());
                    }
                });

        Thread ticker = new Thread(() -> {
            while (!doneSignal.get() && !control.isStopped() && fatalError.get() == null) {
                try {
                    Thread.sleep(500L);
                } catch (InterruptedException e) {
                    break;
                }
                if (!doneSignal.get() && !control.isStopped()) {
                    speedTracker.tick();
                }
            }
        }, "vzdm-hls-tick");
        ticker.setDaemon(true);
        ticker.start();

        CountDownLatch latch = new CountDownLatch(workers);
        for (int w = 0; w < workers; w++) {
            final int wid = w;
            new Thread(() -> {
                try {
                    while (fatalError.get() == null) {
                        control.check();
                        long bo = brain.backoffRemainingMs();
                        if (bo > 0L) {
                            HttpCore.sleepInterruptible(Math.min(bo, 500L), control);
                            continue;
                        }
                        if (!brain.isWorkerPermitted(wid)) {
                            if (nextSeg.get() >= totalSegs) {
                                return;
                            }
                            HttpCore.sleepInterruptible(400L, control);
                            continue;
                        }
                        int idx = nextSeg.getAndIncrement();
                        if (idx >= totalSegs) {
                            return;
                        }
                        File pf = legacyPartFile(state.partDir, idx);
                        if (pf.exists() && pf.length() > 0) {
                            continue;
                        }
                        activeWorkers.incrementAndGet();
                        state.segmentTracker.get(idx).state = ChunkPlanner.STATE_ACTIVE;
                        try {
                            int attempt = 0;
                            while (true) {
                                control.check();
                                HlsPlaylist.Segment seg = state.media.segments.get(idx);
                                try {
                                    byte[] key16 = null;
                                    if (seg.isAes128()) {
                                        key16 = keyCache.get(seg.keyUri);
                                        if (key16 == null) {
                                            key16 = HttpCore.downloadBytes(seg.keyUri, state.headers, null,
                                                    cookieJar, control, null, null);
                                            if (key16.length != 16) {
                                                throw new IOException("Kunci AES-128 HLS tidak valid (" + key16.length + " byte)");
                                            }
                                            keyCache.put(seg.keyUri, key16);
                                        }
                                    }
                                    HttpCore.downloadSegmentAtomic(
                                            seg.url,
                                            state.headers,
                                            seg.rangeHeader(),
                                            key16,
                                            seg.sequence,
                                            seg.ivHex,
                                            pf,
                                            cookieJar,
                                            control,
                                            speedTracker,
                                            limiter != null ? limiter.forControl(control) : null);
                                    state.segmentTracker.get(idx).downloaded = 1L;
                                    state.segmentTracker.get(idx).state = ChunkPlanner.STATE_DONE;
                                    completedSegs.incrementAndGet();
                                    brain.onChunkSuccess();
                                    break;
                                } catch (HttpCore.PausedException pe) {
                                    state.segmentTracker.get(idx).state = ChunkPlanner.STATE_PENDING;
                                    throw pe;
                                } catch (HttpCore.HttpFailure hf) {
                                    if (hf.kind == HttpCore.HttpFailure.Kind.RATE_LIMITED) {
                                        attempt++;
                                        long wait = brain.onRateLimited(hf.retryAfterMs, attempt);
                                        if (attempt > Math.max(HttpCore.retryCount, 6)) {
                                            throw hf;
                                        }
                                        HttpCore.sleepInterruptible(wait, control);
                                    } else if (hf.kind == HttpCore.HttpFailure.Kind.LINK_EXPIRED) {
                                        // Refresh HLS playlist for fresh segment tokens!
                                        boolean refreshed = refreshHlsPlaylist(state, cookieJar, control,
                                                playlistRefreshLock, lastPlaylistRefreshAt, listener);
                                        if (refreshed && attempt < 2) {
                                            attempt++;
                                        } else {
                                            throw hf;
                                        }
                                    } else if (hf.kind == HttpCore.HttpFailure.Kind.FATAL) {
                                        throw hf;
                                    } else {
                                        attempt++;
                                        if (attempt > HttpCore.retryCount) {
                                            throw hf;
                                        }
                                        HttpCore.sleepInterruptible(
                                                AdaptiveController.ConcurrencyBrain.computeBackoffWithJitter(attempt - 1, 900L, 12_000L),
                                                control);
                                    }
                                } catch (IOException ioe) {
                                    if (control.isStopped()) {
                                        throw new HttpCore.PausedException("Dijeda");
                                    }
                                    attempt++;
                                    if (attempt > HttpCore.retryCount) {
                                        throw ioe;
                                    }
                                    HttpCore.sleepInterruptible(
                                            AdaptiveController.ConcurrencyBrain.computeBackoffWithJitter(attempt - 1, 900L, 12_000L),
                                            control);
                                }
                            }
                        } finally {
                            activeWorkers.decrementAndGet();
                        }
                    }
                } catch (IOException ioe) {
                    fatalError.compareAndSet(null, ioe);
                    if (!(ioe instanceof HttpCore.PausedException)) {
                        control.abort();
                    }
                } finally {
                    latch.countDown();
                }
            }, "vzdm-hls-" + wid).start();
        }

        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new HttpCore.PausedException("Dijeda");
        } finally {
            doneSignal.set(true);
            ticker.interrupt();
        }

        IOException err = fatalError.get();
        if (err != null) {
            throw err;
        }
        control.check();

        long totalBytes = 0L;
        if (state.media.initMapUrl != null) {
            File initFile = hlsInitFile(state.partDir);
            if (!initFile.exists()) {
                throw new IOException("Init segmen fMP4 hilang, coba resume");
            }
            totalBytes += initFile.length();
        }
        for (int i = 0; i < totalSegs; i++) {
            File pf = legacyPartFile(state.partDir, i);
            if (!pf.exists()) {
                throw new IOException("Segmen video hilang (" + (i + 1) + "/" + totalSegs + "), coba resume");
            }
            totalBytes += pf.length();
        }
        return totalBytes;
    }

    private static boolean refreshHlsPlaylist(
            HlsTransferState state,
            HttpCore.MemoryCookieJar cookieJar,
            HttpCore.Control control,
            Object lock,
            AtomicLong lastAt,
            HlsListener listener
    ) {
        synchronized (lock) {
            long now = System.currentTimeMillis();
            if ((now - lastAt.get()) < 3000L) {
                return true;
            }
            try {
                String text = HttpCore.fetchText(state.playlistUrl, state.headers, control, cookieJar);
                HlsPlaylist.MediaPlaylist fresh = HlsPlaylist.parseMedia(text, state.playlistUrl);
                if (fresh.segments.size() == state.media.segments.size()) {
                    state.media = fresh;
                    lastAt.set(System.currentTimeMillis());
                    if (listener != null) {
                        listener.onLog("Token segmen HLS diperbarui otomatis");
                    }
                    return true;
                }
            } catch (Exception ignored) {
            }
            return false;
        }
    }

    public interface CopyProgress {
        void onCopied(long copiedBytes, long totalBytes);
    }

    /**
     * Streams either single data.part, legacy part_XXXX, or HLS (init + segments) to destination OutputStream
     * while optionally computing SHA-256 on the fly in a single zero-extra-pass read.
     */
    public static String copyToOutput(
            File partDir,
            boolean singleFile,
            boolean hasHlsInit,
            int partCount,
            long expectedTotalBytes,
            boolean computeSha256,
            OutputStream out,
            CopyProgress progress
    ) throws IOException {
        MessageDigest sha = null;
        if (computeSha256) {
            try {
                sha = MessageDigest.getInstance("SHA-256");
            } catch (Exception ignored) {
            }
        }
        byte[] buf = new byte[262144]; // 256 KB buffer for blazing fast merge/copy
        long copied = 0L;
        long lastCbAt = 0L;

        List<File> inputs = new ArrayList<>();
        if (singleFile) {
            inputs.add(dataPartFile(partDir));
        } else {
            if (hasHlsInit) {
                File initF = hlsInitFile(partDir);
                if (initF.exists()) {
                    inputs.add(initF);
                }
            }
            for (int i = 0; i < partCount; i++) {
                inputs.add(legacyPartFile(partDir, i));
            }
        }

        for (File src : inputs) {
            try (FileInputStream fis = new FileInputStream(src)) {
                int r;
                while ((r = fis.read(buf)) >= 0) {
                    if (r == 0) {
                        continue;
                    }
                    out.write(buf, 0, r);
                    if (sha != null) {
                        sha.update(buf, 0, r);
                    }
                    copied += r;
                    long now = System.currentTimeMillis();
                    if (progress != null && (now - lastCbAt >= 200L || copied == expectedTotalBytes)) {
                        lastCbAt = now;
                        progress.onCopied(copied, expectedTotalBytes);
                    }
                }
            }
        }
        out.flush();
        if (progress != null) {
            progress.onCopied(copied, expectedTotalBytes);
        }
        if (sha == null) {
            return null;
        }
        return toHex(sha.digest());
    }

    public static String sha256OfFile(File file) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[262144];
            try (FileInputStream fis = new FileInputStream(file)) {
                int r;
                while ((r = fis.read(buf)) >= 0) {
                    if (r > 0) {
                        md.update(buf, 0, r);
                    }
                }
            }
            return toHex(md.digest());
        } catch (IOException ioe) {
            throw ioe;
        } catch (Exception e) {
            throw new IOException("SHA-256 error: " + e.getMessage(), e);
        }
    }

    public static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >>> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    private static boolean isSpeedLimitedCheck(AdaptiveController.TokenBucketLimiter limiter) {
        return limiter != null && limiter.isLimited();
    }

    private static long sumDownloaded(List<ChunkPlanner.Chunk> chunks) {
        long s = 0L;
        for (ChunkPlanner.Chunk c : chunks) {
            s += c.downloaded;
        }
        return s;
    }

    private static boolean hasHeader(Map<String, String> headers, String name) {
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

    private static void emitStatus(TransferListener listener, String detail) {
        if (listener != null) {
            listener.onStatus(detail);
        }
    }

    private static void log(TransferListener listener, String msg) {
        if (listener != null) {
            listener.onLog(msg);
        }
    }

    private static void notifyState(TransferListener listener, FileTransferState state) {
        if (listener != null) {
            listener.onStateUpdated(state);
        }
    }
}
