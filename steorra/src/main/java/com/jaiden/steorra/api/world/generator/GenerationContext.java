package com.jaiden.steorra.api.world.generator;

import com.jaiden.steorra.api.block.BlockStateRegistry;
import com.jaiden.steorra.api.world.WorldSettings;

import java.util.Objects;

public record GenerationContext(WorldSettings settings, BlockStateRegistry blockStates) {
    public GenerationContext {
        Objects.requireNonNull(settings, "settings");
        Objects.requireNonNull(blockStates, "blockStates");
    }

    public long seed() {
        return settings.seed();
    }
}
