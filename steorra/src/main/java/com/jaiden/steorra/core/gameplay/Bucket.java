package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.api.block.BlockState;

import java.util.Map;

public enum Bucket {
    EMPTY("minecraft:bucket", 363, null),
    WATER("minecraft:water_bucket", 365, "minecraft:water"),
    LAVA("minecraft:lava_bucket", 366, "minecraft:lava");

    private static final Map<Integer, Bucket> ITEMS = Map.of(
            EMPTY.itemId, EMPTY, WATER.itemId, WATER, LAVA.itemId, LAVA);
    private final String item;
    private final int itemId;
    private final String liquid;

    Bucket(String item, int itemId, String liquid) {
        this.item = item;
        this.itemId = itemId;
        this.liquid = liquid;
    }

    public String item() { return item; }
    public int itemId() { return itemId; }
    public String liquid() { return liquid; }

    public static Bucket byItemId(int itemId) { return ITEMS.get(itemId); }

    public static Bucket source(BlockState state) {
        return FluidFlow.isSource(state) ? contents(state) : null;
    }

    public boolean evaporates(int dimensionId) {
        return this == WATER && dimensionId == 1;
    }

    public boolean canPourInto(BlockState state) {
        return this != EMPTY && (state.identifier().equals("minecraft:air")
                || state.identifier().equals("minecraft:fire") || state.identifier().equals("minecraft:soul_fire")
                || (contents(state) == this && !FluidFlow.isSource(state)));
    }

    private static Bucket contents(BlockState state) {
        return switch (state.identifier()) {
            case "minecraft:water", "minecraft:flowing_water" -> WATER;
            case "minecraft:lava", "minecraft:flowing_lava" -> LAVA;
            default -> null;
        };
    }
}
