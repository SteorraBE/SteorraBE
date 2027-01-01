package com.jaiden.steorra.core.network.bedrock.registry;

import com.jaiden.steorra.api.block.BlockState;
import com.jaiden.steorra.api.block.BlockProperty;
import com.jaiden.steorra.api.nbt.CompoundTag;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class BedrockBlockRuntimeRegistry {
    private final Map<Integer, BlockState> byRuntimeId;
    private final Map<BlockState, Integer> byState;

    public BedrockBlockRuntimeRegistry(List<BlockState> states) {
        this(states, null);
    }

    BedrockBlockRuntimeRegistry(List<BlockState> states, int[] ids) {
        Objects.requireNonNull(states, "states");
        if (ids != null && ids.length != states.size()) throw new IllegalArgumentException("Palette size mismatch");
        Map<Integer, BlockState> byHash = HashMap.newHashMap(states.size());
        Map<BlockState, Integer> reverse = HashMap.newHashMap(states.size());
        int index = 0;
        for (BlockState state : states) {
            int runtimeId = ids == null ? BedrockBlockStateNbtCodec.networkHash(state.identifier(), encodeProperties(state)) : ids[index++];
            BlockState previous = byHash.putIfAbsent(runtimeId, state);
            if (previous != null) {
                throw new IllegalArgumentException("Duplicate Bedrock block network ID " + Integer.toUnsignedString(runtimeId)
                        + " for " + previous + " and " + state);
            }
            reverse.put(state, runtimeId);
        }
        this.byRuntimeId = Collections.unmodifiableMap(byHash);
        this.byState = Collections.unmodifiableMap(reverse);
    }

    private static CompoundTag encodeProperties(BlockState state) {
        CompoundTag.Builder states = CompoundTag.builder();
        for (BlockProperty<?> property : state.type().properties()) {
            states.put(property.name(), property.toNbt(state.get(property.name())));
        }
        return states.build();
    }

    public int size() { return byRuntimeId.size(); }

    public BlockState state(int runtimeId) {
        BlockState state = byRuntimeId.get(runtimeId);
        if (state == null) throw new IllegalArgumentException("Unknown Bedrock block network ID " + Integer.toUnsignedString(runtimeId));
        return state;
    }

    public int runtimeId(BlockState state) {
        Integer runtimeId = byState.get(state);
        if (runtimeId == null) throw new IllegalArgumentException("Block state is not present in this Bedrock runtime palette: " + state);
        return runtimeId;
    }

    public boolean contains(BlockState state) { return byState.containsKey(state); }
}
