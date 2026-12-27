package com.jaiden.steorra.api.event;

import com.jaiden.steorra.core.player.SteorraPlayer;
import java.util.Objects;

public final class PlayerHealEvent extends Event {
    private final SteorraPlayer player;
    private final int amount;
    private final String cause;

    public PlayerHealEvent(SteorraPlayer player, int amount, String cause) {
        this.player = Objects.requireNonNull(player, "player");
        this.amount = amount;
        this.cause = Objects.requireNonNull(cause, "cause");
    }

    public SteorraPlayer player() { return player; }
    public int amount() { return amount; }
    public String cause() { return cause; }
}
