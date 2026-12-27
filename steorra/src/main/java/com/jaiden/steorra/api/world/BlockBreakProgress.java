package com.jaiden.steorra.api.world;

import java.util.Objects;

public record BlockBreakProgress(
        World world,
        BlockPosition position,
        Phase phase,
        int ticksToBreak
) {
    public BlockBreakProgress {
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(position, "position");
        Objects.requireNonNull(phase, "phase");
        if (ticksToBreak < 0) {
            throw new IllegalArgumentException("ticksToBreak cannot be negative");
        }
        if (phase != Phase.STOP && ticksToBreak == 0) {
            throw new IllegalArgumentException("Active block-break progress requires a positive duration");
        }
    }

    public enum Phase {
        START,
        SPEED,
        STOP
    }
}
