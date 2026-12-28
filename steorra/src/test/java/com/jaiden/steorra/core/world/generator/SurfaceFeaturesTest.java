package com.jaiden.steorra.core.world.generator;

import com.jaiden.steorra.api.world.VanillaBiomeIds;
import com.jaiden.steorra.api.world.WorldSettings;
import com.jaiden.steorra.api.world.chunk.Chunk;
import com.jaiden.steorra.api.world.generator.GenerationContext;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockVanillaBlockData;
import org.junit.jupiter.api.Test;

import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;

class SurfaceFeaturesTest {
    @Test
    void pondsAndFallenTreesSurviveReverseChunkOrder() throws Exception {
        var blocks = BedrockVanillaBlockData.load().blockStates();
        var generator = new OverworldGenerator(63, OverworldGenerator.Version.DECORATED);
        var settings = WorldSettings.overworld("decoration", 0, VanillaBiomeIds.PLAINS, generator.spawnNear(0, 0, 0));
        var context = new GenerationContext(settings, blocks);
        int air = blocks.stateId(blocks.type("minecraft:air").defaultState());
        int water = blocks.stateId(blocks.type("minecraft:water").defaultState());
        Chunk[][] region = new Chunk[5][4];
        for (int i = 0; i < 40; i++) {
            int index = i < 20 ? i : 39 - i;
            int x = index / 4, z = index % 4;
            var chunk = Chunk.overworld(x - 5, z - 2, air, VanillaBiomeIds.PLAINS);
            generator.generate(context, chunk);
            if (i < 20) region[x][z] = chunk;
            else {
                for (int dx = 0; dx < 16; dx++) for (int dz = 0; dz < 16; dz++) {
                    for (int y = 64; y < 125; y++) {
                        assertEquals(region[x][z].blockStateId(dx, y, dz), chunk.blockStateId(dx, y, dz));
                    }
                }
            }
        }
        boolean pondAcrossEdge = false, logAcrossEdge = false;
        for (int x = 1; x < 79; x++) for (int z = 1; z < 63; z++) for (int y = 64; y < 110; y++) {
            int current = block(region, x, y, z);
            if (current == air) continue;
            if (current == water) {
                assertNotEquals(air, block(region, x, y - 1, z));
                assertNotEquals(air, block(region, x - 1, y, z));
                assertNotEquals(air, block(region, x + 1, y, z));
                assertNotEquals(air, block(region, x, y, z - 1));
                assertNotEquals(air, block(region, x, y, z + 1));
                if (x % 16 == 0 && block(region, x - 1, y, z) == water) pondAcrossEdge = true;
            }
            var state = region[x >> 4][z >> 4].blockState(x & 15, y, z & 15, blocks);
            if (state.identifier().endsWith("_log") && !"y".equals(state.get("pillar_axis"))) {
                assertNotEquals(air, block(region, x, y - 1, z));
                if (z % 16 == 0 && block(region, x, y, z - 1) == current) logAcrossEdge = true;
            }
        }
        assertTrue(pondAcrossEdge, "Expected a pond crossing a chunk edge");
        assertTrue(logAcrossEdge, "Expected a horizontal log crossing a chunk edge");
    }

    private static int block(Chunk[][] chunks, int x, int y, int z) {
        return chunks[x >> 4][z >> 4].blockStateId(x & 15, y, z & 15);
    }

    @Test
    void snowAccumulatesAtDifferentDepthsOnSupportedSurfaces() throws Exception {
        var blocks = BedrockVanillaBlockData.load().blockStates();
        var generator = new OverworldGenerator(63, OverworldGenerator.Version.DECORATED);
        var settings = WorldSettings.overworld("snow", 0, VanillaBiomeIds.PLAINS, generator.spawnNear(0, 0, 0));
        var context = new GenerationContext(settings, blocks);
        int air = blocks.stateId(blocks.type("minecraft:air").defaultState());
        var depths = new HashSet<Integer>();
        for (int cx = -8; cx < 0; cx++) for (int cz = -94; cz <= -91; cz++) {
            var chunk = Chunk.overworld(cx, cz, air, VanillaBiomeIds.PLAINS);
            generator.generate(context, chunk);
            for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                for (int y = 64; y <= 220; y++) {
                    var state = chunk.blockState(x, y, z, blocks);
                    if (!state.identifier().equals("minecraft:snow_layer")) continue;
                    assertNotEquals(air, chunk.blockStateId(x, y - 1, z));
                    depths.add(((Number) state.get("height")).intValue());
                }
            }
        }
        assertEquals(4, depths.size());
    }
}
