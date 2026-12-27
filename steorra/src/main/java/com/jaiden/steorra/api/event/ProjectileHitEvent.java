package com.jaiden.steorra.api.event;

import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.BlockPosition;
import java.util.Objects;

public final class ProjectileHitEvent extends Event {
    private final World world;
    private final long projectileRuntimeId;
    private final BlockPosition position;
    private final long targetRuntimeId;

    public ProjectileHitEvent(World world, long projectileRuntimeId, BlockPosition position, long targetRuntimeId) {
        this.world = Objects.requireNonNull(world, "world");
        this.projectileRuntimeId = projectileRuntimeId;
        this.position = Objects.requireNonNull(position, "position");
        this.targetRuntimeId = targetRuntimeId;
    }

    public World world() { return world; }
    public long projectileRuntimeId() { return projectileRuntimeId; }
    public BlockPosition position() { return position; }
    public long targetRuntimeId() { return targetRuntimeId; }
}
