package com.jaiden.steorra.core.world;

import com.jaiden.steorra.api.world.ChunkPos;
import com.jaiden.steorra.api.world.chunk.Chunk;
import com.jaiden.steorra.api.world.provider.WorldProvider;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public final class MemoryWorldProvider implements WorldProvider {
    private final ConcurrentMap<Long, Chunk> chunks = new ConcurrentHashMap<>();

    @Override
    public Optional<Chunk> loadChunk(int chunkX, int chunkZ) {
        return Optional.ofNullable(chunks.get(ChunkPos.key(chunkX, chunkZ)));
    }

    @Override
    public void saveChunk(Chunk chunk) {
        chunks.put(ChunkPos.key(chunk.x(), chunk.z()), chunk);
    }

    @Override
    public boolean hasChunk(int chunkX, int chunkZ) {
        return chunks.containsKey(ChunkPos.key(chunkX, chunkZ));
    }

    public int storedChunkCount() {
        return chunks.size();
    }

    @Override
    public void close() {
        chunks.clear();
    }
}
