package com.jaiden.steorra.api.event;

import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.block.BlockState;
import java.util.Objects;

public final class BlockBreakCompleteEvent extends Event {
    private final SteorraPlayer player;
    private final World world;
    private final BlockPosition position;
    private final BlockState before;

    public BlockBreakCompleteEvent(SteorraPlayer player, World world, BlockPosition position, BlockState before) {
        this.player = Objects.requireNonNull(player, "player");
        this.world = Objects.requireNonNull(world, "world");
        this.position = Objects.requireNonNull(position, "position");
        this.before = Objects.requireNonNull(before, "before");
    }

    public SteorraPlayer player() { return player; }
    public World world() { return world; }
    public BlockPosition position() { return position; }
    public BlockState before() { return before; }
}
