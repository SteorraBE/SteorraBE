package com.jaiden.steorra.api.event;

import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.BlockPosition;
import java.util.Objects;

public final class InventoryCloseEvent extends Event {
    private final SteorraPlayer player;
    private final World world;
    private final BlockPosition position;
    private final String kind;

    public InventoryCloseEvent(SteorraPlayer player, World world, BlockPosition position, String kind) {
        this.player = Objects.requireNonNull(player, "player");
        this.world = Objects.requireNonNull(world, "world");
        this.position = Objects.requireNonNull(position, "position");
        this.kind = Objects.requireNonNull(kind, "kind");
    }

    public SteorraPlayer player() { return player; }
    public World world() { return world; }
    public BlockPosition position() { return position; }
    public String kind() { return kind; }
}
