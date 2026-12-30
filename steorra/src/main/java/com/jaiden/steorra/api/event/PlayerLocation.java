package com.jaiden.steorra.api.event;

import com.jaiden.steorra.api.world.World;

import java.util.Objects;

public record PlayerLocation(World world, float x, float y, float z, float yaw, float pitch) {
    public PlayerLocation {
        Objects.requireNonNull(world, "world");
        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)
                || !Float.isFinite(yaw) || !Float.isFinite(pitch))
            throw new IllegalArgumentException("Player location must be finite");
    }

    public boolean isInWorld(World candidate) {
        return world == candidate;
    }
}
