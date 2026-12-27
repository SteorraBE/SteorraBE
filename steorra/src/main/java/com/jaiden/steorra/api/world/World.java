package com.jaiden.steorra.api.world;

import com.jaiden.steorra.api.block.BlockState;
import com.jaiden.steorra.api.block.BlockStateRegistry;
import com.jaiden.steorra.api.world.chunk.Chunk;
import com.jaiden.steorra.api.world.generator.GenerationContext;
import com.jaiden.steorra.api.world.generator.WorldGenerator;
import com.jaiden.steorra.api.world.provider.WorldProvider;

import com.jaiden.steorra.core.TimingsProfiler;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

public final class World implements AutoCloseable {
    public static final int TICKS_PER_DAY = 24_000;
    private volatile int dayTime;
    private final WorldSettings settings;
    private final BlockStateRegistry blockStates;
    private final WorldProvider provider;
    private final WorldGenerator generator;
    private final GenerationContext generationContext;
    private final int airStateId;
    private final ConcurrentMap<Long, Chunk> loadedChunks = new ConcurrentHashMap<>();
    private final ConcurrentMap<Long, AtomicInteger> chunkTickets = new ConcurrentHashMap<>();
    private final ConcurrentMap<Long, Long> chunkLastAccessNanos = new ConcurrentHashMap<>();
    private final CopyOnWriteArrayList<BlockChangeListener> blockChangeListeners = new CopyOnWriteArrayList<>();
    private final CopyOnWriteArrayList<BlockBreakProgressListener> blockBreakProgressListeners = new CopyOnWriteArrayList<>();
    public enum Weather { CLEAR, RAIN, THUNDER }

    private volatile WorldRules rules = WorldRules.DEFAULT;
    private volatile Weather weather = Weather.CLEAR;
    private int weatherTicks = 12_000;
    private final java.util.SplittableRandom climate;
    private volatile boolean closed;

    public World(WorldSettings settings,
                 BlockStateRegistry blockStates,
                 WorldProvider provider,
                 WorldGenerator generator) {
        this.settings = Objects.requireNonNull(settings, "settings");
        climate = new java.util.SplittableRandom(settings.seed() ^ 0x6a381bd9L);
        this.blockStates = Objects.requireNonNull(blockStates, "blockStates");
        this.provider = Objects.requireNonNull(provider, "provider");
        this.generator = Objects.requireNonNull(generator, "generator");
        this.generationContext = new GenerationContext(settings, blockStates);
        this.airStateId = blockStates.stateId(blockStates.type("minecraft:air").defaultState());
    }

    public WorldSettings settings() { return settings; }
    public String name() { return settings.name(); }
    public java.util.UUID id() { return settings.id(); }
    public long seed() { return settings.seed(); }
    public BlockPosition spawn() { return settings.spawn(); }
    public boolean safeLanding(BlockPosition feet) {
        return com.jaiden.steorra.core.player.PlayerCollision.safeLanding(this,feet);
    }
    public BlockStateRegistry blockStates() { return blockStates; }
    public WorldProvider provider() { return provider; }
    public WorldGenerator generator() { return generator; }
    public int loadedChunkCount() { return loadedChunks.size(); }
    public boolean closed() { return closed; }
    public WorldRules rules() { return rules; }

    public void setRules(WorldRules rules) {
        if (!rules.contains(spawn().x(), spawn().z())) throw new IllegalArgumentException("Spawn outside world border");
        this.rules = rules;
    }

    public Weather weather() { return weather; }

    public synchronized void setWeather(Weather next, int ticks) {
        if (ticks <= 0 || (settings.dimensionId() != 0 && next != Weather.CLEAR))
            throw new IllegalArgumentException("Invalid weather for dimension");
        weather = Objects.requireNonNull(next);
        weatherTicks = ticks;
    }

    public synchronized void tickEnvironment() {
        if (rules.daylightCycle()) setDayTime(dayTime + 1);
        if (settings.dimensionId() == 0 && rules.weatherCycle() && --weatherTicks <= 0) {
            if (weather == Weather.CLEAR)
                setWeather(climate.nextInt(5) == 0 ? Weather.THUNDER : Weather.RAIN, climate.nextInt(6000, 18001));
            else setWeather(Weather.CLEAR, climate.nextInt(12000, 72001));
        }
    }

    public int dayTime() { return dayTime; }

    public void setDayTime(int dayTime) {
        this.dayTime = Math.floorMod(dayTime, TICKS_PER_DAY);
    }

    public Optional<Chunk> loadedChunk(int chunkX, int chunkZ) {
        ensureOpen();
        return Optional.ofNullable(loadedChunks.get(ChunkPos.key(chunkX, chunkZ)));
    }

    public boolean isLoadedChunk(Chunk chunk) {
        return !closed && loadedChunks.get(ChunkPos.key(chunk.x(), chunk.z())) == chunk;
    }

    public Optional<Chunk> loadChunk(int chunkX, int chunkZ) {
        ensureOpen();
        long key = ChunkPos.key(chunkX, chunkZ);
        Chunk loaded = loadedChunks.get(key);
        if (loaded == null) {
            loaded = loadedChunks.computeIfAbsent(key, ignored -> provider.loadChunk(chunkX, chunkZ)
                    .map(chunk -> validateCoordinates(chunk, chunkX, chunkZ)).orElse(null));
        }
        if (loaded != null) {
            touch(key);
        }
        return Optional.ofNullable(loaded);
    }

    public Chunk chunk(int chunkX, int chunkZ) {
        ensureOpen();
        long key = ChunkPos.key(chunkX, chunkZ);
        Chunk loaded = loadedChunks.get(key);
        if (loaded != null) {
            touch(key);
            return loaded;
        }
        Chunk chunk = loadedChunks.computeIfAbsent(key, ignored -> {
            Optional<Chunk> existing;
            String read = "World " + name() + " disk load";
            TimingsProfiler.startSection(read);
            try { existing = provider.loadChunk(chunkX, chunkZ); }
            finally { TimingsProfiler.endSection(read); }
            if (existing.isPresent()) return validateCoordinates(existing.get(), chunkX, chunkZ);

            Chunk generated = new Chunk(
                    chunkX,
                    chunkZ,
                    settings.minY(),
                    settings.height(),
                    airStateId,
                    settings.defaultBiomeId()
            );
            String generate = "World " + name() + " generation";
            TimingsProfiler.startSection(generate);
            try { generator.generate(generationContext, generated); }
            finally { TimingsProfiler.endSection(generate); }
            long revision = generated.revision();
            if (generator.saveUnmodifiedChunks()) provider.saveChunk(generated);
            generated.markClean(revision);
            return generated;
        });
        touch(key);
        return chunk;
    }

    public BlockState blockState(int x, int y, int z) {
        return blockStates.state(blockStateId(x, y, z));
    }

    public BlockState getBlockState(int x, int y, int z) {
        return blockState(x, y, z);
    }

    public int blockStateId(int x, int y, int z) {
        Chunk chunk = chunk(Math.floorDiv(x, 16), Math.floorDiv(z, 16));
        return chunk.blockStateId(Math.floorMod(x, 16), y, Math.floorMod(z, 16));
    }

    public int getBlockStateId(int x, int y, int z) {
        return blockStateId(x, y, z);
    }

    public void setBlockState(int x, int y, int z, BlockState state) {
        Objects.requireNonNull(state, "state");
        updateBlockStateId(x, y, z, blockStates.stateId(blockStates.resolve(state)));
    }

    public void setBlockStateId(int x, int y, int z, int stateId) {
        updateBlockStateId(x, y, z, stateId);
    }

    public Optional<BlockChange> updateBlockStateId(int x, int y, int z, int stateId) {
        return updateBlockStateId(new BlockPosition(x, y, z), null, stateId);
    }

    public Optional<BlockChange> compareAndSetBlockStateId(BlockPosition position, int expectedStateId, int stateId) {
        return updateBlockStateId(position, expectedStateId, stateId);
    }

    public boolean compareAndSetVerticalPair(BlockPosition lower, int expectedLower, int expectedUpper,
                                             int lowerState, int upperState) {
        ensureOpen();
        if (!rules.contains(lower.x(), lower.z())) return false;
        if (lower.y() < settings.minY() || lower.y() >= settings.maxY()) return false;
        blockStates.state(lowerState);
        blockStates.state(upperState);
        Chunk chunk = chunk(Math.floorDiv(lower.x(), 16), Math.floorDiv(lower.z(), 16));
        if (!chunk.replaceVerticalPair(Math.floorMod(lower.x(), 16), lower.y(), Math.floorMod(lower.z(), 16),
                expectedLower, expectedUpper, lowerState, upperState)) return false;
        long revision = chunk.revision();
        if (lowerState != expectedLower) notifyBlockChange(new BlockChange(this, lower, expectedLower, lowerState, revision));
        if (upperState != expectedUpper) notifyBlockChange(new BlockChange(this,
                new BlockPosition(lower.x(), lower.y() + 1, lower.z()), expectedUpper, upperState, revision));
        return true;
    }

    private Optional<BlockChange> updateBlockStateId(BlockPosition position, Integer expectedStateId, int stateId) {
        ensureOpen();
        blockStates.state(stateId);
        if (!rules.contains(position.x(), position.z())) return Optional.empty();
        int x = position.x();
        int z = position.z();
        Chunk chunk = chunk(Math.floorDiv(x, 16), Math.floorDiv(z, 16));
        Chunk.BlockStateUpdate update = chunk.replaceBlockStateId(Math.floorMod(x, 16), position.y(),
                Math.floorMod(z, 16), expectedStateId, stateId);
        if (update == null) return Optional.empty();
        BlockChange change = new BlockChange(this, position, update.previousStateId(), stateId, update.revision());
        notifyBlockChange(change);
        return Optional.of(change);
    }

    private void notifyBlockChange(BlockChange change) {
        for (BlockChangeListener listener : blockChangeListeners) {
            listener.onBlockChanged(change);
        }
    }

    public void addBlockChangeListener(BlockChangeListener listener) {
        ensureOpen();
        blockChangeListeners.addIfAbsent(Objects.requireNonNull(listener, "listener"));
    }

    public void removeBlockChangeListener(BlockChangeListener listener) {
        blockChangeListeners.remove(Objects.requireNonNull(listener, "listener"));
    }

    public void addBlockBreakProgressListener(BlockBreakProgressListener listener) {
        ensureOpen();
        blockBreakProgressListeners.addIfAbsent(Objects.requireNonNull(listener, "listener"));
    }

    public void removeBlockBreakProgressListener(BlockBreakProgressListener listener) {
        blockBreakProgressListeners.remove(Objects.requireNonNull(listener, "listener"));
    }

    public void publishBlockBreakProgress(BlockPosition position, BlockBreakProgress.Phase phase, int ticksToBreak) {
        ensureOpen();
        BlockBreakProgress progress = new BlockBreakProgress(this, position, phase, ticksToBreak);
        for (BlockBreakProgressListener listener : blockBreakProgressListeners) {
            listener.onBlockBreakProgress(progress);
        }
    }

    public void saveChunk(int chunkX, int chunkZ) {
        ensureOpen();
        Chunk chunk = loadedChunks.get(ChunkPos.key(chunkX, chunkZ));
        if (chunk != null) {
            long revision = chunk.revision();
            provider.saveChunk(chunk);
            chunk.markClean(revision);
        }
    }

    public boolean unloadChunk(int chunkX, int chunkZ, boolean save) {
        ensureOpen();
        long key = ChunkPos.key(chunkX, chunkZ);
        if (hasChunkTicket(key) || !loadedChunks.containsKey(key)) return false;
        return loadedChunks.computeIfPresent(key, (ignored, chunk) -> unload(key, chunk, save)) == null;
    }

    private Chunk unload(long key, Chunk chunk, boolean save) {
        if (hasChunkTicket(key)) return chunk;
        if (save && chunk.dirty()) {
            long revision = chunk.revision();
            provider.saveChunk(chunk);
            chunk.markClean(revision);
        }
        if (hasChunkTicket(key)) return chunk;
        chunkLastAccessNanos.remove(key);
        return null;
    }

    public int retainedChunkCount() { return chunkTickets.size(); }

    private java.util.Iterator<Long> maintenance;
    private boolean saveDuringPass;
    private boolean rescanForSave;

    void scheduleMaintenance(boolean autosave) {
        if (maintenance != null) {
            rescanForSave |= autosave;
            return;
        }
        maintenance = loadedChunks.keySet().iterator();
        saveDuringPass = autosave;
    }

    boolean maintain(long now, long idle, long deadline, int limit) {
        if (maintenance == null || closed) return false;
        while (maintenance.hasNext() && limit-- > 0 && System.nanoTime() < deadline) {
            long key = maintenance.next();
            loadedChunks.computeIfPresent(key, (ignored, chunk) -> {
                if (!hasChunkTicket(key) && now - chunkLastAccessNanos.getOrDefault(key, now) >= idle)
                    return unload(key, chunk, true);
                if (saveDuringPass && chunk.dirty()) {
                    long revision = chunk.revision();
                    provider.saveChunk(chunk);
                    chunk.markClean(revision);
                }
                return chunk;
            });
        }
        if (maintenance.hasNext()) return true;
        maintenance = null;
        if (rescanForSave) {
            rescanForSave = false;
            scheduleMaintenance(true);
        }
        return maintenance != null;
    }

    public boolean hasChunkUsers() { return !chunkTickets.isEmpty(); }

    public synchronized void retainChunk(int chunkX, int chunkZ) {
        ensureOpen();
        long key = ChunkPos.key(chunkX, chunkZ);
        chunkTickets.compute(key, (ignored, existing) -> {
            AtomicInteger counter = existing == null ? new AtomicInteger() : existing;
            counter.incrementAndGet();
            return counter;
        });
        touch(key);
    }

    public void releaseChunk(int chunkX, int chunkZ) {
        ensureOpen();
        long key = ChunkPos.key(chunkX, chunkZ);
        chunkTickets.computeIfPresent(key, (ignored, counter) -> counter.decrementAndGet() <= 0 ? null : counter);
        touch(key);
    }

    public int chunkTicketCount(int chunkX, int chunkZ) {
        AtomicInteger counter = chunkTickets.get(ChunkPos.key(chunkX, chunkZ));
        return counter == null ? 0 : Math.max(0, counter.get());
    }

    public int unloadInactiveChunks(long nowNanos, long idleNanos) {
        ensureOpen();
        if (idleNanos < 0) throw new IllegalArgumentException("idleNanos must not be negative");
        int unloaded = 0;
        for (Long key : List.copyOf(loadedChunks.keySet())) {
            if (hasChunkTicket(key)) continue;
            long lastAccess = chunkLastAccessNanos.getOrDefault(key, nowNanos);
            if (nowNanos - lastAccess < idleNanos) continue;
            if (loadedChunks.computeIfPresent(key, (ignored, chunk) ->
                    nowNanos - chunkLastAccessNanos.getOrDefault(key, nowNanos) >= idleNanos
                            ? unload(key, chunk, true) : chunk) == null) {
                unloaded++;
            }
        }
        return unloaded;
    }

    public int saveDirtyChunks() {
        ensureOpen();
        int saved = 0;
        for (Chunk chunk : List.copyOf(loadedChunks.values())) {
            if (chunk.dirty()) {
                long revision = chunk.revision();
                provider.saveChunk(chunk);
                chunk.markClean(revision);
                saved++;
            }
        }
        return saved;
    }

    public void saveAll() {
        ensureOpen();
        List<Chunk> snapshot = new ArrayList<>(loadedChunks.values());
        for (Chunk chunk : snapshot) {
            if (chunk.dirty()) {
                long revision = chunk.revision();
                provider.saveChunk(chunk);
                chunk.markClean(revision);
            }
        }
        provider.flush();
    }

    public synchronized void close(boolean save) {
        if (closed) return;
        if (save) saveAll();
        closed = true;
        maintenance = null;
        loadedChunks.clear();
        chunkTickets.clear();
        chunkLastAccessNanos.clear();
        blockChangeListeners.clear();
        blockBreakProgressListeners.clear();
        provider.close();
    }

    @Override
    public void close() {
        close(true);
    }

    private void ensureOpen() {
        if (closed) throw new IllegalStateException("World '" + name() + "' is closed");
    }

    private Chunk validateCoordinates(Chunk chunk, int expectedX, int expectedZ) {
        Objects.requireNonNull(chunk, "chunk");
        if (chunk.x() != expectedX || chunk.z() != expectedZ) {
            throw new IllegalStateException("Provider returned chunk " + chunk.x() + ',' + chunk.z()
                    + " for requested " + expectedX + ',' + expectedZ);
        }
        if (chunk.minY() != settings.minY() || chunk.height() != settings.height()) {
            throw new IllegalStateException("Provider returned chunk with incompatible world bounds");
        }
        return chunk;
    }

    private void touch(long key) {
        chunkLastAccessNanos.put(key, System.nanoTime());
    }

    private boolean hasChunkTicket(long key) {
        AtomicInteger counter = chunkTickets.get(key);
        return counter != null && counter.get() > 0;
    }
}
