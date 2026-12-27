package com.jaiden.steorra.api.event;

import com.jaiden.steorra.core.player.SteorraPlayer;

import java.util.Objects;

public final class PlayerJoinEvent extends Event {
    private final SteorraPlayer player;

    public PlayerJoinEvent(SteorraPlayer player) {
        this.player = Objects.requireNonNull(player, "player");
    }

    public SteorraPlayer player() { return player; }
}
