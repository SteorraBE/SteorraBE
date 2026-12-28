package com.jaiden.steorra.core.world.generator;

import com.jaiden.steorra.api.world.VanillaBiomeIds;
import com.jaiden.steorra.api.world.WorldSettings;
import com.jaiden.steorra.api.world.chunk.Chunk;
import com.jaiden.steorra.api.world.generator.GenerationContext;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockVanillaBlockData;
import org.junit.jupiter.api.Test;

import java.util.HashSet;

import static com.jaiden.steorra.api.world.VanillaBiomeIds.*;
import static org.junit.jupiter.api.Assertions.*;

class ClimateTest {
    @Test
    void generatesEverySurfaceBiomeWithMatchingChunkPalette() throws Exception {
        var blocks = BedrockVanillaBlockData.load().blockStates();
        var version = OverworldGenerator.Version.CLIMATE;
        var generator = new OverworldGenerator(63, version);
        var settings = WorldSettings.overworld("climate", 0, PLAINS, generator.spawnNear(0, 0, 0));
        var context = new GenerationContext(settings, blocks);
        int air = blocks.stateId(blocks.type("minecraft:air").defaultState());
        var missing = new HashSet<Integer>();
        for (var field : VanillaBiomeIds.class.getFields()) missing.add(field.getInt(null));
        missing.remove(NETHER);
        missing.remove(END);
        missing.remove(LUSH_CAVES);
        missing.remove(DRIPSTONE_CAVES);
        for (int x = -4096; x < 4096 && !missing.isEmpty(); x += 32) {
            for (int z = -4096; z < 4096; z += 32) {
                var column = Landscape.sample(0, x, z, 63, -64, 319, version);
                int biome = column.biome();
                if (!missing.remove(biome)) continue;
                var chunk = Chunk.overworld(x >> 4, z >> 4, air, PLAINS);
                generator.generate(context, chunk);
                assertEquals(biome, chunk.subChunk(column.height() >> 4).biomeId(0, column.height() & 15, 0));
                String material = switch (biome) {
                    case FROZEN_OCEAN, DEEP_FROZEN_OCEAN, FROZEN_RIVER -> "ice";
                    case MUSHROOM_ISLAND -> "mycelium";
                    case MANGROVE_SWAMP -> "mud";
                    case MESA -> "red_sand";
                    case DESERT, BEACH -> "sand";
                    default -> null;
                };
                if (material != null) {
                    int expected = blocks.stateId(blocks.type("minecraft:" + material).defaultState());
                    assertEquals(expected, chunk.blockStateId(0, Math.max(63, column.height()), 0));
                }
            }
        }
        assertTrue(missing.isEmpty(), missing.toString());
    }
}
