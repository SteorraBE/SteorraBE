package com.jaiden.steorra.api.event;

import com.jaiden.steorra.api.world.World;
import java.util.Objects;

public final class EntitySpawnEvent extends Event {
    private final World world;
    private final long runtimeId;
    private final String entityType;
    private final float x;
    private final float feetY;
    private final float z;

    public EntitySpawnEvent(World world, long runtimeId, String entityType, float x, float feetY, float z) {
        this.world = Objects.requireNonNull(world, "world");
        this.runtimeId = runtimeId;
        this.entityType = Objects.requireNonNull(entityType, "entityType");
        if (!Float.isFinite(x) || !Float.isFinite(feetY) || !Float.isFinite(z))
            throw new IllegalArgumentException("Spawn coordinates must be finite");
        this.x = x;
        this.feetY = feetY;
        this.z = z;
    }

    public World world() { return world; }
    public long runtimeId() { return runtimeId; }
    public String entityType() { return entityType; }
    public float x() { return x; }
    public float feetY() { return feetY; }
    public float z() { return z; }
}
