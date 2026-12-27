package com.jaiden.steorra.core.world;

import com.jaiden.steorra.api.block.BlockStateRegistry;
import com.jaiden.steorra.api.world.*;
import com.jaiden.steorra.core.world.generator.DimensionGenerator;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.Map;

public final class WorldEngine {
    private final WorldRules rules;
    private final World.Weather weather;
    private final boolean nether, end;
    private final int radius;

    public WorldEngine(Map<?, ?> config) {
        rules = new WorldRules(number(config, "border-radius", 30_000_000),
                flag(config, "daylight-cycle", true), flag(config, "weather-cycle", true),
                flag(config, "fire-tick", true), flag(config, "fall-damage", true),
                flag(config, "natural-regeneration", true));
        weather = World.Weather.valueOf(String.valueOf(config.containsKey("weather") ?
                config.get("weather") : "clear").toUpperCase(Locale.ROOT));
        nether = flag(config, "nether", false);
        end = flag(config, "end", false);
        radius = number(config, "pregenerate-radius", 256);
    }

    private static int number(Map<?, ?> config, String key, int max) {
        if (!config.containsKey(key)) return 0;
        if (config.get(key) instanceof Integer value && value >= 0 && value <= max) return value;
        throw new IllegalArgumentException("Invalid world." + key);
    }

    private static boolean flag(Map<?, ?> config, String key, boolean fallback) {
        if (!config.containsKey(key)) return fallback;
        if (config.get(key) instanceof Boolean value) return value;
        throw new IllegalArgumentException("Expected boolean world." + key);
    }

    public void initialize(WorldManager manager, boolean persistent, boolean canonical) {
        initialize(manager, persistent, canonical, new LegacyBlockIds(manager.defaultWorld().blockStates()));
    }

    public void initialize(WorldManager manager, boolean persistent, boolean canonical, LegacyBlockIds legacyIds) {
        World primary = manager.defaultWorld();
        primary.setRules(rules);
        primary.setWeather(weather, 12000);
        if ((nether || end) && !canonical) throw new IllegalStateException("Dimensions require a canonical palette");
        if (radius > 0 && !persistent) throw new IllegalArgumentException("Pregeneration requires persistent worlds");
        if (nether) register(manager, primary, 1, persistent, legacyIds);
        if (end) register(manager, primary, 2, persistent, legacyIds);
        if (nether || end) {
            if (rules.borderRadius() > 0 && rules.borderRadius() < 10)
                throw new IllegalArgumentException("Dimension return portals require a border radius of at least 10");
            for (World world : manager.worlds()) world.addBlockChangeListener(Portals::onChange);
        }
    }

    private void register(WorldManager manager, World primary, int dimension, boolean persistent, LegacyBlockIds legacyIds) {
        String name = primary.name() + (dimension == 1 ? "_nether" : "_end");
        if (name.length() > 64) throw new IllegalArgumentException("Dimension name exceeds 64 characters");
        long seed = primary.seed() ^ (dimension == 1 ? 0x4e6574686572L : 0x456e64L);
        var spawn = new BlockPosition(0, 65, 0);
        var id = WorldSettings.overworld(name, seed, 1, spawn).id();
        var settings = new WorldSettings(id, name, seed, dimension, 0, dimension == 1 ? 128 : 256,
                dimension == 1 ? 8 : 9, spawn);
        Path directory = Path.of("worlds", name);
        if (persistent) ensureProfile(directory, dimension, seed);
        BlockStateRegistry states = primary.blockStates();
        var provider = persistent ? new DiskWorldProvider(directory, states,
                legacyIds) : new MemoryWorldProvider();
        World world = new World(settings, states, provider, new DimensionGenerator(persistent && dimension == 2 ? directory : null));
        world.setRules(rules);
        manager.register(world);
    }

    private static void ensureProfile(Path directory, int dimension, long seed) {
        Path profile = directory.resolve("dimension-profile.txt");
        String expected = "steorra-dimension-1\n" + dimension + "\n" + seed + "\n";
        try {
            if (Files.notExists(directory)) {
                Files.createDirectories(directory);
                Files.writeString(profile, expected, StandardOpenOption.CREATE_NEW);
            } else if (!Files.isRegularFile(profile) || !Files.readString(profile).equals(expected)) {
                throw new IllegalArgumentException("Incompatible dimension directory " + directory);
            }
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    public int pregenerate(World world) {
        if (radius == 0) return 0;
        int cx = world.spawn().x() >> 4, cz = world.spawn().z() >> 4;
        int count = 0;
        int border = world.rules().borderRadius();
        for (int z = cz - radius; z <= cz + radius; z++) {
            for (int x = cx - radius; x <= cx + radius; x++) {
                if (border > 0 && (x * 16 >= border || x * 16 + 15 < -border
                        || z * 16 >= border || z * 16 + 15 < -border)) continue;
                if (world.provider().hasChunk(x, z) || world.loadedChunk(x, z).isPresent()) continue;
                world.chunk(x, z);
                if (!world.generator().saveUnmodifiedChunks()) world.saveChunk(x, z);
                world.unloadChunk(x, z, false);
                if (++count % 32 == 0) world.provider().flush();
            }
        }
        world.provider().flush();
        return count;
    }
}
