package com.jaiden.steorra.core.world;

import com.jaiden.steorra.api.block.BlockStateRegistry;
import com.jaiden.steorra.api.world.ChunkPos;
import com.jaiden.steorra.api.world.chunk.Chunk;
import com.jaiden.steorra.api.world.chunk.ChunkSnapshot;
import com.jaiden.steorra.api.world.provider.WorldProvider;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntUnaryOperator;

public final class DiskWorldProvider implements WorldProvider {
    private static final int MAX_BATCH_SIZE = 16;
    private final Map<RegionFileStore.Region, WriteBatch> queued = new HashMap<>();
    private final Path chunksDirectory;
    private final RegionFileStore regions;
    private final IntUnaryOperator legacyStateIds;
    private final BlockStateRegistry blockStates;
    private final ExecutorService writer;
    private final Object submissionLock = new Object();
    private final ConcurrentMap<Long, CompletableFuture<Void>> pendingWrites = new ConcurrentHashMap<>();
    private final AtomicReference<Throwable> writeFailure = new AtomicReference<>();
    private volatile boolean closed;

    public DiskWorldProvider(Path worldDirectory) {
        this(worldDirectory, IntUnaryOperator.identity());
    }

    public DiskWorldProvider(Path worldDirectory, IntUnaryOperator legacyStateIds) {
        this(worldDirectory, null, legacyStateIds);
    }

    public DiskWorldProvider(Path worldDirectory, BlockStateRegistry blockStates, IntUnaryOperator legacyStateIds) {
        this.legacyStateIds = Objects.requireNonNull(legacyStateIds, "legacyStateIds");
        this.blockStates = blockStates;
        Objects.requireNonNull(worldDirectory, "worldDirectory");
        Path directory = worldDirectory.toAbsolutePath().normalize();
        chunksDirectory = directory.resolve("chunks");
        regions = new RegionFileStore(directory.resolve("regions"));
        writer = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "Steorra-Chunk-Writer");
            thread.setDaemon(true);
            return thread;
        });
    }

    @Override
    public Optional<Chunk> loadChunk(int chunkX, int chunkZ) {
        ensureOpen();
        awaitPending(ChunkPos.key(chunkX, chunkZ));
        checkWriteFailure();
        try {
            byte[] bytes = regions.read(chunkX, chunkZ);
            if (bytes == null) {
                Path path = chunkPath(chunkX, chunkZ);
                if (!Files.isRegularFile(path)) return Optional.empty();
                try (var input = Files.newInputStream(path)) {
                    bytes = input.readNBytes(ChunkCodec.MAX_FILE_BYTES + 1);
                    if (bytes.length > ChunkCodec.MAX_FILE_BYTES) {
                        throw new ChunkStorageException("Chunk file exceeds its size limit");
                    }
                }
            }
            return Optional.of(ChunkCodec.decode(bytes, chunkX, chunkZ, legacyStateIds, blockStates).restore());
        } catch (IOException exception) {
            throw new ChunkStorageException("Failed to read chunk " + chunkX + ',' + chunkZ, exception);
        }
    }

    @Override
    public void saveChunk(Chunk chunk) {
        ensureOpen();
        ChunkSnapshot snapshot = ChunkSnapshot.capture(Objects.requireNonNull(chunk, "chunk"));
        long key = ChunkPos.key(snapshot.x(), snapshot.z());
        var region = RegionFileStore.Region.of(snapshot.x(), snapshot.z());
        synchronized (submissionLock) {
            ensureOpen();
            WriteBatch batch = queued.get(region);
            if (batch == null) {
                batch = new WriteBatch(region);
                queued.put(region, batch);
                writer.execute(batch);
            }
            batch.snapshots.put(key, snapshot);
            pendingWrites.put(key, batch.done);
            if (batch.snapshots.size() >= MAX_BATCH_SIZE) queued.remove(region);
        }
    }

    @Override
    public boolean hasChunk(int chunkX, int chunkZ) {
        ensureOpen();
        awaitPending(ChunkPos.key(chunkX, chunkZ));
        checkWriteFailure();
        try {
            return regions.contains(chunkX, chunkZ) || Files.isRegularFile(chunkPath(chunkX, chunkZ));
        } catch (IOException exception) {
            throw new ChunkStorageException("Failed to check chunk " + chunkX + ',' + chunkZ, exception);
        }
    }

    @Override
    public void flush() {
        ensureOpen();
        CompletableFuture<Void> barrier;
        synchronized (submissionLock) {
            ensureOpen();
            queued.clear();
            barrier = CompletableFuture.runAsync(() -> {}, writer);
        }
        await(barrier);
        checkWriteFailure();
    }

    @Override
    public void close() {
        CompletableFuture<Void> barrier;
        synchronized (submissionLock) {
            if (closed) return;
            closed = true;
            queued.clear();
            barrier = CompletableFuture.runAsync(() -> {}, writer);
            writer.shutdown();
        }
        await(barrier);
        try {
            if (!writer.awaitTermination(10, TimeUnit.SECONDS)) {
                writer.shutdownNow();
                if (!writer.awaitTermination(10, TimeUnit.SECONDS)) {
                    throw new ChunkStorageException("Chunk writer did not stop");
                }
            }
        } catch (InterruptedException exception) {
            writer.shutdownNow();
            Thread.currentThread().interrupt();
            throw new ChunkStorageException("Interrupted while stopping chunk writer", exception);
        }
        checkWriteFailure();
    }

    Path chunkPath(int chunkX, int chunkZ) {
        return chunksDirectory.resolve("c." + chunkX + "." + chunkZ + ".stc");
    }

    private final class WriteBatch implements Runnable {
        private final RegionFileStore.Region region;
        private final Map<Long, ChunkSnapshot> snapshots = new LinkedHashMap<>();
        private final CompletableFuture<Void> done = new CompletableFuture<>();

        private WriteBatch(RegionFileStore.Region region) {
            this.region = region;
        }

        @Override
        public void run() {
            synchronized (submissionLock) {
                queued.remove(region, this);
            }
            try {
                var chunks = new ArrayList<RegionFileStore.ChunkWrite>(snapshots.size());
                for (ChunkSnapshot snapshot : snapshots.values()) {
                    chunks.add(new RegionFileStore.ChunkWrite(snapshot.x(), snapshot.z(),
                            ChunkCodec.encode(snapshot, blockStates)));
                }
                regions.writeBatch(region, chunks);
                done.complete(null);
            } catch (Throwable failure) {
                var error = new ChunkStorageException("Failed to save region " + region.x() + ',' + region.z(), failure);
                writeFailure.compareAndSet(null, error);
                done.completeExceptionally(error);
                if (failure instanceof Error fatal) throw fatal;
            } finally {
                for (long key : snapshots.keySet()) pendingWrites.remove(key, done);
            }
        }
    }

    public int pendingSaves() { return pendingWrites.size(); }

    private void awaitPending(long key) {
        CompletableFuture<Void> future = pendingWrites.get(key);
        if (future != null) com.jaiden.steorra.core.TimingsProfiler.time("Pending disk write wait", () -> await(future));
    }

    private static void await(CompletableFuture<Void> future) {
        try {
            future.join();
        } catch (CompletionException exception) {
            Throwable cause = unwrap(exception);
            if (cause instanceof RuntimeException runtimeException) throw runtimeException;
            throw new ChunkStorageException("Asynchronous chunk write failed", cause);
        }
    }

    private void checkWriteFailure() {
        Throwable failure = writeFailure.get();
        if (failure == null) return;
        if (failure instanceof RuntimeException runtimeException) throw runtimeException;
        throw new ChunkStorageException("Asynchronous chunk write failed", failure);
    }

    private void ensureOpen() {
        if (closed) throw new IllegalStateException("World provider is closed");
    }

    private static Throwable unwrap(Throwable failure) {
        Throwable current = failure;
        while ((current instanceof CompletionException) && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }
}
