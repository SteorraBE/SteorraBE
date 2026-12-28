package com.jaiden.steorra.api.event;

import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.gameplay.SplashPotion;
import com.jaiden.steorra.core.player.SteorraPlayer;

import java.util.Objects;

public final class PlayerPvPDamageEvent extends Event {
    private final boolean projectile;
    private final boolean reflected;
    public boolean reflected() { return reflected; }
    private final SplashPotion potion;
    private final SteorraPlayer attacker;
    private final SteorraPlayer victim;
    private final World world;
    private int damage;

    public PlayerPvPDamageEvent(SteorraPlayer attacker, SteorraPlayer victim, World world, int damage) {
        this(attacker, victim, world, damage, false);
    }

    public boolean projectile() { return projectile; }

    public PlayerPvPDamageEvent(SteorraPlayer attacker, SteorraPlayer victim, World world, int damage, boolean projectile) {
        this(attacker, victim, world, damage, projectile, null);
    }

    public PlayerPvPDamageEvent(SteorraPlayer attacker, SteorraPlayer victim, World world, int damage,
                                boolean projectile, SplashPotion potion) {
        this(attacker, victim, world, damage, projectile, potion, false);
    }

    public PlayerPvPDamageEvent(SteorraPlayer attacker, SteorraPlayer victim, World world, int damage,
                                boolean projectile, SplashPotion potion, boolean reflected) {
        this.reflected = reflected;
        this.potion = potion;
        this.projectile = projectile;
        this.attacker = Objects.requireNonNull(attacker, "attacker");
        this.victim = Objects.requireNonNull(victim, "victim");
        this.world = Objects.requireNonNull(world, "world");
        setDamage(damage);
    }

    public SteorraPlayer attacker() { return attacker; }
    public SteorraPlayer victim() { return victim; }
    public World world() { return world; }

    public SplashPotion potion() { return potion; }
    public int damage() { return damage; }

    public void setDamage(int damage) {
        if (damage < 0) throw new IllegalArgumentException("damage must be non-negative");
        this.damage = damage;
    }
}
