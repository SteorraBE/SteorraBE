package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.api.block.BlockState;
import com.jaiden.steorra.api.block.BlockStateRegistry;

public final class WheatFarming {
    public static final String WHEAT = "minecraft:wheat";
    public static final int WHEAT_ITEM_ID = 337;
    public static final String SEEDS = "minecraft:wheat_seeds";
    public static final int SEED_ITEM_ID = 291;
    public static final String FARMLAND = "minecraft:farmland";
    public static final int MATURE = Crop.MATURE;

    private WheatFarming() {}

    public static boolean canPlantOn(BlockState state) {
        String name = state.identifier();
        return name.equals(FARMLAND) || name.equals("minecraft:grass_block") || name.equals("minecraft:dirt");
    }

    public static int age(BlockState state) {
        return state.identifier().equals(WHEAT) && state.properties().get("growth") instanceof Number age
                ? age.intValue() : -1;
    }

    public static BlockState state(BlockStateRegistry registry, int age) {
        return Crop.WHEAT.state(registry, age);
    }
}
