package com.jaiden.steorra.api.event;

import com.jaiden.steorra.core.player.SteorraPlayer;

public final class PlayerPvPHitEvent extends Event {
    private final boolean projectile;
    private final SteorraPlayer attacker;
    private final SteorraPlayer victim;

    public PlayerPvPHitEvent(SteorraPlayer attacker, SteorraPlayer victim) {
        this(attacker, victim, false);
    }

    public boolean projectile() { return projectile; }

    public PlayerPvPHitEvent(SteorraPlayer attacker, SteorraPlayer victim, boolean projectile) {
        this.projectile = projectile;
        this.attacker = attacker;
        this.victim = victim;
    }

    public SteorraPlayer attacker() { return attacker; }
    public SteorraPlayer victim() { return victim; }
}
