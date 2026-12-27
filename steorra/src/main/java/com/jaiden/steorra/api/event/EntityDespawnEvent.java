package com.jaiden.steorra.api.event;

import com.jaiden.steorra.api.world.World;
import java.util.Objects;

public final class EntityDespawnEvent extends Event {
    private final World world;
    private final long runtimeId;
    private final String entityType;

    public EntityDespawnEvent(World world, long runtimeId, String entityType) {
        this.world = Objects.requireNonNull(world, "world");
        this.runtimeId = runtimeId;
        this.entityType = Objects.requireNonNull(entityType, "entityType");
    }

    public World world() { return world; }
    public long runtimeId() { return runtimeId; }
    public String entityType() { return entityType; }
}
