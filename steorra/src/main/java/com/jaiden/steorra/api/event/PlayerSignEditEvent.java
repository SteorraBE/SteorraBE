package com.jaiden.steorra.api.event;

import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.player.SteorraPlayer;

public final class PlayerSignEditEvent extends Event {
    private final SteorraPlayer player;
    private final World world;
    private final BlockPosition position;
    private final String before;
    private final String after;

    public PlayerSignEditEvent(SteorraPlayer player, World world, BlockPosition position, String before, String after) {
        this.player = player;
        this.world = world;
        this.position = position;
        this.before = before;
        this.after = after;
    }

    public SteorraPlayer player() { return player; }
    public World world() { return world; }
    public BlockPosition position() { return position; }
    public String before() { return before; }
    public String after() { return after; }
}
