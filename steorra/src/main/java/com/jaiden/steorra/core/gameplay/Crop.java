package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.api.block.BlockState;
import com.jaiden.steorra.api.block.BlockStateRegistry;

import java.util.Map;

public enum Crop {
    WHEAT("wheat", "wheat_seeds", "wheat"),
    CARROT("carrots", "carrot", "carrot"),
    POTATO("potatoes", "potato", "potato"),
    BEETROOT("beetroot", "beetroot_seeds", "beetroot");

    public static final int MATURE = 7;
    public static final int GROWTH_TICKS = 45 * 20;
    public static final String BONE_MEAL = "minecraft:bone_meal";
    public final String block;
    public final String seed;
    public final String produce;

    Crop(String block, String seed, String produce) {
        this.block = "minecraft:" + block;
        this.seed = "minecraft:" + seed;
        this.produce = "minecraft:" + produce;
    }

    public static Crop fromSeed(String item) {
        return switch (item) {
            case "minecraft:wheat_seeds" -> WHEAT;
            case "minecraft:carrot" -> CARROT;
            case "minecraft:potato" -> POTATO;
            case "minecraft:beetroot_seeds" -> BEETROOT;
            default -> null;
        };
    }

    public static Crop fromBlock(String block) {
        return switch (block) {
            case "minecraft:wheat" -> WHEAT;
            case "minecraft:carrots" -> CARROT;
            case "minecraft:potatoes" -> POTATO;
            case "minecraft:beetroot" -> BEETROOT;
            default -> null;
        };
    }

    public static int age(BlockState state) {
        return fromBlock(state.identifier()) != null && state.properties().get("growth") instanceof Number age
                ? age.intValue() : -1;
    }

    static int delay(int age) {
        return (age + 1) * GROWTH_TICKS / MATURE - age * GROWTH_TICKS / MATURE;
    }

    public BlockState state(BlockStateRegistry registry, int age) {
        return registry.findState(block, Map.of("growth", age)).orElseThrow();
    }
}
