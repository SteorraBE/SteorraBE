package com.jaiden.steorra.api.event;

import com.jaiden.steorra.core.extension.CustomBlock;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;

public final class CustomBlockEvent extends Event {
    private final CustomBlock block;
    private final World world;
    private final BlockPosition position;
    private final boolean placed;

    public CustomBlockEvent(CustomBlock block, World world, BlockPosition position, boolean placed) {
        this.block = block;
        this.world = world;
        this.position = position;
        this.placed = placed;
    }

    public CustomBlock block() { return block; }
    public World world() { return world; }
    public BlockPosition position() { return position; }
    public boolean placed() { return placed; }
}
