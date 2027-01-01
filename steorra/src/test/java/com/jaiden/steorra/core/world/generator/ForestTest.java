package com.jaiden.steorra.core.world.generator;

import com.jaiden.steorra.api.world.WorldSettings;
import com.jaiden.steorra.api.world.chunk.Chunk;
import com.jaiden.steorra.api.world.generator.GenerationContext;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockVanillaBlockData;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ForestTest {
    @Test void allFormsGrowAcrossNegativeChunkCorners() throws Exception {
        var blocks = BedrockVanillaBlockData.load().blockStates();
        int air = blocks.stateId(blocks.type("minecraft:air").defaultState());
        var materials = new HashSet<String>();
        for (var form : Forest.Form.values()) {
            int quadrants = 0, horizontal = 0, trunk = 0, tallest = 0;
            for (int cx = -1; cx <= 0; cx++) for (int cz = -1; cz <= 0; cz++) {
                Chunk chunk = Chunk.overworld(cx, cz, air, 1);
                new Forest(chunk, blocks, 45, 63, null, OverworldGenerator.Version.FORESTS).grow(form, -1, 80, -1);
                int leaves = 0;
                for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                    for (int y = 74; y < 115; y++) {
                        if (chunk.blockStateId(x, y, z) == air) continue;
                        assertTrue(Math.abs(cx * 16 + x + 1) <= Forest.REACH);
                        assertTrue(Math.abs(cz * 16 + z + 1) <= Forest.REACH);
                        var state = chunk.blockState(x, y, z, blocks);
                        String name = state.identifier().substring("minecraft:".length());
                        materials.add(name);
                        if (name.contains("leaves")) leaves++;
                        if (name.endsWith("_log")) {
                            assertEquals(form.wood() + "_log", name);
                            if (!state.get("pillar_axis").equals("y")) horizontal++;
                            else if (y == 81) trunk++;
                        }
                        tallest = Math.max(tallest, y - 80);
                    }
                }
                if (leaves > 0) quadrants++;
            }
            assertEquals(4, quadrants, form.toString());
            if (form.wide()) assertEquals(4, trunk, form.toString());
            if (form.name().startsWith("GIANT")) assertTrue(tallest >= 14);
            switch (form) {
                case LARGE_OAK, ACACIA, DARK_OAK, CHERRY, GIANT_JUNGLE, PALE_OAK, MANGROVE, AZALEA ->
                        assertTrue(horizontal > 0, form.toString());
                default -> { }
            }
        }
        // Hanging propagules are probabilistic. Sample several mangrove crowns.
        for (int seed = 0; seed < 16; seed++) {
            Chunk chunk = Chunk.overworld(0, 0, air, 1);
            new Forest(chunk, blocks, seed, 63, null, OverworldGenerator.Version.FORESTS).grow(Forest.Form.MANGROVE, 8, 80, 8);
            for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = 81; y < 96; y++) {
                var state = chunk.blockState(x, y, z, blocks);
                if (!state.identifier().equals("minecraft:mangrove_propagule")) continue;
                assertEquals(true, state.get("hanging"));
                assertEquals("minecraft:mangrove_leaves", chunk.blockState(x, y + 1, z, blocks).identifier());
                materials.add("mangrove_propagule");
            }
        }
        assertTrue(materials.containsAll(Set.of("vine", "pale_hanging_moss", "mangrove_roots",
                "mangrove_propagule", "azalea_leaves_flowered")), materials.toString());
    }

    @Test void newProfilePreservesSeed45TerrainAndChangesTheForest() throws Exception {
        var blocks = BedrockVanillaBlockData.load().blockStates();
        int air = blocks.stateId(blocks.type("minecraft:air").defaultState());
        var old = OverworldGenerator.Version.RIDGES;
        var current = OverworldGenerator.Version.FORESTS;
        var generator = new OverworldGenerator(63, current);
        var spawn = generator.spawnNear(45, 0, 0);
        var context = new GenerationContext(WorldSettings.overworld("forest", 45, 1, spawn), blocks);
        boolean different = false;
        for (int cx = -5; cx <= 5; cx++) for (int cz = -5; cz <= 5; cz++) {
            int x = cx * 16, z = cz * 16;
            var before = Landscape.sample(45, x, z, 63, -64, 319, old);
            assertEquals(before, Landscape.sample(45, x, z, 63, -64, 319, current));
            if (different) continue;
            var a = Chunk.overworld(cx, cz, air, 1);
            var b = Chunk.overworld(cx, cz, air, 1);
            new OverworldGenerator(63, old).generate(context, a);
            generator.generate(context, b);
            for (int i = 0; i < 16; i++) for (int j = 0; j < 16; j++) for (int y = 64; y < 175; y++) {
                if (a.blockStateId(i, y, j) != b.blockStateId(i, y, j)
                        && b.blockState(i, y, j, blocks).identifier().endsWith("_log")) different = true;
            }
        }
        assertTrue(different);
    }
}
