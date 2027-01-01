package com.jaiden.steorra.core.world;

import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.WorldService.Definition;
import com.jaiden.steorra.api.world.WorldSettings;
import com.jaiden.steorra.api.world.chunk.Chunk;
import com.jaiden.steorra.api.world.generator.GenerationContext;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockVanillaBlockData;
import com.jaiden.steorra.core.world.generator.OverworldGenerator;
import com.jaiden.steorra.core.world.generator.OverworldGenerator.Version;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class LandscapeTest {
    @Test
    void preservesWorldVersions(@TempDir Path root) throws Exception {
        for (Version v : new Version[]{Version.FRONTIER, Version.LANDSCAPE, Version.DENSITY, Version.CLIMATE, Version.CAVERNS, Version.DECORATED, Version.STRUCTURES, Version.RIDGES, Version.FORESTS, Version.CONTINENTS}) {
            Path dir = root.resolve(v.name());
            var preset = new ManagedTerrain("overworld", 63, 42L, v);
            ManagedTerrain.loadOrCreate(dir, preset);
            assertEquals(preset, ManagedTerrain.loadOrCreate(dir, new ManagedTerrain("flat", 64)).orElseThrow());
        }
        var catalog = new PluginWorldCatalog(root.resolve("plugins"));
        var spawn = new BlockPosition(0, 80, 0);
        var settings = PluginWorldCatalog.settings("Forest", 42L, spawn);
        var def = new Definition(settings.id(), "Forest", 42L, "OVERWORLD", spawn);
        catalog.add("MultiWorld", def);
        assertEquals(Version.CONTINENTS, new PluginWorldCatalog(root.resolve("plugins")).find("Forest").terrain());
        var file = catalog.directory(def.id()).resolve("plugin-world.properties");
        Files.write(file, Files.readAllLines(file).stream().filter(s -> !s.startsWith("overworldVersion=")).toList());
        assertEquals(Version.FRONTIER, new PluginWorldCatalog(root.resolve("plugins")).find("Forest").terrain());
    }

    @Test
    void archCrossesNegativeChunkBoundariesInEitherOrder() throws Exception {
        var blocks = BedrockVanillaBlockData.load().blockStates();
        int air = blocks.stateId(blocks.type("minecraft:air").defaultState());
        var generator = new OverworldGenerator(63, Version.DENSITY);
        var settings = WorldSettings.overworld("arch", 0, 1, generator.spawnNear(0, 0, 0));
        var context = new GenerationContext(settings, blocks);
        int z = -1489;
        for (int direction : new int[]{1, -1}) {
            Chunk[] chunks = new Chunk[4];
            for (int i = 0; i < chunks.length; i++) {
                int index = direction == 1 ? i : chunks.length - 1 - i;
                var chunk = Chunk.overworld(index - 5, z >> 4, air, 1);
                generator.generate(context, chunk);
                chunks[index] = chunk;
            }
            for (int x = -75; x <= -32; x++) {
                var chunk = chunks[(x >> 4) + 5];
                assertNotEquals(air, chunk.blockStateId(x & 15, 153, z & 15));
                assertEquals(x > -75 && x < -32, chunk.blockStateId(x & 15, 146, z & 15) == air);
            }
        }
    }

    @Test
    void drySpawnAndRepeatableAdjacentChunks() throws Exception {
        var blocks = BedrockVanillaBlockData.load().blockStates();
        int air = blocks.stateId(blocks.type("minecraft:air").defaultState());
        int water = blocks.stateId(blocks.type("minecraft:water").defaultState());
        for (var version : new Version[]{Version.LANDSCAPE, Version.DENSITY, Version.CLIMATE, Version.CAVERNS, Version.DECORATED, Version.STRUCTURES, Version.RIDGES, Version.FORESTS, Version.CONTINENTS}) {
            var generator = new OverworldGenerator(63, version);
            for (long seed : new long[]{0, 1, 42, 12345}) {
                var spawn = generator.spawnNear(seed, 0, 0);
                var context = new GenerationContext(WorldSettings.overworld("terrain", seed, 1, spawn), blocks);
                var first = Chunk.overworld(spawn.x() >> 4, spawn.z() >> 4, air, 1);
                generator.generate(context, first);
                int x = spawn.x() & 15, z = spawn.z() & 15;
                assertTrue(spawn.y() > 64);
                int floor = first.blockStateId(x, spawn.y() - 1, z);
                assertNotEquals(air, floor);
                assertNotEquals(water, floor);
                assertEquals(air, first.blockStateId(x, spawn.y() + 1, z));
                generator.generate(context, Chunk.overworld(first.x() - 1, first.z(), air, 1));
                var repeat = Chunk.overworld(first.x(), first.z(), air, 1);
                generator.generate(context, repeat);
                for (int i = 0; i < 16; i++) for (int j = 0; j < 16; j++) {
                    assertEquals(first.subChunkByIndex(0).biomeId(i, 0, j), repeat.subChunkByIndex(0).biomeId(i, 0, j));
                    for (int y = first.minY(); y <= first.maxY(); y++) {
                        assertEquals(first.blockStateId(i, y, j), repeat.blockStateId(i, y, j));
                    }
                }
            }
        }
    }
}
