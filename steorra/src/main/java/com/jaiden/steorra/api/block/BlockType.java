package com.jaiden.steorra.api.block;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class BlockType {
    private static final int MAX_STATES_PER_TYPE = 65_536;

    private static final java.util.regex.Pattern VALID_NAME = java.util.regex.Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    private final String identifier;
    private final List<BlockProperty<?>> properties;
    private final Map<String, Integer> propertyIndices;
    private final List<BlockState> states;
    private final Map<List<Object>, BlockState> statesByValues;
    private final BlockState defaultState;

    private BlockType(Builder builder, int[][] indexedStates) {
        this.identifier = validateIdentifier(builder.identifier);
        this.properties = List.copyOf(builder.properties);
        LinkedHashMap<String, Integer> indices = new LinkedHashMap<>();
        for (int i = 0; i < properties.size(); i++) {
            if (indices.put(properties.get(i).name(), i) != null) {
                throw new IllegalArgumentException("Duplicate block property " + properties.get(i).name() + " for " + identifier);
            }
        }
        this.propertyIndices = Collections.unmodifiableMap(indices);

        List<List<Object>> stateValues;
        if (indexedStates != null) stateValues = decodeIndices(indexedStates);
        else if (builder.validStates.isEmpty()) stateValues = enumerateCartesian(properties);
        else stateValues = validateExplicitStates(builder.validStates);
        if (stateValues.isEmpty()) throw new IllegalArgumentException("Block type has no states: " + identifier);
        if (stateValues.size() > MAX_STATES_PER_TYPE) throw new IllegalArgumentException("Block type has too many states: " + identifier);

        ArrayList<BlockState> builtStates = new ArrayList<>(stateValues.size());
        HashMap<List<Object>, BlockState> byValues = HashMap.newHashMap(stateValues.size());
        for (int index = 0; index < stateValues.size(); index++) {
            List<Object> values = List.copyOf(stateValues.get(index));
            BlockState state = new BlockState(this, values, index);
            if (byValues.put(values, state) != null) throw new IllegalArgumentException("Duplicate state for " + identifier + ": " + values);
            builtStates.add(state);
        }
        this.states = List.copyOf(builtStates);
        this.statesByValues = Collections.unmodifiableMap(byValues);

        List<Object> defaultValues = builder.defaultValues == null ? defaultValues(properties) : valuesFor(builder.defaultValues);
        BlockState resolvedDefault = statesByValues.get(defaultValues);
        if (resolvedDefault == null) throw new IllegalArgumentException("Default state is not valid for " + identifier + ": " + builder.defaultValues);
        this.defaultState = resolvedDefault;
    }

    public static Builder builder(String identifier) { return new Builder(identifier); }
    public String identifier() { return identifier; }
    public List<BlockProperty<?>> properties() { return properties; }
    public List<BlockState> states() { return states; }
    public BlockState defaultState() { return defaultState; }

    public BlockState state(Map<String, ?> values) { return resolveValues(valuesFor(values)); }

    int propertyIndex(BlockProperty<?> property) {
        Objects.requireNonNull(property, "property");
        int index = propertyIndex(property.name());
        if (properties.get(index) != property) throw new IllegalArgumentException("Property object does not belong to block type " + identifier);
        return index;
    }

    int propertyIndex(String name) {
        Integer index = propertyIndices.get(name);
        if (index == null) throw new IllegalArgumentException("Unknown property '" + name + "' for " + identifier);
        return index;
    }

    BlockState resolveValues(List<Object> values) {
        BlockState state = statesByValues.get(values);
        if (state == null) throw new IllegalArgumentException("Invalid state combination for " + identifier + ": " + values);
        return state;
    }

    private List<Object> valuesFor(Map<String, ?> supplied) {
        Objects.requireNonNull(supplied, "supplied");
        if (supplied.size() != properties.size()) {
            throw new IllegalArgumentException("State for " + identifier + " must specify exactly " + properties.size() + " properties");
        }
        ArrayList<Object> result = new ArrayList<>(properties.size());
        for (BlockProperty<?> property : properties) {
            if (!supplied.containsKey(property.name())) throw new IllegalArgumentException("Missing property " + property.name() + " for " + identifier);
            Object value = supplied.get(property.name());
            property.validate(value);
            result.add(value);
        }
        for (String name : supplied.keySet()) {
            if (!propertyIndices.containsKey(name)) throw new IllegalArgumentException("Unknown property " + name + " for " + identifier);
        }
        return List.copyOf(result);
    }

    private List<List<Object>> decodeIndices(int[][] rows) {
        if (rows.length > MAX_STATES_PER_TYPE) throw new IllegalArgumentException("Too many states for " + identifier);
        var result = new ArrayList<List<Object>>(rows.length);
        for (int[] row : rows) {
            if (row.length != properties.size()) throw new IllegalArgumentException("Wrong property count for " + identifier);
            Object[] values = new Object[row.length];
            for (int i = 0; i < row.length; i++) values[i] = properties.get(i).allowedValues().get(row[i]);
            result.add(List.of(values));
        }
        return result;
    }

    private List<List<Object>> validateExplicitStates(List<Map<String, ?>> validStates) {
        ArrayList<List<Object>> result = new ArrayList<>(validStates.size());
        for (Map<String, ?> state : validStates) result.add(valuesFor(state));
        return result;
    }

    private static List<List<Object>> enumerateCartesian(List<BlockProperty<?>> properties) {
        ArrayList<List<Object>> result = new ArrayList<>();
        enumerate(properties, 0, new ArrayList<>(), result);
        return result;
    }

    private static void enumerate(List<BlockProperty<?>> properties, int index, ArrayList<Object> current, List<List<Object>> output) {
        if (index == properties.size()) {
            output.add(List.copyOf(current));
            if (output.size() > MAX_STATES_PER_TYPE) throw new IllegalArgumentException("Block state Cartesian product is too large");
            return;
        }
        for (Object value : properties.get(index).allowedValues()) {
            current.add(value);
            enumerate(properties, index + 1, current, output);
            current.removeLast();
        }
    }

    private static List<Object> defaultValues(List<BlockProperty<?>> properties) {
        return properties.stream().map(BlockProperty::defaultValue).map(Object.class::cast).toList();
    }

    private static String validateIdentifier(String identifier) {
        Objects.requireNonNull(identifier, "identifier");
        if (!VALID_NAME.matcher(identifier).matches()) throw new IllegalArgumentException("Invalid namespaced block identifier '" + identifier + "'");
        return identifier;
    }

    public static final class Builder {
        private final String identifier;
        private final List<BlockProperty<?>> properties = new ArrayList<>();
        private final List<Map<String, ?>> validStates = new ArrayList<>();
        private Map<String, ?> defaultValues;

        private Builder(String identifier) { this.identifier = identifier; }
        public Builder property(BlockProperty<?> property) { properties.add(Objects.requireNonNull(property, "property")); return this; }

        public Builder validState(Map<String, ?> values) { validStates.add(Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(values, "values")))); return this; }
        public Builder defaultState(Map<String, ?> values) { defaultValues = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(values, "values"))); return this; }
        public BlockType build() { return new BlockType(this, null); }

        public BlockType buildIndexed(int[][] stateIndices) {
            if (!validStates.isEmpty()) throw new IllegalStateException("Cannot mix explicit and indexed states");
            return new BlockType(this, Objects.requireNonNull(stateIndices, "stateIndices"));
        }
    }
}
