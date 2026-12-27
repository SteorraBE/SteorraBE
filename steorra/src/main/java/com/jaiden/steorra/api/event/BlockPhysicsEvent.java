package com.jaiden.steorra.api.event;

import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.block.BlockState;
import java.util.Objects;

public final class BlockPhysicsEvent extends Event {
    private final World world;
    private final BlockPosition position;
    private final BlockPosition destination;
    private final BlockState state;

    public BlockPhysicsEvent(World world, BlockPosition position, BlockPosition destination, BlockState state) {
        this.world = Objects.requireNonNull(world, "world");
        this.position = Objects.requireNonNull(position, "position");
        this.destination = Objects.requireNonNull(destination, "destination");
        this.state = Objects.requireNonNull(state, "state");
    }

    public World world() { return world; }
    public BlockPosition position() { return position; }
    public BlockPosition destination() { return destination; }
    public BlockState state() { return state; }
}
