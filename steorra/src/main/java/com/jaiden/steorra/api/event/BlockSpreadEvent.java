package com.jaiden.steorra.api.event;

import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.block.BlockState;
import java.util.Objects;

public final class BlockSpreadEvent extends Event {
    private final World world;
    private final BlockPosition source;
    private final BlockPosition destination;
    private final BlockState newState;

    public BlockSpreadEvent(World world, BlockPosition source, BlockPosition destination, BlockState newState) {
        this.world = Objects.requireNonNull(world, "world");
        this.source = Objects.requireNonNull(source, "source");
        this.destination = Objects.requireNonNull(destination, "destination");
        this.newState = Objects.requireNonNull(newState, "newState");
    }

    public World world() { return world; }
    public BlockPosition source() { return source; }
    public BlockPosition destination() { return destination; }
    public BlockState newState() { return newState; }
}
