package com.jaiden.steorra.core.world;

import com.jaiden.steorra.api.block.BlockStateRegistry;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockVanillaBlockData;

import java.util.function.IntUnaryOperator;

public final class LegacyBlockIds implements IntUnaryOperator {
    private final BlockStateRegistry states;
    private volatile IntUnaryOperator mapping;

    public LegacyBlockIds(BlockStateRegistry states) {
        this.states = states;
    }

    @Override
    public int applyAsInt(int id) {
        IntUnaryOperator current = mapping;
        return (current == null ? initialize() : current).applyAsInt(id);
    }

    private synchronized IntUnaryOperator initialize() {
        if (mapping == null) mapping = BedrockVanillaBlockData.legacyStateIdMapping(states);
        return mapping;
    }
}
