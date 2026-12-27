package com.jaiden.steorra.api.event;

import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.block.BlockState;
import java.util.Objects;

public final class BlockBurnEvent extends Event {
    private final World world;
    private final BlockPosition position;
    private final BlockState previousState;

    public BlockBurnEvent(World world, BlockPosition position, BlockState previousState) {
        this.world = Objects.requireNonNull(world, "world");
        this.position = Objects.requireNonNull(position, "position");
        this.previousState = Objects.requireNonNull(previousState, "previousState");
    }

    public World world() { return world; }
    public BlockPosition position() { return position; }
    public BlockState previousState() { return previousState; }
}
