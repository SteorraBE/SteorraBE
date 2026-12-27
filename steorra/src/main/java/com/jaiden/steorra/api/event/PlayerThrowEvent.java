package com.jaiden.steorra.api.event;

import com.jaiden.steorra.core.player.SteorraPlayer;

public final class PlayerThrowEvent extends Event {
    private final SteorraPlayer player;
    private final int itemId;
    private final boolean launched;

    public PlayerThrowEvent(SteorraPlayer player, int itemId, boolean launched) {
        this.player = player;
        this.itemId = itemId;
        this.launched = launched;
    }

    public SteorraPlayer player() { return player; }
    public int itemId() { return itemId; }
    public boolean launched() { return launched; }
}
