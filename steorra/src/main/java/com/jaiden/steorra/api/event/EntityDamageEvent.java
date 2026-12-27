package com.jaiden.steorra.api.event;

import com.jaiden.steorra.api.world.World;
import java.util.Objects;

public final class EntityDamageEvent extends Event {
    private final World world;
    private final long runtimeId;
    private final String entityType;
    private final int damage;

    public EntityDamageEvent(World world, long runtimeId, String entityType, int damage) {
        this.world = Objects.requireNonNull(world, "world");
        this.runtimeId = runtimeId;
        this.entityType = Objects.requireNonNull(entityType, "entityType");
        this.damage = damage;
    }

    public World world() { return world; }
    public long runtimeId() { return runtimeId; }
    public String entityType() { return entityType; }
    public int damage() { return damage; }
}
