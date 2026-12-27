package com.jaiden.steorra.api.event;

import com.jaiden.steorra.api.world.World;
import java.util.Objects;

public final class EntityTargetEvent extends Event {
    private final World world;
    private final long runtimeId;
    private final long targetRuntimeId;

    public EntityTargetEvent(World world, long runtimeId, long targetRuntimeId) {
        this.world = Objects.requireNonNull(world, "world");
        this.runtimeId = runtimeId;
        this.targetRuntimeId = targetRuntimeId;
    }

    public World world() { return world; }
    public long runtimeId() { return runtimeId; }
    public long targetRuntimeId() { return targetRuntimeId; }
}
