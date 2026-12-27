package com.jaiden.steorra.api.block;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class BlockState {
    private final BlockType type;
    private final List<Object> values;
    private final Map<String, Object> propertyValues;
    private final int localIndex;

    BlockState(BlockType type, List<Object> values, int localIndex) {
        this.type = Objects.requireNonNull(type, "type");
        this.values = List.copyOf(values);
        LinkedHashMap<String, Object> mappedValues = new LinkedHashMap<>();
        List<BlockProperty<?>> properties = type.properties();
        for (int index = 0; index < properties.size(); index++) {
            mappedValues.put(properties.get(index).name(), this.values.get(index));
        }
        this.propertyValues = Collections.unmodifiableMap(mappedValues);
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
        return propertyValues;
    }

    List<Object> rawValues() { return values; }

    @Override public boolean equals(Object other) {
        return other instanceof BlockState state
                && identifier().equals(state.identifier())
                && propertyValues.equals(state.propertyValues);
    }

    @Override public int hashCode() {
        return 31 * identifier().hashCode() + propertyValues.hashCode();
    }

    @Override public String toString() {
        return properties().isEmpty() ? identifier() : identifier() + properties();
    }
}
