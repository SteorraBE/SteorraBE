package com.jaiden.steorra.api.world;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class WorldManager implements AutoCloseable {
    private final Map<String, World> byName = new LinkedHashMap<>();
    private final Map<UUID, World> byId = new LinkedHashMap<>();
    private World defaultWorld;
    private final java.util.ArrayDeque<World> maintenance = new java.util.ArrayDeque<>();

    public synchronized void tickMaintenance(long idleNanos, boolean scan, boolean autosave) {
        if (scan || autosave) {
            for (World world : byId.values()) {
                world.scheduleMaintenance(autosave);
                if (!maintenance.contains(world)) maintenance.addLast(world);
            }
        }
        if (maintenance.isEmpty()) return;
        long now = System.nanoTime();
        long deadline = now + 2_000_000L;
        for (int batch = 0; batch < 8 && !maintenance.isEmpty() && System.nanoTime() < deadline; batch++) {
            World world = maintenance.removeFirst();
            if (!isRegistered(world)) continue;
            if (world.maintain(now, idleNanos, deadline, 16)) maintenance.addLast(world);
        }
    }

    public synchronized void register(World world) {
        Objects.requireNonNull(world, "world");
        if (world.closed()) throw new IllegalArgumentException("Cannot register a closed world");
        if (byName.keySet().stream().anyMatch(world.name()::equalsIgnoreCase)) throw new IllegalArgumentException("World name already registered: " + world.name());
        if (byId.containsKey(world.id())) throw new IllegalArgumentException("World UUID already registered: " + world.id());
        byName.put(world.name(), world);
        byId.put(world.id(), world);
        if (defaultWorld == null) defaultWorld = world;
    }

    public synchronized Optional<World> find(String name) {
        return Optional.ofNullable(byName.get(Objects.requireNonNull(name, "name")));
    }

    public synchronized Optional<World> find(UUID id) {
        return Optional.ofNullable(byId.get(Objects.requireNonNull(id, "id")));
    }

    public synchronized boolean isRegistered(World world) {
        return world != null && byId.get(world.id()) == world;
    }

    public synchronized World world(String name) {
        return find(name).orElseThrow(() -> new IllegalArgumentException("Unknown world " + name));
    }

    public synchronized Collection<World> worlds() {
        return List.copyOf(byName.values());
    }

    public synchronized World defaultWorld() {
        if (defaultWorld == null) throw new IllegalStateException("No default world is registered");
        return defaultWorld;
    }

    public synchronized void setDefaultWorld(World world) {
        Objects.requireNonNull(world, "world");
        if (byId.get(world.id()) != world) throw new IllegalArgumentException("World is not registered: " + world.name());
        defaultWorld = world;
    }

    public synchronized boolean unload(String name, boolean save) {
        World world = byName.get(Objects.requireNonNull(name, "name"));
        if (world == null) return false;
        if (world == defaultWorld) {
            throw new IllegalStateException("Cannot unload the default world");
        }
        synchronized (world) {
            if (world.hasChunkUsers()) throw new IllegalStateException("World still has active chunk users");
            try {
                world.close(save);
            } finally {
                if (world.closed()) {
                    byName.remove(name, world);
                    byId.remove(world.id(), world);
                }
            }
        }
        return true;
    }

    public synchronized void saveAll() {
        for (World world : byName.values()) world.saveAll();
    }

    public synchronized int saveDirtyChunks() {
        int saved = 0;
        for (World world : byName.values()) saved += world.saveDirtyChunks();
        return saved;
    }

    public synchronized int unloadInactiveChunks(long nowNanos, long idleNanos) {
        int unloaded = 0;
        for (World world : byName.values()) unloaded += world.unloadInactiveChunks(nowNanos, idleNanos);
        return unloaded;
    }

    @Override
    public synchronized void close() {
        for (World world : List.copyOf(byName.values())) world.close();
        byName.clear();
        byId.clear();
        maintenance.clear();
        defaultWorld = null;
    }
}
