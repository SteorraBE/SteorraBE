package com.jaiden.steorra.api.block;

import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public final class BlockStateRegistry {
    private final Map<String, BlockType> types = new LinkedHashMap<>();
    private final Map<BlockType, Integer> firstStateIds = new IdentityHashMap<>();
    private final List<BlockState> states = new ArrayList<>();
    private boolean frozen;

    public synchronized void register(BlockType type) {
        Objects.requireNonNull(type, "type");
        ensureMutable();
        if (types.putIfAbsent(type.identifier(), type) != null) throw new IllegalArgumentException("Block type already registered: " + type.identifier());
        firstStateIds.put(type, states.size());
        states.addAll(type.states());
    }

    public synchronized void freeze() { frozen = true; }
    public synchronized boolean frozen() { return frozen; }
    public synchronized int typeCount() { return types.size(); }
    public synchronized int stateCount() { return states.size(); }
    public synchronized Collection<BlockType> types() { return List.copyOf(types.values()); }

    public synchronized Optional<BlockType> findType(String identifier) { return Optional.ofNullable(types.get(identifier)); }
    public synchronized BlockType type(String identifier) {
        BlockType type = types.get(identifier);
        if (type == null) throw new IllegalArgumentException("Unknown block type " + identifier);
        return type;
    }

    public synchronized Optional<BlockState> findState(String identifier, Map<String, ?> properties) {
        BlockType type = types.get(Objects.requireNonNull(identifier, "identifier"));
        if (type == null) return Optional.empty();
        try {
            return Optional.of(type.state(Objects.requireNonNull(properties, "properties")));
        } catch (IllegalArgumentException ignored) {
            return Optional.empty();
        }
    }

    public synchronized BlockState requireState(String identifier, Map<String, ?> properties) {
        return findState(identifier, properties)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unknown block state " + identifier + Objects.requireNonNull(properties, "properties")));
    }

    public synchronized BlockState resolve(BlockState state) {
        Objects.requireNonNull(state, "state");
        return requireState(state.identifier(), state.properties());
    }

    public synchronized int stateId(BlockState state) {
        if (state == null) throw new IllegalArgumentException("Unregistered block state null");
        Integer first = firstStateIds.get(state.type());
        if (first != null) return first + state.localIndex();
        BlockState registered = resolve(state);
        return firstStateIds.get(registered.type()) + registered.localIndex();
    }

    public synchronized BlockState state(int internalId) {
        if (internalId < 0 || internalId >= states.size()) throw new IllegalArgumentException("Invalid internal block state ID " + internalId);
        return states.get(internalId);
    }

    private void ensureMutable() {
        if (frozen) throw new IllegalStateException("Block registry is frozen");
    }
}
