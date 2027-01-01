package com.jaiden.steorra.extension;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletionStage;

public interface Worlds {
    record Position(String world, int x, int y, int z) {}
    record Definition(UUID id, String name, long seed, String generator, Position spawn) {}
    enum Preset { OVERWORLD, FLAT, SURVIVAL_FLAT, VOID }

    List<String> loaded();
    String primary();
    List<Definition> stored();
    String state(String name);
    CompletionStage<String> create(String name, long seed, Preset preset);
    CompletionStage<String> createCustom(Position spawn, long seed, String generatorId, Generator generator);
    CompletionStage<String> open(String name, Generator generator);
    CompletionStage<String> adoptLegacy(String name, long seed, Preset preset);
    CompletionStage<Void> save(String name);
    CompletionStage<Void> unload(String name);
    String block(Position position);
    void setBlock(Position position, String material);
    boolean placeCustom(Position position, String id);
    boolean matches(Position position, String id);
    boolean spawner(Position position, String species);

    interface Generator {
        void generate(long seed, int chunkX, int chunkZ, BlockWriter blocks);
    }

    interface BlockWriter {
        void set(int localX, int y, int localZ, String material);
    }
}
