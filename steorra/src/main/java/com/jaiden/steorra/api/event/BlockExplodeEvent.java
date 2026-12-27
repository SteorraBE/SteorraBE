package com.jaiden.steorra.api.event;

import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.BlockPosition;
import java.util.List;
import java.util.Objects;

public final class BlockExplodeEvent extends Event {
    private final World world;
    private final BlockPosition origin;
    private final List<BlockPosition> affected;

    public BlockExplodeEvent(World world, BlockPosition origin, List<BlockPosition> affected) {
        this.world = Objects.requireNonNull(world, "world");
        this.origin = Objects.requireNonNull(origin, "origin");
        this.affected = List.copyOf(Objects.requireNonNull(affected, "affected"));
    }

    public World world() { return world; }
    public BlockPosition origin() { return origin; }
    public List<BlockPosition> affected() { return affected; }
}
