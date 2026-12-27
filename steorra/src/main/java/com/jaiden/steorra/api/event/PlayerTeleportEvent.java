package com.jaiden.steorra.api.event;

import com.jaiden.steorra.core.player.SteorraPlayer;
import java.util.Objects;

public final class PlayerTeleportEvent extends Event {
    private final SteorraPlayer player;
    private final PlayerLocation from;
    private final PlayerLocation to;

    public PlayerTeleportEvent(SteorraPlayer player, PlayerLocation from, PlayerLocation to) {
        this.player = Objects.requireNonNull(player, "player");
        this.from = Objects.requireNonNull(from, "from");
        this.to = Objects.requireNonNull(to, "to");
    }

    public SteorraPlayer player() { return player; }
    public PlayerLocation from() { return from; }
    public PlayerLocation to() { return to; }
}
