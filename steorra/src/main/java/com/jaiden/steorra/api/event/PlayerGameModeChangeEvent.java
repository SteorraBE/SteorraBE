package com.jaiden.steorra.api.event;

import com.jaiden.steorra.core.player.SteorraPlayer;

public final class PlayerGameModeChangeEvent extends Event {
    private final SteorraPlayer player;
    private final int before;
    private final int after;

    public PlayerGameModeChangeEvent(SteorraPlayer player, int before, int after) {
        this.player = player;
        this.before = before;
        this.after = after;
    }

    public SteorraPlayer player() { return player; }
    public int before() { return before; }
    public int after() { return after; }
}
