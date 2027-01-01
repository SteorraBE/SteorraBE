package com.jaiden.steorra.core.extension;

import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.WorldService;
import com.jaiden.steorra.api.world.generator.WorldGenerator;
import com.jaiden.steorra.extension.Worlds;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletionStage;

final class ExtensionWorlds implements Worlds {
    private final ExtensionScope scope;
    private final Map<String, CustomBlock> blocks;

    ExtensionWorlds(ExtensionScope scope, Map<String, CustomBlock> blocks) {
        this.scope = scope;
        this.blocks = blocks;
    }

    private World world(String name) { return scope.server().worlds.find(name).orElseThrow(); }
    public List<String> loaded() { return scope.server().worlds.worlds().stream().map(World::name).toList(); }
    public String primary() { return scope.server().worlds.defaultWorld().name(); }
    public List<Definition> stored() {
        return scope.worlds().stored().stream().map(d -> new Definition(d.id(), d.name(), d.seed(),
                d.generator(), ExtensionValues.position(d.name(), d.spawn()))).toList();
    }
    public String state(String name) { return scope.worlds().state(name).name(); }
    public CompletionStage<String> create(String name, long seed, Preset preset) {
        return scope.worlds().create(name, seed, WorldService.Preset.valueOf(preset.name())).thenApply(World::name);
    }
    public CompletionStage<String> createCustom(Position spawn, long seed, String generatorId, Generator generator) {
        return scope.worlds().createCustom(spawn.world(), seed, generatorId, ExtensionValues.block(spawn),
                adapt(Objects.requireNonNull(generator))).thenApply(World::name);
    }
    private WorldGenerator adapt(Generator generator) {
        return (ctx, chunk) -> generator.generate(ctx.seed(), chunk.x(), chunk.z(), (x, y, z, id) ->
                chunk.setBlockState(x, y, z, ctx.blockStates().type(id).defaultState(), ctx.blockStates()));
    }
    public CompletionStage<String> open(String name, Generator generator) {
        return scope.worlds().open(name, generator == null ? null : adapt(generator)).thenApply(World::name);
    }
    public CompletionStage<String> adoptLegacy(String name, long seed, Preset preset) {
        return scope.worlds().adoptLegacy(name, seed, WorldService.Preset.valueOf(preset.name())).thenApply(World::name);
    }
    public CompletionStage<Void> save(String name) { return scope.worlds().save(world(name)); }
    public CompletionStage<Void> unload(String name) { return scope.worlds().unload(world(name)); }
    public String block(Position p) { return world(p.world()).blockState(p.x(), p.y(), p.z()).identifier(); }
    public void setBlock(Position p, String material) {
        var w = world(p.world());
        w.setBlockState(p.x(), p.y(), p.z(), w.blockStates().type(material).defaultState());
    }
    public boolean placeCustom(Position p, String id) {
        return blocks.get(id).place(world(p.world()), ExtensionValues.block(p));
    }
    public boolean matches(Position p, String id) {
        return blocks.get(id).matches(world(p.world()), ExtensionValues.block(p));
    }
    public boolean spawner(Position p, String type) {
        var storage = scope.server().storage.apply(world(p.world()));
        return storage != null && storage.configureSpawner(ExtensionValues.block(p), type);
    }
}
