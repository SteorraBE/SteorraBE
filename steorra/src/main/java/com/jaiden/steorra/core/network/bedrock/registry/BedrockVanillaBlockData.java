package com.jaiden.steorra.core.network.bedrock.registry;

import com.jaiden.steorra.api.block.BlockStateRegistry;
import com.jaiden.steorra.api.block.BlockType;
import com.jaiden.steorra.api.block.VanillaBlocks;
import com.jaiden.steorra.api.nbt.NbtFormat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.IntUnaryOperator;

public final class BedrockVanillaBlockData {
    public static final String PALETTE_VERSION = "1.26.70";
    public static final String RESOURCE_PATH = "/bedrock/" + PALETTE_VERSION + "/canonical_block_states.nbt";
    public static final Path DATA_DIRECTORY = Path.of("data", "bedrock", PALETTE_VERSION);
    public static final Path EXTERNAL_PATH = DATA_DIRECTORY.resolve("canonical_block_states.nbt");

    private BedrockVanillaBlockData() {}

    public static Path ensureExternalDataDirectory() {
        Path directory = DATA_DIRECTORY.toAbsolutePath().normalize();
        try {
            Files.createDirectories(directory);
            return directory;
        } catch (IOException exception) {
            throw new IllegalStateException("Failed to create Bedrock data directory " + directory, exception);
        }
    }

    public static Path externalPalettePath() {
        return ensureExternalDataDirectory().resolve(EXTERNAL_PATH.getFileName());
    }

    public static LoadedBlockData load() {
        Path external = externalPalettePath();
        if (!Files.isRegularFile(external)) {
            LoadedBlockData compiled = CompiledPalette.read();
            if (compiled != null) return compiled;
        }
        return load(external, RESOURCE_PATH);
    }

    public static IntUnaryOperator legacyStateIdMapping(BlockStateRegistry current) {
        Path legacyPath = Path.of("data", "bedrock", "1.26.45", "canonical_block_states.nbt");
        BlockStateRegistry legacy = load(legacyPath, "/bedrock/1.26.45/canonical_block_states.nbt").blockStates();
        int[] mappedIds = new int[legacy.stateCount()];
        for (int id = 0; id < mappedIds.length; id++) {
            var state = legacy.state(id);
            var type = current.findType(state.identifier());
            if (type.isEmpty()) {
                mappedIds[id] = -1;
                continue;
            }

            BlockType currentType = type.get();
            var properties = new LinkedHashMap<>(currentType.defaultState().properties());
            state.properties().forEach((name, value) -> properties.replace(name, value));
            mappedIds[id] = current.findState(state.identifier(), properties)
                    .map(current::stateId)
                    .orElse(-1);
        }
        return id -> {
            if (id < 0 || id >= mappedIds.length || mappedIds[id] < 0) {
                throw new IllegalArgumentException("Cannot migrate legacy block state ID " + id);
            }
            return mappedIds[id];
        };
    }

    private static LoadedBlockData load(Path externalPath, String resourcePath) {
        if (Files.isRegularFile(externalPath)) {
            try {
                return loadCanonical(Files.readAllBytes(externalPath));
            } catch (IOException exception) {
                throw new IllegalStateException("Failed to read canonical Bedrock block palette " + externalPath, exception);
            }
        }

        try (InputStream input = BedrockVanillaBlockData.class.getResourceAsStream(resourcePath)) {
            if (input == null) return fallback();
            return loadCanonical(input.readAllBytes());
        } catch (IOException exception) {
            throw new IllegalStateException("Failed to read canonical Bedrock block palette " + resourcePath, exception);
        }
    }

    private static LoadedBlockData loadCanonical(byte[] bytes) {
        if (bytes.length == 0) throw new IllegalStateException("Canonical Bedrock block palette is empty");
        BedrockBlockPaletteLoader.LoadedPalette loaded = BedrockBlockPaletteLoader.load(bytes, NbtFormat.NETWORK);
        return new LoadedBlockData(loaded.blockStates(), loaded.runtimeIds(), true, loaded.definitions().size());
    }

    private static LoadedBlockData fallback() {
        BlockStateRegistry registry = VanillaBlocks.createBootstrapRegistry();

        BedrockBlockRuntimeRegistry runtimeIds = new BedrockBlockRuntimeRegistry(List.of());
        return new LoadedBlockData(registry, runtimeIds, false, 0);
    }

    public record LoadedBlockData(BlockStateRegistry blockStates,
                                  BedrockBlockRuntimeRegistry runtimeIds,
                                  boolean canonical,
                                  int runtimeStateCount) {
        public LoadedBlockData {
            Objects.requireNonNull(blockStates, "blockStates");
            Objects.requireNonNull(runtimeIds, "runtimeIds");
            if (runtimeStateCount < 0) throw new IllegalArgumentException("runtimeStateCount must be non-negative");
        }
    }
}
