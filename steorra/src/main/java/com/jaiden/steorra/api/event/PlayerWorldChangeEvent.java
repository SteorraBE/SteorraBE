package com.jaiden.steorra.api.event;

import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.api.world.World;
import java.util.Objects;

public final class PlayerWorldChangeEvent extends Event {
    private final SteorraPlayer player;
    private final World from;
    private final World to;
    private final boolean netherPortal;
    public boolean netherPortal() { return netherPortal; }

    public PlayerWorldChangeEvent(SteorraPlayer player, World from, World to) {
        this(player, from, to, false);
    }

    public PlayerWorldChangeEvent(SteorraPlayer player, World from, World to, boolean netherPortal) {
        this.netherPortal = netherPortal;
        this.player = Objects.requireNonNull(player, "player");
        this.from = Objects.requireNonNull(from, "from");
        this.to = Objects.requireNonNull(to, "to");
    }

    public SteorraPlayer player() { return player; }
    public World from() { return from; }
    public World to() { return to; }
}
