package com.jaiden.steorra.api.event;

import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.BlockPosition;
import java.util.Objects;

public final class EntityExplodeEvent extends Event {
    private final World world;
    private final long runtimeId;
    private final BlockPosition position;

    public EntityExplodeEvent(World world, long runtimeId, BlockPosition position) {
        this.world = Objects.requireNonNull(world, "world");
        this.runtimeId = runtimeId;
        this.position = Objects.requireNonNull(position, "position");
    }

    public World world() { return world; }
    public long runtimeId() { return runtimeId; }
    public BlockPosition position() { return position; }
}
