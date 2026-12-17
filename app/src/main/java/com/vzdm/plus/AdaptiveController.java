package com.vzdm.plus;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Smart adaptive intelligence for VZDM v3.0:
 * - Per-host profiling (learned max safe concurrency, HTTP/1.1 vs HTTP/2, auto-Referer memory)
 * - AIMD adaptive concurrency scaling (backs off cleanly on 429/503/resets, probes back up)
 * - EWMA + 3-second sliding-window speed estimator that decays cleanly when stalled
 * - Token-bucket global bandwidth limiter reacting instantaneously to speed-limit changes
 * - Stall / zombie socket detection for individual workers
 */
public final class AdaptiveController {

    public static final class HostProfile {
        public volatile int learnedMaxThreads = 32;
        public volatile boolean preferStandardHttp2 = false;
        public volatile String autoReferer = null;
        public volatile long rateLimitUntilMs = 0L;
        public volatile int consecutiveHttp11Drops = 0;
        public volatile long lastRateLimitAt = 0L;

        public synchronized void recordRateLimit(int currentThreads, long retryAfterMs) {
            long now = System.currentTimeMillis();
            this.lastRateLimitAt = now;
            int halved = Math.max(1, currentThreads / 2);
            this.learnedMaxThreads = Math.min(this.learnedMaxThreads, halved);
            if (retryAfterMs > 0) {
                this.rateLimitUntilMs = Math.max(this.rateLimitUntilMs, now + retryAfterMs);
            }
        }

        public synchronized void recordHealthyChunk() {
            long now = System.currentTimeMillis();
            if (this.learnedMaxThreads < 32 && (now - this.lastRateLimitAt) > 60_000L) {
                this.learnedMaxThreads = Math.min(32, this.learnedMaxThreads + 1);
                this.lastRateLimitAt = now;
            }
        }
    }

    private static final ConcurrentHashMap<String, HostProfile> HOST_PROFILES = new ConcurrentHashMap<>();

    public static HostProfile profileFor(String url) {
        String host = HttpCore.hostOf(url);
        if (host.isEmpty()) {
            return new HostProfile();
        }
        HostProfile existing = HOST_PROFILES.get(host);
        if (existing != null) {
            return existing;
        }
        HostProfile created = new HostProfile();
        HostProfile prev = HOST_PROFILES.putIfAbsent(host, created);
        return prev != null ? prev : created;
    }

    public static void clearHostProfiles() {
        HOST_PROFILES.clear();
    }

    /**
     * Per-download AIMD concurrency manager.
     */
    public static final class ConcurrencyBrain {
        private final int maxRequested;
        private final boolean adaptiveEnabled;
        private final HostProfile hostProfile;

        private int allowedThreads;
        private long globalBackoffUntilMs = 0L;
        private int transientBurstCount = 0;
        private long transientWindowStart = 0L;
        private int healthyCompletions = 0;
        private long lastScaleChangeAt = System.currentTimeMillis();
        private boolean forceStandardProtocol = false;

        public ConcurrencyBrain(int maxRequested, boolean adaptiveEnabled, HostProfile hostProfile) {
            this.maxRequested = Math.max(1, Math.min(32, maxRequested));
            this.adaptiveEnabled = adaptiveEnabled;
            this.hostProfile = hostProfile;
            this.forceStandardProtocol = hostProfile != null && hostProfile.preferStandardHttp2;
            if (adaptiveEnabled && hostProfile != null) {
                this.allowedThreads = Math.max(1, Math.min(this.maxRequested, hostProfile.learnedMaxThreads));
            } else {
                this.allowedThreads = this.maxRequested;
            }
        }

        public synchronized int allowedThreads() {
            return this.allowedThreads;
        }

        public synchronized boolean shouldUseMultiTcpHttp11() {
            return !this.forceStandardProtocol && this.allowedThreads > 1 && HttpCore.preferHttp11MultiTcp;
        }

        public synchronized boolean isWorkerPermitted(int workerIndex) {
            return workerIndex < this.allowedThreads;
        }

        public synchronized long backoffRemainingMs() {
            long now = System.currentTimeMillis();
            long until = this.globalBackoffUntilMs;
            if (this.hostProfile != null) {
                until = Math.max(until, this.hostProfile.rateLimitUntilMs);
            }
            return Math.max(0L, until - now);
        }

        public synchronized boolean isInBackoff() {
            return backoffRemainingMs() > 0L;
        }

        public synchronized long onRateLimited(long retryAfterMs, int attempt) {
            long now = System.currentTimeMillis();
            long waitMs = retryAfterMs > 0
                    ? retryAfterMs
                    : computeBackoffWithJitter(attempt, 1500L, 30_000L);
            this.globalBackoffUntilMs = Math.max(this.globalBackoffUntilMs, now + waitMs);
            this.healthyCompletions = 0;
            if (this.adaptiveEnabled) {
                int next = Math.max(1, this.allowedThreads / 2);
                if (next < this.allowedThreads) {
                    this.allowedThreads = next;
                    this.lastScaleChangeAt = now;
                }
                if (this.hostProfile != null) {
                    this.hostProfile.recordRateLimit(this.allowedThreads * 2, waitMs);
                }
            }
            return waitMs;
        }

        public synchronized void onTransientError(boolean usedHttp11) {
            long now = System.currentTimeMillis();
            if (now - this.transientWindowStart > 12_000L) {
                this.transientWindowStart = now;
                this.transientBurstCount = 0;
            }
            this.transientBurstCount++;
            this.healthyCompletions = 0;

            if (usedHttp11 && this.hostProfile != null) {
                this.hostProfile.consecutiveHttp11Drops++;
                if (this.hostProfile.consecutiveHttp11Drops >= 6) {
                    this.forceStandardProtocol = true;
                    this.hostProfile.preferStandardHttp2 = true;
                }
            }

            if (this.adaptiveEnabled && this.transientBurstCount >= 3 && this.allowedThreads > 2
                    && (now - this.lastScaleChangeAt) > 4000L) {
                this.allowedThreads = Math.max(2, (this.allowedThreads * 2) / 3);
                this.lastScaleChangeAt = now;
                this.transientBurstCount = 0;
            }
        }

        public synchronized void onChunkSuccess() {
            if (this.hostProfile != null) {
                this.hostProfile.consecutiveHttp11Drops = 0;
                this.hostProfile.recordHealthyChunk();
            }
            if (!this.adaptiveEnabled) {
                return;
            }
            this.healthyCompletions++;
            long now = System.currentTimeMillis();
            if (this.allowedThreads < this.maxRequested
                    && this.healthyCompletions >= 2
                    && (now - this.lastScaleChangeAt) > 15_000L) {
                this.allowedThreads = Math.min(this.maxRequested, this.allowedThreads + 1);
                this.lastScaleChangeAt = now;
                this.healthyCompletions = 0;
            }
        }

        public static long computeBackoffWithJitter(int attempt, long baseMs, long maxMs) {
            long exp = baseMs * (1L << Math.min(attempt, 6));
            long capped = Math.min(maxMs, exp);
            long jitter = ThreadLocalRandom.current().nextLong(Math.max(1L, capped / 3L));
            return Math.min(maxMs, capped + jitter);
        }
    }

    /**
     * Smooth 3-second sliding window + EWMA speed tracker.
     * Accurately decays to 0 B/s on network stalls via periodic tick().
     */
    public static final class SmartSpeedTracker implements HttpCore.ByteListener {
        private static final int BUCKETS = 12; // 12 * 250ms = 3.0s window
        private static final long BUCKET_MS = 250L;

        private final long[] bucketBytes = new long[BUCKETS];
        private final long[] bucketIndex = new long[BUCKETS];
        private final long startTimeMs = System.currentTimeMillis();
        private long totalSessionBytes = 0L;
        private double ewmaBps = 0.0d;
        private long peakBps = 0L;
        private long lastByteAt = System.currentTimeMillis();

        public interface Callback {
            void onProgress(long deltaBytes, long currentBps, long avgBps, long peakBps);
        }

        private final Callback callback;
        private long lastNotifyAt = 0L;

        public SmartSpeedTracker(Callback callback) {
            this.callback = callback;
        }

        @Override
        public void onBytes(int count) {
            if (count <= 0) {
                return;
            }
            long now = System.currentTimeMillis();
            long curBps;
            long avgBps;
            long pkBps;
            boolean shouldNotify;
            synchronized (this) {
                long idx = now / BUCKET_MS;
                int slot = (int) (idx % BUCKETS);
                if (this.bucketIndex[slot] != idx) {
                    this.bucketIndex[slot] = idx;
                    this.bucketBytes[slot] = 0L;
                }
                this.bucketBytes[slot] += count;
                this.totalSessionBytes += count;
                this.lastByteAt = now;

                shouldNotify = (now - this.lastNotifyAt) >= 350L;
                if (shouldNotify) {
                    this.lastNotifyAt = now;
                    curBps = computeCurrentBpsLocked(now);
                    avgBps = computeAvgBpsLocked(now);
                    pkBps = this.peakBps;
                } else {
                    curBps = Math.round(this.ewmaBps);
                    avgBps = computeAvgBpsLocked(now);
                    pkBps = this.peakBps;
                }
            }
            if (this.callback != null) {
                this.callback.onProgress(count, curBps, avgBps, pkBps);
            }
        }

        /**
         * Periodic tick (every ~500ms) so speed smoothly decays to 0 B/s if transfer stalls.
         */
        public long tick() {
            long now = System.currentTimeMillis();
            long curBps;
            long avgBps;
            long pkBps;
            synchronized (this) {
                curBps = computeCurrentBpsLocked(now);
                avgBps = computeAvgBpsLocked(now);
                pkBps = this.peakBps;
                this.lastNotifyAt = now;
            }
            if (this.callback != null) {
                this.callback.onProgress(0L, curBps, avgBps, pkBps);
            }
            return curBps;
        }

        public synchronized long currentBps() {
            return computeCurrentBpsLocked(System.currentTimeMillis());
        }

        public synchronized long peakBps() {
            return this.peakBps;
        }

        public synchronized long avgBps() {
            return computeAvgBpsLocked(System.currentTimeMillis());
        }

        public synchronized long idleMs() {
            return Math.max(0L, System.currentTimeMillis() - this.lastByteAt);
        }

        private long computeCurrentBpsLocked(long now) {
            long currentIdx = now / BUCKET_MS;
            long sum = 0L;
            int activeBuckets = 0;
            for (int i = 0; i < BUCKETS; i++) {
                long age = currentIdx - this.bucketIndex[i];
                if (age >= 0 && age < BUCKETS) {
                    sum += this.bucketBytes[i];
                    activeBuckets++;
                }
            }
            long elapsedMs = Math.max(BUCKET_MS, Math.min(BUCKETS * BUCKET_MS, now - this.startTimeMs));
            long windowBps = (activeBuckets == 0 || (now - this.lastByteAt) > 3000L)
                    ? 0L
                    : (sum * 1000L) / elapsedMs;

            if (windowBps == 0L) {
                this.ewmaBps = this.ewmaBps * 0.45d;
                if (this.ewmaBps < 256.0d) {
                    this.ewmaBps = 0.0d;
                }
            } else if (this.ewmaBps <= 0.0d) {
                this.ewmaBps = windowBps;
            } else {
                this.ewmaBps = (0.38d * windowBps) + (0.62d * this.ewmaBps);
            }
            long rounded = Math.round(this.ewmaBps);
            if (rounded > this.peakBps) {
                this.peakBps = rounded;
            }
            return rounded;
        }

        private long computeAvgBpsLocked(long now) {
            long elapsedMs = Math.max(1000L, now - this.startTimeMs);
            return (this.totalSessionBytes * 1000L) / elapsedMs;
        }
    }

    /**
     * Smooth Token Bucket global speed limiter.
     * Supports live changes to speedLimitKbps without stalling workers on old sleep deadlines.
     */
    public static final class TokenBucketLimiter {
        public interface LimitProvider {
            int limitKbps();
        }

        private final LimitProvider provider;
        private double tokens = 0.0d;
        private long lastRefillNs = System.nanoTime();

        public TokenBucketLimiter(LimitProvider provider) {
            this.provider = provider;
        }

        public HttpCore.SpeedLimiter forControl(final HttpCore.Control control) {
            return bytes -> acquire(bytes, control);
        }

        public boolean isLimited() {
            return this.provider.limitKbps() > 0;
        }

        public void acquire(int bytes, HttpCore.Control control) throws HttpCore.PausedException {
            if (bytes <= 0) {
                return;
            }
            while (true) {
                if (control != null) {
                    control.check();
                }
                int kbps = this.provider.limitKbps();
                if (kbps <= 0) {
                    return;
                }
                double bytesPerSec = kbps * 1024.0d;
                double maxBurst = Math.max(bytes, bytesPerSec * 0.5d);
                long sleepMs;
                synchronized (this) {
                    long nowNs = System.nanoTime();
                    double dtSec = Math.max(0.0d, (nowNs - this.lastRefillNs) / 1_000_000_000.0d);
                    this.lastRefillNs = nowNs;
                    this.tokens = Math.min(maxBurst, this.tokens + (dtSec * bytesPerSec));
                    if (this.tokens >= bytes) {
                        this.tokens -= bytes;
                        return;
                    }
                    double deficit = bytes - this.tokens;
                    sleepMs = Math.max(10L, Math.min(150L, (long) Math.ceil((deficit / bytesPerSec) * 1000.0d)));
                }
                HttpCore.sleepInterruptible(sleepMs, control);
            }
        }
    }

    /**
     * Evaluates active workers and triggers targeted socket reconnect on stalled/zombie connections.
     */
    public static int detectAndResetStalls(
            Map<Integer, ChunkPlanner.Chunk> activeChunksByWorker,
            Map<Integer, HttpCore.WorkerHandle> handlesByWorker,
            long aggregateBps,
            int timeoutMs,
            boolean inBackoff,
            boolean speedLimited
    ) {
        if (inBackoff || speedLimited || activeChunksByWorker.isEmpty()) {
            return 0;
        }
        long now = System.currentTimeMillis();
        // Fast detection when sibling workers prove the network is healthy
        long stallThresholdMs = (aggregateBps > 150_000L && activeChunksByWorker.size() > 1)
                ? Math.max(6000L, Math.min(10_000L, timeoutMs / 2L))
                : Math.max(10_000L, Math.min(18_000L, (timeoutMs * 3L) / 4L));

        int resetCount = 0;
        for (Map.Entry<Integer, ChunkPlanner.Chunk> e : activeChunksByWorker.entrySet()) {
            int wid = e.getKey();
            ChunkPlanner.Chunk c = e.getValue();
            if (c == null || c.lastActivityAt <= 0L) {
                continue;
            }
            long idle = now - c.lastActivityAt;
            if (idle >= stallThresholdMs) {
                HttpCore.WorkerHandle handle = handlesByWorker.get(wid);
                if (handle != null && !handle.stallTriggered.get()) {
                    handle.triggerStallReconnect();
                    resetCount++;
                }
            }
        }
        return resetCount;
    }

    private AdaptiveController() {
    }
}
