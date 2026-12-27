package com.jaiden.steorra.core.gameplay.block;

import java.util.Objects;

public record MiningTool(ToolType type, int tier, float destroySpeed) {
    public static final MiningTool HAND = new MiningTool(ToolType.HAND, 0, 1.0F);
    public static final MiningTool WOODEN_PICKAXE = new MiningTool(ToolType.PICKAXE, 1, 2.0F);
    public static final MiningTool STONE_PICKAXE = new MiningTool(ToolType.PICKAXE, 2, 4.0F);
    public static final MiningTool IRON_PICKAXE = new MiningTool(ToolType.PICKAXE, 3, 6.0F);
    public static final MiningTool DIAMOND_PICKAXE = new MiningTool(ToolType.PICKAXE, 4, 8.0F);
    public static final MiningTool NETHERITE_PICKAXE = new MiningTool(ToolType.PICKAXE, 5, 9.0F);
    public static final MiningTool GOLDEN_PICKAXE = new MiningTool(ToolType.PICKAXE, 1, 12.0F);

    public MiningTool {
        Objects.requireNonNull(type, "type");
        if (tier < 0) throw new IllegalArgumentException("tier cannot be negative");
        if (!Float.isFinite(destroySpeed) || destroySpeed <= 0.0F) {
            throw new IllegalArgumentException("destroySpeed must be finite and positive");
        }
    }

    public enum ToolType {
        HAND,
        PICKAXE,
        AXE,
        SHOVEL,
        HOE,
        SHEARS,
        SWORD
    }
}
