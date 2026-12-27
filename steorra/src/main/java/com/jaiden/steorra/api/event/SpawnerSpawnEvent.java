package com.jaiden.steorra.api.event;

import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.BlockPosition;
import java.util.Objects;

public final class SpawnerSpawnEvent extends Event {
    private final World world;
    private final BlockPosition spawner;
    private final String entityType;
    private final float x;
    private final float y;
    private final float z;

    public SpawnerSpawnEvent(World world, BlockPosition spawner, String entityType) {
        this(world, spawner, entityType, spawner.x() + 0.5F, spawner.y(), spawner.z() + 0.5F);
    }

    public SpawnerSpawnEvent(World world, BlockPosition spawner, String entityType, float x, float y, float z) {
        this.world = Objects.requireNonNull(world, "world");
        this.spawner = Objects.requireNonNull(spawner, "spawner");
        this.entityType = Objects.requireNonNull(entityType, "entityType");
        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z))
            throw new IllegalArgumentException("Spawn coordinates must be finite");
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public World world() { return world; }
    public BlockPosition spawner() { return spawner; }
    public String entityType() { return entityType; }
    public float x() { return x; }
    public float y() { return y; }
    public float z() { return z; }
}
