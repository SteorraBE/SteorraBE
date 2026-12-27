package com.jaiden.steorra.api.event;

import com.jaiden.steorra.api.world.World;
import java.util.Objects;

public final class WorldLifecycleEvent extends Event {
    public enum Action { LOAD, SAVE, UNLOAD }
    private final World world;
    private final Action action;

    public WorldLifecycleEvent(World world, Action action) {
        this.world = Objects.requireNonNull(world);
        this.action = Objects.requireNonNull(action);
    }

    public World world() { return world; }
    public Action action() { return action; }
}
