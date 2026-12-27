package com.jaiden.steorra.api.world;

import com.jaiden.steorra.api.world.chunk.Chunk;

import java.util.Objects;
import java.util.UUID;

public record WorldSettings(
        UUID id,
        String name,
        long seed,
        int dimensionId,
        int minY,
        int height,
        int defaultBiomeId,
        BlockPosition spawn
) {
    public WorldSettings {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(spawn, "spawn");
        if (name.isBlank()) throw new IllegalArgumentException("World name must not be blank");
        if ((minY & 15) != 0) throw new IllegalArgumentException("minY must be aligned to 16 blocks");
        if (height <= 0 || (height & 15) != 0) {
            throw new IllegalArgumentException("height must be a positive multiple of 16");
        }
        if (spawn.y() < minY || spawn.y() >= minY + height) {
            throw new IllegalArgumentException("Spawn Y is outside world bounds");
        }
    }

    public static WorldSettings overworld(String name, long seed, int defaultBiomeId, BlockPosition spawn) {
        return new WorldSettings(
                UUID.nameUUIDFromBytes(("steorra:" + name + ':' + seed).getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                name,
                seed,
                0,
                Chunk.OVERWORLD_MIN_Y,
                Chunk.OVERWORLD_HEIGHT,
                defaultBiomeId,
                spawn
        );
    }

    public int maxY() {
        return minY + height - 1;
    }
}
