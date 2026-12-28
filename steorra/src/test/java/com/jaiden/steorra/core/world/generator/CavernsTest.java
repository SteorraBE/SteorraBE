package com.jaiden.steorra.core.world.generator;

import com.jaiden.steorra.api.world.WorldSettings;
import com.jaiden.steorra.api.world.chunk.Chunk;
import com.jaiden.steorra.api.world.generator.GenerationContext;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockVanillaBlockData;
import org.junit.jupiter.api.Test;

import static com.jaiden.steorra.api.world.VanillaBiomeIds.*;
import static org.junit.jupiter.api.Assertions.*;

class CavernsTest {
    @Test
    void caveBiomesStayBelowSurfaceAndDecorateExposedRock() throws Exception {
        var blocks = BedrockVanillaBlockData.load().blockStates();
        var generator = new OverworldGenerator(63, OverworldGenerator.Version.CAVERNS);
        var ctx = new GenerationContext(WorldSettings.overworld("caves", 0, PLAINS, generator.spawnNear(0, 0, 0)), blocks);
        int air = blocks.stateId(blocks.type("minecraft:air").defaultState());
        boolean lush = false, drip = false;
        boolean moss = false, hanging = false, standing = false, entrance = false, ravine = false;
        for (int cz = -12; cz < 7; cz++) {
            var chunk = Chunk.overworld(-12, cz, air, PLAINS);
            generator.generate(ctx, chunk);
            for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                int wx = -192 + x, wz = cz * 16 + z;
                var surface = Landscape.sample(0, wx, wz, 63, -64, 319, OverworldGenerator.Version.CAVERNS);
                int h = surface.height();
                assertEquals(surface.biome(), chunk.subChunk(h >> 4).biomeId(x, h & 15, z));
                assertEquals("minecraft:bedrock", chunk.blockState(x, -64, z, blocks).identifier());
                int depth = Caverns.openingDepth(0, wx, wz, 63, h);
                if (depth > 0) {
                    assertEquals(air, chunk.blockStateId(x, h, z));
                    assertEquals(air, chunk.blockStateId(x, h - 5, z));
                    if (depth >= 32) ravine = true;
                    else entrance = true;
                }
                for (int y = -45; y < h - 8; y++) {
                    int biome = chunk.subChunk(y >> 4).biomeId(x, y & 15, z);
                    lush |= biome == LUSH_CAVES;
                    drip |= biome == DRIPSTONE_CAVES;
                    var state = chunk.blockState(x, y, z, blocks);
                    if (state.identifier().equals("minecraft:moss_block")) {
                        moss = true;
                    } else if (state.identifier().equals("minecraft:pointed_dripstone")) {
                        var orientation = state.get("hanging");
                        if (Boolean.TRUE.equals(orientation)) hanging = true;
                        if (Boolean.FALSE.equals(orientation)) standing = true;
                    }
                }
            }
        }
        assertTrue(lush && moss);
        assertTrue(drip && hanging && standing);
        assertTrue(entrance && ravine);
    }

    @Test
    void aquifersAreSealedAcrossChunkBoundaries() throws Exception {
        var blocks = BedrockVanillaBlockData.load().blockStates();
        var generator = new OverworldGenerator(63, OverworldGenerator.Version.CAVERNS);
        var ctx = new GenerationContext(WorldSettings.overworld("water", 0, PLAINS, generator.spawnNear(0, 0, 0)), blocks);
        int air = blocks.stateId(blocks.type("minecraft:air").defaultState());
        int water = blocks.stateId(blocks.type("minecraft:water").defaultState());
        var chunks = new Chunk[4][4];
        for (int x = 0; x < 4; x++) for (int z = 0; z < 4; z++) {
            chunks[x][z] = Chunk.overworld(x - 13, z + 2, air, PLAINS);
            generator.generate(ctx, chunks[x][z]);
        }
        int checked = 0;
        for (int x = 1; x < 63; x++) for (int z = 1; z < 63; z++) for (int y = -46; y <= 32; y++) {
            if (block(chunks, x, y, z) != water) continue;
            checked++;
            assertNotEquals(air, block(chunks, x, y - 1, z));
            assertNotEquals(air, block(chunks, x - 1, y, z));
            assertNotEquals(air, block(chunks, x + 1, y, z));
            assertNotEquals(air, block(chunks, x, y, z - 1));
            assertNotEquals(air, block(chunks, x, y, z + 1));
        }
        assertTrue(checked > 100);
    }

    private static int block(Chunk[][] chunks, int x, int y, int z) {
        return chunks[x >> 4][z >> 4].blockStateId(x & 15, y, z & 15);
    }
}
