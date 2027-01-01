package com.jaiden.steorra.core.network.bedrock.world;

import com.jaiden.steorra.api.world.ChunkPos;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.chunk.Chunk;
import com.jaiden.steorra.core.TimingsProfiler;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockBlockRuntimeRegistry;
import com.jaiden.steorra.core.network.bedrock.BedrockBatch;
import com.jaiden.steorra.core.network.bedrock.packet.LevelChunkPacket;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public final class BedrockChunkPreparation implements AutoCloseable {
    private static final int JOIN_QUEUE_RESERVE = 8;
    private final BedrockBlockRuntimeRegistry runtimeIds;
    private final ThreadPoolExecutor workers;
    private final int maxEntries;
    private final long maxBytes;
    private final Map<Key, CompletableFuture<PreparedChunk>> inFlight = new HashMap<>();
    private final LinkedHashMap<Key, PreparedChunk> cache = new LinkedHashMap<>(16, 0.75f, true);
    private long cachedBytes;
    private int remaining = Integer.MAX_VALUE;

    public synchronized void beginTick() { remaining = 64; }
    public int queued() { return workers.getQueue().size(); }
    public int active() { return workers.getActiveCount(); }

    public BedrockChunkPreparation(BedrockBlockRuntimeRegistry runtimeIds) {
        this(runtimeIds, Math.clamp(Runtime.getRuntime().availableProcessors() - 2, 1, 4),
                256, 2048, 32L * 1024 * 1024);
    }

    BedrockChunkPreparation(BedrockBlockRuntimeRegistry runtimeIds, int threads, int queuedChunks,
                            int maxEntries, long maxBytes) {
        this.runtimeIds = runtimeIds;
        this.maxEntries = maxEntries;
        this.maxBytes = maxBytes;
        var nextWorker = new AtomicInteger();
        workers = new ThreadPoolExecutor(threads, threads, 0, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(queuedChunks + JOIN_QUEUE_RESERVE), task -> {
                    Thread thread = new Thread(task, "Steorra-Chunk-Worker-" + nextWorker.incrementAndGet());
                    thread.setDaemon(true);
                    return thread;
                });
    }

    public synchronized CompletableFuture<PreparedChunk> tryPrepare(World world, ChunkPos position) {
        if (workers.isShutdown()) return null;
        var key = new Key(world, position);
        var shared = inFlight.get(key);
        if (shared != null) return shared;

        PreparedChunk cached = cache.get(key);
        if (cached != null) {
            if (cached.isCurrent(world)) return CompletableFuture.completedFuture(cached);
            cache.remove(key);
            cachedBytes -= cached.batchLength();
        }
        if (remaining == 0 || workers.getQueue().remainingCapacity() <= JOIN_QUEUE_RESERVE) return null;
        remaining--;
        var result = new CompletableFuture<PreparedChunk>();
        inFlight.put(key, result);
        workers.execute(() -> prepare(key, result));
        return result;
    }

    public synchronized boolean tryExecuteJoin(Runnable task) {
        try {
            workers.execute(task);
            return true;
        } catch (RejectedExecutionException exception) {
            return false;
        }
    }

    private void prepare(Key key, CompletableFuture<PreparedChunk> result) {
        PreparedChunk prepared;
        try {
            World world = key.world();
            Chunk chunk;
            TimingsProfiler.startSection("Background chunk load");
            try {
                chunk = world.chunk(key.position().x(), key.position().z());
            } finally {
                TimingsProfiler.endSection("Background chunk load");
            }
            TimingsProfiler.startSection("Background chunk encode");
            try {
                var serialized = chunk.readConsistently(() -> new Snapshot(chunk.revision(),
                        BedrockChunkSerializer.serialize(chunk, id -> runtimeIds.runtimeId(world.blockStates().state(id)))));
                var payload = serialized.payload();
                var packet = new LevelChunkPacket(chunk.x(), chunk.z(), world.settings().dimensionId(),
                        payload.subChunkCount(), payload.data());
                prepared = new PreparedChunk(chunk, serialized.revision(), BedrockBatch.encode(packet, true));
            } finally {
                TimingsProfiler.endSection("Background chunk encode");
            }
        } catch (RuntimeException | Error failure) {
            synchronized (this) {
                inFlight.remove(key);
            }
            result.completeExceptionally(failure);
            return;
        }

        synchronized (this) {
            if (prepared.isCurrent(key.world()) && prepared.batchLength() <= maxBytes) {
                cache.put(key, prepared);
                cachedBytes += prepared.batchLength();
                while (cache.size() > maxEntries || cachedBytes > maxBytes) {
                    cachedBytes -= cache.pollFirstEntry().getValue().batchLength();
                }
            }
            inFlight.remove(key);
        }
        result.complete(prepared);
    }

    @Override
    public void close() {
        synchronized (this) {
            workers.shutdown();
        }

        boolean interrupted = false;
        try {
            while (!workers.isTerminated()) {
                try {
                    if (workers.awaitTermination(1, TimeUnit.DAYS)) break;
                } catch (InterruptedException exception) {
                    interrupted = true;
                }
            }
        } finally {
            synchronized (this) {
                cache.clear();
                cachedBytes = 0;
            }
            if (interrupted) Thread.currentThread().interrupt();
        }
    }

    private record Snapshot(long revision, BedrockChunkSerializer.SerializedChunk payload) {}
    private record Key(World world, ChunkPos position) {}

    public static final class PreparedChunk {
        private final WeakReference<Chunk> chunk;
        private final long revision;
        private final byte[] batch;

        private PreparedChunk(Chunk chunk, long revision, byte[] batch) {
            this.chunk = new WeakReference<>(chunk);
            this.revision = revision;
            this.batch = batch;
        }

        public byte[] batch() { return batch.clone(); }
        public int batchLength() { return batch.length; }

        public boolean isCurrent(World world) {
            Chunk source = chunk.get();
            return source != null && world.isLoadedChunk(source)
                    && source.revision() == revision;
        }
    }
}
