package com.jaiden.steorra.core.network.bedrock.registry;

import com.jaiden.steorra.api.block.BlockProperty;
import com.jaiden.steorra.api.block.BlockState;
import com.jaiden.steorra.api.block.BlockStateRegistry;
import com.jaiden.steorra.api.block.BlockType;
import com.jaiden.steorra.api.nbt.CompoundTag;
import com.jaiden.steorra.api.nbt.NbtDocument;
import com.jaiden.steorra.api.nbt.NbtFormat;
import com.jaiden.steorra.api.nbt.NbtIo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class BedrockBlockPaletteLoader {
    private BedrockBlockPaletteLoader() {}

    public static LoadedPalette load(byte[] nbt, NbtFormat format) {
        List<NbtDocument> documents = NbtIo.readAll(nbt, format);
        ArrayList<CompoundTag> entries = new ArrayList<>(documents.size());
        for (NbtDocument document : documents) {
            if (!(document.root() instanceof CompoundTag compound)) {
                throw new IllegalArgumentException("Bedrock block palette root must be TAG_Compound, got " + document.root().type());
            }
            entries.add(compound);
        }
        return load(entries);
    }

    public static LoadedPalette load(List<CompoundTag> paletteEntries) {
        Objects.requireNonNull(paletteEntries, "paletteEntries");
        if (paletteEntries.isEmpty()) throw new IllegalArgumentException("Bedrock block palette is empty");

        ArrayList<BedrockBlockStateDefinition> definitions = new ArrayList<>(paletteEntries.size());
        LinkedHashMap<String, TypeAccumulator> accumulators = new LinkedHashMap<>();
        for (CompoundTag entry : paletteEntries) {
            BedrockBlockStateDefinition definition = BedrockBlockStateNbtCodec.decode(entry);
            definitions.add(definition);
            accumulators.computeIfAbsent(definition.identifier(), ignored -> new TypeAccumulator(definition.identifier()))
                    .accept(definition.states());
        }

        BlockStateRegistry semanticRegistry = new BlockStateRegistry();
        for (TypeAccumulator accumulator : accumulators.values()) semanticRegistry.register(accumulator.build());
        semanticRegistry.freeze();

        ArrayList<BlockState> runtimeStates = new ArrayList<>(definitions.size());
        for (BedrockBlockStateDefinition definition : definitions) {
            runtimeStates.add(semanticRegistry.type(definition.identifier()).state(definition.states()));
        }
        return new LoadedPalette(semanticRegistry, new BedrockBlockRuntimeRegistry(runtimeStates), List.copyOf(definitions));
    }

    public record LoadedPalette(BlockStateRegistry blockStates, BedrockBlockRuntimeRegistry runtimeIds,
                                List<BedrockBlockStateDefinition> definitions) {
        public LoadedPalette {
            Objects.requireNonNull(blockStates, "blockStates");
            Objects.requireNonNull(runtimeIds, "runtimeIds");
            definitions = List.copyOf(Objects.requireNonNull(definitions, "definitions"));
        }
    }

    private static final class TypeAccumulator {
        private final String identifier;
        private final LinkedHashMap<String, PropertyAccumulator> properties = new LinkedHashMap<>();
        private final List<Map<String, ?>> states = new ArrayList<>();

        TypeAccumulator(String identifier) { this.identifier = identifier; }

        void accept(Map<String, Object> state) {
            if (!states.isEmpty() && !properties.keySet().equals(state.keySet())) {
                throw new IllegalArgumentException("Inconsistent property set in Bedrock palette for " + identifier);
            }
            for (Map.Entry<String, Object> entry : state.entrySet()) {
                properties.computeIfAbsent(entry.getKey(), ignored -> new PropertyAccumulator(entry.getKey(), entry.getValue()))
                        .accept(entry.getValue());
            }
            states.add(Collections.unmodifiableMap(new LinkedHashMap<>(state)));
        }

        BlockType build() {
            BlockType.Builder builder = BlockType.builder(identifier);
            for (PropertyAccumulator property : properties.values()) builder.property(property.build());
            for (Map<String, ?> state : states) builder.validState(state);
            builder.defaultState(states.getFirst());
            return builder.build();
        }
    }

    private static final class PropertyAccumulator {
        private final String name;
        private final Class<?> type;
        private final LinkedHashSet<Object> values = new LinkedHashSet<>();

        PropertyAccumulator(String name, Object firstValue) {
            this.name = name;
            this.type = firstValue.getClass();
            accept(firstValue);
        }

        void accept(Object value) {
            if (value.getClass() != type) throw new IllegalArgumentException("Mixed value types for Bedrock block property " + name);
            values.add(value);
        }

        BlockProperty<?> build() {
            Object defaultValue = values.getFirst();
            if (type == Boolean.class) return BlockProperty.bool(name, (Boolean) defaultValue);
            if (type == Integer.class) {
                int[] allowed = values.stream().map(Integer.class::cast).mapToInt(Integer::intValue).toArray();
                return BlockProperty.integer(name, (Integer) defaultValue, allowed);
            }
            if (type == String.class) {
                String[] allowed = values.stream().map(String.class::cast).toArray(String[]::new);
                return BlockProperty.string(name, (String) defaultValue, allowed);
            }
            throw new IllegalArgumentException("Unsupported Bedrock block property type " + type.getName());
        }
    }
}
