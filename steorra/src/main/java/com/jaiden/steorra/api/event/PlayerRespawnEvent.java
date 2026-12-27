package com.jaiden.steorra.api.event;

import com.jaiden.steorra.core.player.SteorraPlayer;
import java.util.Objects;

public final class PlayerRespawnEvent extends Event {
    private final SteorraPlayer player;
    private final PlayerLocation location;

    public PlayerRespawnEvent(SteorraPlayer player, PlayerLocation location) {
        this.player = Objects.requireNonNull(player, "player");
        this.location = Objects.requireNonNull(location, "location");
    }

    public SteorraPlayer player() { return player; }
    public PlayerLocation location() { return location; }
}
