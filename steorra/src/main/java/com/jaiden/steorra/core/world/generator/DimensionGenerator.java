package com.jaiden.steorra.core.world.generator;

import com.jaiden.steorra.api.world.chunk.Chunk;
import com.jaiden.steorra.core.gameplay.EndBattle;
import java.nio.file.Path;
import com.jaiden.steorra.api.world.generator.GenerationContext;
import com.jaiden.steorra.api.world.generator.WorldGenerator;

import static com.jaiden.steorra.core.world.generator.OverworldGenerator.coordinateSeed;
import static com.jaiden.steorra.core.world.generator.OverworldGenerator.valueNoise;

public final class DimensionGenerator implements WorldGenerator {
    private final EndBattle battle;

    public DimensionGenerator() { this(null); }

    public DimensionGenerator(Path directory) { battle = new EndBattle(directory); }

    public EndBattle battle() { return battle; }

    @Override
    public boolean saveUnmodifiedChunks() { return false; }

    @Override
    public void generate(GenerationContext context, Chunk chunk) {
        switch (context.settings().dimensionId()) {
            case 1 -> nether(context, chunk);
            case 2 -> end(context, chunk);
            default -> throw new IllegalArgumentException("Expected Nether or End");
        }
    }

    private static int id(GenerationContext context, String name) {
        var states = context.blockStates();
        return states.stateId(states.type("minecraft:" + name).defaultState());
    }

    private static void nether(GenerationContext context, Chunk chunk) {
        int rock = id(context, "netherrack"), bedrock = id(context, "bedrock");
        int lava = id(context, "lava"), quartz = id(context, "quartz_ore");
        int glow = id(context, "glowstone"), gold = id(context, "nether_gold_ore");
        int obsidian = id(context, "obsidian"), portal = context.blockStates().stateId(
                context.blockStates().requireState("minecraft:portal", java.util.Map.of("portal_axis", "x")));
        long seed = context.seed();
        chunk.fillBlockStateId(0, 0, bedrock);
        chunk.fillBlockStateId(127, 127, bedrock);
        for (int i = 0; i < 16; i++) for (int j = 0; j < 16; j++) {
            int x = chunk.x() * 16 + i, z = chunk.z() * 16 + j;
            double distance = Math.hypot(x, z);
            double blend = Math.clamp((distance - 10) / 24, 0, 1);
            int floor = 64 + (int) Math.round(blend * (-21 + 28 * valueNoise(seed, x, z, 54)
                    + 9 * valueNoise(seed + 1, x, z, 14)));
            int ceiling = 100 + (int) (17 * valueNoise(seed + 2, x, z, 42));
            if (distance > 36 && valueNoise(seed + 3, x, z, 18) > 0.78) floor = ceiling;
            for (int y = 1; y < 127; y++) {
                if (y > floor && y < ceiling) {
                    if (y <= 31) chunk.setBlockStateId(i, y, j, lava);
                    continue;
                }
                long roll = coordinateSeed(seed + y, x, z) & 1023;
                int state = y == ceiling && roll < 48 ? glow : roll < 7 ? quartz : roll < 10 ? gold : rock;
                chunk.setBlockStateId(i, y, j, state);
            }
            if (z == 5 && x >= -1 && x <= 2) {
                for (int y = 64; y <= 68; y++)
                    chunk.setBlockStateId(i, y, j, x == -1 || x == 2 || y == 64 || y == 68 ? obsidian : portal);
            }
        }
    }

    private static void end(GenerationContext context, Chunk chunk) {
        int stone = id(context, "end_stone"), obsidian = id(context, "obsidian");
        int portal = id(context, "end_portal"), bedrock = id(context, "bedrock");
        int flower = id(context, "chorus_flower");
        long seed = context.seed();
        for (int i = 0; i < 16; i++) for (int j = 0; j < 16; j++) {
            int x = chunk.x() * 16 + i, z = chunk.z() * 16 + j;
            double distance = Math.hypot(x, z);
            double field = Math.max(1.1 - distance / 85,
                    distance > 128 ? valueNoise(seed, x, z, 76) - 0.32 : -1);
            field += valueNoise(seed + 1, x, z, 18) * 0.13;
            if (field <= 0) continue;
            int top = distance <= 12 ? 64 : 60 + (int) (field * 9 + valueNoise(seed + 3, x, z, 26) * 5);
            int bottom = top - 2 - (int) (field * 36);
            for (int y = bottom; y <= top; y++) chunk.setBlockStateId(i, y, j, stone);
            if (distance > 128 && (coordinateSeed(seed, x, z) & 127) == 0)
                chunk.setBlockStateId(i, top + 1, j, flower);
            if (distance > 30 && distance < 43) {
                double angle = Math.atan2(z, x);
                double tower = Math.rint(angle * 5 / Math.PI);
                if (Math.hypot(x - 36 * Math.cos(tower * Math.PI / 5), z - 36 * Math.sin(tower * Math.PI / 5)) < 3)
                    for (int y = top; y <= 82 + 5 * Math.abs(tower); y++) chunk.setBlockStateId(i, y, j, obsidian);
            }
            int edge = Math.max(Math.abs(x), Math.abs(z - 6));
            if (edge <= 2) chunk.setBlockStateId(i, edge == 2 ? 64 : 65, j, edge == 2 ? bedrock : portal);
        }
    }
}
