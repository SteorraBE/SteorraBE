package com.jaiden.steorra.api.event;

import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.block.BlockState;
import java.util.Objects;

public final class FluidFlowEvent extends Event {
    private final World world;
    private final BlockPosition position;
    private final BlockState before;
    private final BlockState after;

    public FluidFlowEvent(World world, BlockPosition position, BlockState before, BlockState after) {
        this.world = Objects.requireNonNull(world, "world");
        this.position = Objects.requireNonNull(position, "position");
        this.before = Objects.requireNonNull(before, "before");
        this.after = Objects.requireNonNull(after, "after");
    }

    public World world() { return world; }
    public BlockPosition position() { return position; }
    public BlockState before() { return before; }
    public BlockState after() { return after; }
}
