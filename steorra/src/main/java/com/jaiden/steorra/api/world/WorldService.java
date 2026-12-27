package com.jaiden.steorra.api.world;

import com.jaiden.steorra.api.world.generator.WorldGenerator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface WorldService {
    enum Preset { OVERWORLD, FLAT, SURVIVAL_FLAT, VOID }
    enum State { ABSENT, LOADING, READY, SAVING, CLOSING, CLOSED, FAILED }

    record Definition(UUID id, String name, long seed, String generator, BlockPosition spawn) {}

    List<World> loaded();
    List<Definition> stored();
    State state(String name);
    CompletableFuture<World> create(String name, long seed, Preset preset);
    CompletableFuture<World> createCustom(String name, long seed, String generatorId,
                                          BlockPosition spawn, WorldGenerator generator);
    CompletableFuture<World> open(String name, WorldGenerator generator);
    default CompletableFuture<World> open(String name) { return open(name, null); }
    CompletableFuture<World> adoptLegacy(String name, long seed, Preset preset);
    CompletableFuture<Void> save(World world);
    CompletableFuture<Void> unload(World world);
}
