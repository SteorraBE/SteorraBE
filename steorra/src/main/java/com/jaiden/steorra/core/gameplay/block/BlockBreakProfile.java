package com.jaiden.steorra.core.gameplay.block;

import java.util.Objects;

public record BlockBreakProfile(
        float hardness,
        MiningTool.ToolType preferredTool,
        int minimumTier,
        boolean harvestableByHand
) {
    public static final double COMPLETE_PROGRESS = 1.0D - 1.0E-7D;
    public static final BlockBreakProfile UNBREAKABLE = new BlockBreakProfile(
            -1.0F, MiningTool.ToolType.HAND, Integer.MAX_VALUE, false);

    public BlockBreakProfile {
        Objects.requireNonNull(preferredTool, "preferredTool");
        if (!Float.isFinite(hardness)) throw new IllegalArgumentException("hardness must be finite");
        if (minimumTier < 0) throw new IllegalArgumentException("minimumTier cannot be negative");
    }

    public boolean breakable() {
        return hardness >= 0.0F;
    }

    public double progressPerTick(MiningTool tool) {
        Objects.requireNonNull(tool, "tool");
        if (!breakable()) return 0.0D;
        if (hardness == 0.0F) return 1.0D;

        boolean effectiveTool = preferredTool != MiningTool.ToolType.HAND && tool.type() == preferredTool;
        float destroySpeed = effectiveTool ? tool.destroySpeed() : 1.0F;
        return destroySpeed / hardness / (canHarvest(tool) ? 30.0D : 100.0D);
    }

    public boolean canHarvest(MiningTool tool) {
        return breakable() && (harvestableByHand
                || preferredTool != MiningTool.ToolType.HAND
                && tool.type() == preferredTool && tool.tier() >= minimumTier);
    }

    public int ticksToBreak(MiningTool tool) {
        double progressPerTick = progressPerTick(tool);
        if (!(progressPerTick > 0.0D)) return Integer.MAX_VALUE;
        return Math.max(1, (int) Math.ceil(COMPLETE_PROGRESS / progressPerTick));
    }
}
