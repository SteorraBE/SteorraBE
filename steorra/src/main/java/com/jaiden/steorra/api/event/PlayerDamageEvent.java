package com.jaiden.steorra.api.event;

import com.jaiden.steorra.core.player.SteorraPlayer;
import java.util.Objects;

public final class PlayerDamageEvent extends Event {
    private final SteorraPlayer player;
    private int damage;
    private final String cause;

    public PlayerDamageEvent(SteorraPlayer player, int damage, String cause) {
        this.player = Objects.requireNonNull(player, "player");
        setDamage(damage);
        this.cause = Objects.requireNonNull(cause, "cause");
    }

    public SteorraPlayer player() { return player; }
    public int damage() { return damage; }
    public String cause() { return cause; }

    public void setDamage(int damage) {
        if (damage < 0) throw new IllegalArgumentException("damage must be non-negative");
        this.damage = damage;
    }
}
