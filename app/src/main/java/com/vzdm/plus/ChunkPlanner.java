package com.vzdm.plus;

import java.util.ArrayList;
import java.util.List;

public final class ChunkPlanner {
    public static final int STATE_PENDING = 0;
    public static final int STATE_ACTIVE = 1;
    public static final int STATE_DONE = 2;

    public static final class Chunk {
        public final long start;
        public volatile long end;
        public volatile long downloaded;

        // Runtime scheduling & work-stealing coordination (not persisted)
        public transient volatile long inFlightEnd = 0L;
        public transient volatile int state = STATE_PENDING;
        public transient volatile int ownerWorkerId = -1;
        public transient volatile long lastActivityAt = 0L;
        public transient volatile long startedAt = 0L;
        public transient volatile long startBytesAtClaim = 0L;

        public Chunk(long start, long end, long downloaded) {
            this.start = start;
            this.end = end;
            this.downloaded = downloaded;
            this.inFlightEnd = start + Math.max(0L, downloaded);
            if (end >= 0 && downloaded >= (end - start + 1L)) {
                this.state = STATE_DONE;
            }
        }

        public synchronized boolean isComplete() {
            return this.end >= 0 && this.downloaded >= size();
        }

        public synchronized long size() {
            if (this.end < 0) {
                return -1L;
            }
            return (this.end - this.start) + 1L;
        }

        public synchronized long remaining() {
            if (this.end < 0) {
                return Long.MAX_VALUE;
            }
            return Math.max(0L, ((this.end - this.start) + 1L) - this.downloaded);
        }
    }

    /**
     * Thread-safe IDM-style Dynamic Work-Stealing scheduler.
     * Hands out pending chunks first; once none remain, bisects the largest active chunk
     * so idle fast workers immediately help finish slow/straggler ranges with zero overlap.
     */
    public static final class DynamicScheduler {
        private static final int MAX_TOTAL_CHUNKS = 1024;

        private final List<Chunk> chunks;
        private final boolean workStealingEnabled;
        private final long minSplitHalfBytes;
        private int stealCount = 0;

        public DynamicScheduler(List<Chunk> chunks, boolean workStealingEnabled, long totalBytes) {
            this.chunks = chunks;
            this.workStealingEnabled = workStealingEnabled;
            long adaptiveHalf = totalBytes > 0 ? (totalBytes / 64L) : 524288L;
            this.minSplitHalfBytes = Math.max(262144L, Math.min(524288L, adaptiveHalf));
            for (Chunk c : this.chunks) {
                synchronized (c) {
                    c.inFlightEnd = c.start + Math.max(0L, c.downloaded);
                    c.ownerWorkerId = -1;
                    c.state = c.isComplete() ? STATE_DONE : STATE_PENDING;
                }
            }
        }

        public DynamicScheduler(List<Chunk> chunks, boolean workStealingEnabled, long totalBytes, long customMinSplitHalfBytes) {
            this.chunks = chunks;
            this.workStealingEnabled = workStealingEnabled;
            this.minSplitHalfBytes = Math.max(32768L, customMinSplitHalfBytes);
            for (Chunk c : this.chunks) {
                synchronized (c) {
                    c.inFlightEnd = c.start + Math.max(0L, c.downloaded);
                    c.ownerWorkerId = -1;
                    c.state = c.isComplete() ? STATE_DONE : STATE_PENDING;
                }
            }
        }

        public synchronized Chunk acquireWork(int workerId) {
            long now = System.currentTimeMillis();
            // 1. Prefer unstarted/retried PENDING chunks in order
            for (Chunk c : this.chunks) {
                synchronized (c) {
                    if (c.state == STATE_PENDING) {
                        if (c.isComplete()) {
                            c.state = STATE_DONE;
                            continue;
                        }
                        c.state = STATE_ACTIVE;
                        c.ownerWorkerId = workerId;
                        c.lastActivityAt = now;
                        c.startedAt = now;
                        c.startBytesAtClaim = c.downloaded;
                        return c;
                    }
                }
            }

            // 2. Dynamic Live Work-Stealing: split the active chunk with the largest remaining bytes!
            if (!this.workStealingEnabled || this.chunks.size() >= MAX_TOTAL_CHUNKS) {
                return null;
            }

            Chunk bestVictim = null;
            int bestIndex = -1;
            long bestSplitRemaining = 0L;

            for (int i = 0; i < this.chunks.size(); i++) {
                Chunk c = this.chunks.get(i);
                synchronized (c) {
                    if (c.state != STATE_ACTIVE || c.end < 0) {
                        continue;
                    }
                    long safeCursor = Math.max(c.start + c.downloaded, c.inFlightEnd);
                    long rem = (c.end - safeCursor) + 1L;
                    if (rem >= (this.minSplitHalfBytes * 2L) && rem > bestSplitRemaining) {
                        bestSplitRemaining = rem;
                        bestVictim = c;
                        bestIndex = i;
                    }
                }
            }

            if (bestVictim == null) {
                return null;
            }

            synchronized (bestVictim) {
                if (bestVictim.state != STATE_ACTIVE || bestVictim.end < 0) {
                    return null;
                }
                long safeCursor = Math.max(bestVictim.start + bestVictim.downloaded, bestVictim.inFlightEnd);
                long rem = (bestVictim.end - safeCursor) + 1L;
                if (rem < (this.minSplitHalfBytes * 2L)) {
                    return null;
                }
                long oldEnd = bestVictim.end;
                long mid = safeCursor + (rem / 2L) - 1L;
                if (mid < safeCursor || mid >= oldEnd) {
                    return null;
                }
                // Shrink victim's end atomically; victim will stop right at mid on its next buffer check
                bestVictim.end = mid;

                Chunk stolen = new Chunk(mid + 1L, oldEnd, 0L);
                stolen.state = STATE_ACTIVE;
                stolen.ownerWorkerId = workerId;
                stolen.lastActivityAt = now;
                stolen.startedAt = now;
                stolen.startBytesAtClaim = 0L;

                // Keep chunks sorted in exact byte-offset order for SegmentView & verification
                this.chunks.add(bestIndex + 1, stolen);
                this.stealCount++;
                return stolen;
            }
        }

        public synchronized void markDone(Chunk chunk, int workerId) {
            synchronized (chunk) {
                chunk.state = STATE_DONE;
                if (chunk.ownerWorkerId == workerId) {
                    chunk.ownerWorkerId = -1;
                }
            }
        }

        public synchronized void releaseForRetry(Chunk chunk, int workerId) {
            synchronized (chunk) {
                if (chunk.ownerWorkerId == workerId) {
                    chunk.ownerWorkerId = -1;
                }
                chunk.state = chunk.isComplete() ? STATE_DONE : STATE_PENDING;
            }
        }

        public synchronized int activeCount() {
            int count = 0;
            for (Chunk c : this.chunks) {
                if (c.state == STATE_ACTIVE) {
                    count++;
                }
            }
            return count;
        }

        public synchronized boolean hasUnfinishedWork() {
            for (Chunk c : this.chunks) {
                if (c.state != STATE_DONE && !c.isComplete()) {
                    return true;
                }
            }
            return false;
        }

        public synchronized boolean isAllComplete() {
            if (this.chunks.isEmpty()) {
                return false;
            }
            for (Chunk c : this.chunks) {
                if (!c.isComplete()) {
                    return false;
                }
            }
            return true;
        }

        public synchronized int stealCount() {
            return this.stealCount;
        }

        public synchronized List<Chunk> snapshot() {
            return new ArrayList<>(this.chunks);
        }
    }

    private ChunkPlanner() {
    }

    public static int effectiveThreads(long totalBytes, int requestedThreads, int chunkCount) {
        int clamped = Math.max(1, Math.min(32, requestedThreads));
        if (totalBytes <= 0) {
            return 1;
        }
        if (totalBytes < 524288L) { // < 512 KB -> 1 connection is faster than TLS handshake overhead
            return 1;
        }
        if (totalBytes < 2_097_152L) { // < 2 MB -> cap at 4 threads
            clamped = Math.min(clamped, 4);
        } else if (totalBytes < 8_388_608L) { // < 8 MB -> cap at 8 threads
            clamped = Math.min(clamped, 8);
        }
        if (chunkCount > 0) {
            return Math.max(1, Math.min(clamped, chunkCount));
        }
        return clamped;
    }

    public static List<Chunk> plan(long totalBytes, int threads) {
        return plan(totalBytes, threads, 0, true);
    }

    public static List<Chunk> plan(long totalBytes, int threads, int customChunkMb) {
        return plan(totalBytes, threads, customChunkMb, true);
    }

    /**
     * Plans initial chunks smartly:
     * - When dynamic single-file work-stealing is active and chunkSizeMb == 0 (Auto), creates
     *   clean large slices matching effectiveThreads (so minimal HTTP overhead + full TCP window ramp),
     *   letting DynamicScheduler split stragglers on demand.
     * - When customChunkMb > 0 or legacy multi-part mode is used, cuts fixed-size chunks.
     */
    public static List<Chunk> plan(long totalBytes, int threads, int customChunkMb, boolean dynamicWorkStealMode) {
        List<Chunk> list = new ArrayList<>();
        if (totalBytes <= 0) {
            list.add(new Chunk(0L, -1L, 0L));
            return list;
        }

        int eff = effectiveThreads(totalBytes, threads, 0);
        if (dynamicWorkStealMode && customChunkMb <= 0) {
            int initialSlices = eff;
            // For very large files (> 256 MB), cap initial chunk size around 32 MB so progress
            // checkpoints stay granular while work-stealing handles any stragglers.
            long sliceSize = (totalBytes + initialSlices - 1L) / initialSlices;
            long maxAutoSlice = 32L * 1024L * 1024L;
            if (sliceSize > maxAutoSlice) {
                sliceSize = maxAutoSlice;
            }
            while (((totalBytes + sliceSize - 1L) / sliceSize) > 512L) {
                sliceSize *= 2L;
            }
            long pos = 0L;
            while (pos < totalBytes) {
                long end = Math.min(totalBytes - 1L, pos + sliceSize - 1L);
                list.add(new Chunk(pos, end, 0L));
                pos = end + 1L;
            }
            return list;
        }

        long targetCount = Math.max(1L, eff * 4L);
        long chunkSize = Math.max(1048576L, Math.min(8388608L, (totalBytes + targetCount - 1L) / targetCount));
        if (customChunkMb > 0) {
            chunkSize = customChunkMb * 1024L * 1024L;
        }
        while (((totalBytes + chunkSize - 1L) / chunkSize) > 1024L) {
            chunkSize *= 2L;
        }
        long pos = 0L;
        while (pos < totalBytes) {
            long end = Math.min(totalBytes - 1L, pos + chunkSize - 1L);
            list.add(new Chunk(pos, end, 0L));
            pos = end + 1L;
        }
        return list;
    }
}
