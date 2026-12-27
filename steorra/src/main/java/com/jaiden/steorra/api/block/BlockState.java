package com.jaiden.steorra.api.block;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class BlockState {
    private final BlockType type;
    private final List<Object> values;
    private volatile Map<String, Object> propertyValues;
    private final int hash;
    private final int localIndex;

    BlockState(BlockType type, List<Object> values, int localIndex) {
        this.type = Objects.requireNonNull(type, "type");
        this.values = List.copyOf(values);
        int result = 31 * type.identifier().hashCode();
        for (int i = 0; i < values.size(); i++) {
            result += type.properties().get(i).name().hashCode() ^ this.values.get(i).hashCode();
        }
        this.hash = result;
        this.localIndex = localIndex;
    }

    public BlockType type() { return type; }
    public String identifier() { return type.identifier(); }
    public int localIndex() { return localIndex; }

    public <T> T get(BlockProperty<T> property) {
        int index = type.propertyIndex(property);
        return property.valueType().cast(values.get(index));
    }

    public Object get(String propertyName) {
        return values.get(type.propertyIndex(propertyName));
    }

    public <T> BlockState with(BlockProperty<T> property, T value) {
        property.validate(value);
        int index = type.propertyIndex(property);
        java.util.ArrayList<Object> changed = new java.util.ArrayList<>(values);
        changed.set(index, value);
        return type.resolveValues(changed);
    }

    public Map<String, Object> properties() {
        Map<String, Object> cached = propertyValues;
        if (cached != null) return cached;
        if (values.isEmpty()) return Map.of();
        var mapped = new LinkedHashMap<String, Object>();
        for (int i = 0; i < values.size(); i++) {
            mapped.put(type.properties().get(i).name(), values.get(i));
        }
        cached = Collections.unmodifiableMap(mapped);
        propertyValues = cached;
        return cached;
    }

    List<Object> rawValues() { return values; }

    @Override public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof BlockState state) || hash != state.hash) return false;
        if (type == state.type) return localIndex == state.localIndex;
        return identifier().equals(state.identifier()) && properties().equals(state.properties());
    }

    @Override public int hashCode() {
        return hash;
    }

    @Override public String toString() {
        return properties().isEmpty() ? identifier() : identifier() + properties();
    }
}
