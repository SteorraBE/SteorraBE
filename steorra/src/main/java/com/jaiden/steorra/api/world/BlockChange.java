package com.jaiden.steorra.api.world;

import com.jaiden.steorra.api.block.BlockState;

import java.util.Objects;

public record BlockChange(
        World world,
        BlockPosition position,
        int oldStateId,
        int newStateId,
        long chunkRevision
) {
    public BlockChange {
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(position, "position");
        if (oldStateId < 0 || newStateId < 0) {
            throw new IllegalArgumentException("Block-state IDs cannot be negative");
        }
        if (chunkRevision < 0) {
            throw new IllegalArgumentException("Chunk revision cannot be negative");
        }
    }

    public BlockState oldState() {
        return world.blockStates().state(oldStateId);
    }

    public BlockState newState() {
        return world.blockStates().state(newStateId);
    }
}
