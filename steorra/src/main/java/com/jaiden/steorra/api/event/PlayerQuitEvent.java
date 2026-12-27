package com.jaiden.steorra.api.event;

import com.jaiden.steorra.core.player.SteorraPlayer;

import java.util.Objects;

public final class PlayerQuitEvent extends Event {
    private final SteorraPlayer player;
    private boolean dropInventory;

    private final boolean serverStopping;

    public PlayerQuitEvent(SteorraPlayer player) {
        this(player, false);
    }

    public PlayerQuitEvent(SteorraPlayer player, boolean serverStopping) {
        this.serverStopping = serverStopping;
        this.player = Objects.requireNonNull(player, "player");
    }

    public boolean serverStopping() { return serverStopping; }

    public void dropInventory() { dropInventory = true; }
    public boolean shouldDropInventory() { return dropInventory; }

    public SteorraPlayer player() { return player; }
}
