package com.jaiden.steorra.api.block;

import com.jaiden.steorra.api.nbt.ByteTag;
import com.jaiden.steorra.api.nbt.IntTag;
import com.jaiden.steorra.api.nbt.NbtTag;
import com.jaiden.steorra.api.nbt.StringTag;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public final class BlockProperty<T> {
    private static final java.util.regex.Pattern VALID_NAME = java.util.regex.Pattern.compile("[a-z0-9_.:/-]+");
    private final String name;
    private final Class<T> valueType;
    private final T defaultValue;
    private final List<T> allowedValues;

    private BlockProperty(String name, Class<T> valueType, T defaultValue, List<T> allowedValues) {
        this.name = validateName(name);
        this.valueType = Objects.requireNonNull(valueType, "valueType");
        this.defaultValue = Objects.requireNonNull(defaultValue, "defaultValue");
        Objects.requireNonNull(allowedValues, "allowedValues");
        Set<T> unique = new LinkedHashSet<>(allowedValues);
        if (unique.isEmpty()) throw new IllegalArgumentException("Block property must have at least one allowed value");
        if (!unique.contains(defaultValue)) throw new IllegalArgumentException("Default value must be allowed for property " + name);
        for (T value : unique) {
            if (!valueType.isInstance(value)) throw new IllegalArgumentException("Invalid value type for property " + name);
        }
        this.allowedValues = List.copyOf(unique);
    }

    public static BlockProperty<Boolean> bool(String name, boolean defaultValue) {
        return new BlockProperty<>(name, Boolean.class, defaultValue, List.of(false, true));
    }

    public static BlockProperty<Integer> integer(String name, int defaultValue, int... allowedValues) {
        if (allowedValues.length == 0) throw new IllegalArgumentException("Integer property requires allowed values");
        var values = new java.util.ArrayList<Integer>(allowedValues.length);
        for (int value : allowedValues) values.add(value);
        return new BlockProperty<>(name, Integer.class, defaultValue, values);
    }

    public static BlockProperty<Integer> integerRange(String name, int defaultValue, int min, int max) {
        if (max < min) throw new IllegalArgumentException("max must be >= min");
        java.util.ArrayList<Integer> values = new java.util.ArrayList<>(max - min + 1);
        for (int value = min; value <= max; value++) values.add(value);
        return new BlockProperty<>(name, Integer.class, defaultValue, values);
    }

    public static BlockProperty<String> string(String name, String defaultValue, String... allowedValues) {
        return new BlockProperty<>(name, String.class, defaultValue, List.of(allowedValues));
    }

    public String name() { return name; }
    public Class<T> valueType() { return valueType; }
    public T defaultValue() { return defaultValue; }
    public List<T> allowedValues() { return allowedValues; }

    public void validate(Object value) {
        if (!valueType.isInstance(value) || !allowedValues.contains(valueType.cast(value))) {
            throw new IllegalArgumentException("Invalid value '" + value + "' for block property " + name + "; allowed=" + allowedValues);
        }
    }

    public NbtTag toNbt(Object value) {
        validate(value);
        if (value instanceof Boolean booleanValue) return ByteTag.of(booleanValue);
        if (value instanceof Integer intValue) return new IntTag(intValue);
        if (value instanceof String stringValue) return new StringTag(stringValue);
        throw new IllegalStateException("Unsupported block property type " + valueType.getName());
    }

    public Object fromNbt(NbtTag tag) {
        Object value;
        if (valueType == Boolean.class && tag instanceof ByteTag byteTag) value = byteTag.booleanValue();
        else if (valueType == Integer.class && tag instanceof IntTag intTag) value = intTag.value();
        else if (valueType == String.class && tag instanceof StringTag stringTag) value = stringTag.value();
        else throw new IllegalArgumentException("NBT type " + tag.type() + " does not match block property " + name);
        validate(value);
        return value;
    }

    @Override public String toString() { return name; }

    private static String validateName(String name) {
        Objects.requireNonNull(name, "name");
        if (name.isBlank() || !VALID_NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("Invalid block property name '" + name + "'");
        }
        return name;
    }
}
