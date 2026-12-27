package com.jaiden.steorra.core.player;

import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.WorldManager;
import com.jaiden.steorra.core.network.bedrock.auth.BedrockIdentity;

import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;

public final class PlayerManager implements AutoCloseable {
    private final ConcurrentMap<UUID, SteorraPlayer> byUniqueId = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, SteorraPlayer> byUsername = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, SteorraPlayer> byXuid = new ConcurrentHashMap<>();
    private final AtomicLong nextEntityId = new AtomicLong(1L);
    private final PlayerDataStore dataStore;
    private final WorldManager worlds;

    public PlayerManager() {
        this.dataStore = null;
        this.worlds = null;
    }

    public PlayerManager(Path dataDirectory) {
        this(dataDirectory, null);
    }

    public PlayerManager(Path dataDirectory, WorldManager worlds) {
        this.dataStore = new PlayerDataStore(Objects.requireNonNull(dataDirectory, "dataDirectory"));
        this.worlds = worlds;
    }

    public synchronized SteorraPlayer register(BedrockIdentity identity,
                                               InetSocketAddress remoteAddress,
                                               World world) {
        Objects.requireNonNull(identity, "identity");
        Objects.requireNonNull(remoteAddress, "remoteAddress");
        Objects.requireNonNull(world, "world");
        UUID uniqueId = Objects.requireNonNull(identity.identity(), "identity.identity");
        String usernameKey = usernameKey(identity.displayName());
        String xuid = Objects.requireNonNullElse(identity.xuid(), "");
        if (byUniqueId.containsKey(uniqueId)
                || byUsername.containsKey(usernameKey)
                || (!xuid.isBlank() && byXuid.containsKey(xuid))) {
            throw new IllegalStateException("Player is already connected: " + identity.displayName());
        }
        long entityId = nextEntityId.getAndIncrement();
        SteorraPlayer player = new SteorraPlayer(
                uniqueId,
                identity.displayName(),
                xuid,
                remoteAddress,
                entityId,
                entityId,
                world
        );
        restorePlayer(player, world);
        byUniqueId.put(uniqueId, player);
        byUsername.put(usernameKey, player);
        if (!xuid.isBlank()) byXuid.put(xuid, player);
        return player;
    }

    public synchronized boolean unregister(SteorraPlayer player) {
        if (player == null) return false;
        boolean removed = byUniqueId.remove(player.uniqueId(), player);
        byUsername.remove(usernameKey(player.username()), player);
        if (!player.xuid().isBlank()) byXuid.remove(player.xuid(), player);
        if (removed) {
            savePlayer(player);
            player.close();
        }
        return removed;
    }

    public Optional<SteorraPlayer> find(UUID uniqueId) {
        return Optional.ofNullable(byUniqueId.get(Objects.requireNonNull(uniqueId, "uniqueId")));
    }

    public Optional<SteorraPlayer> findByUsername(String username) {
        return Optional.ofNullable(byUsername.get(usernameKey(username)));
    }

    public Optional<SteorraPlayer> findByXuid(String xuid) {
        return Optional.ofNullable(byXuid.get(Objects.requireNonNull(xuid, "xuid")));
    }

    public int onlineCount() {
        return byUniqueId.size();
    }

    public List<SteorraPlayer> onlinePlayers() {
        return List.copyOf(new ArrayList<>(byUniqueId.values()));
    }

    public void flush() {
        if (dataStore != null) dataStore.flush();
    }

    public void saveAll() {
        if (dataStore == null) return;
        for (SteorraPlayer player : onlinePlayers()) savePlayer(player);
    }

    @Override
    public synchronized void close() {
        try {
            saveAll();
            for (SteorraPlayer player : byUniqueId.values()) player.close();
            byUniqueId.clear();
            byUsername.clear();
            byXuid.clear();
        } finally {
            if (dataStore != null) dataStore.close();
        }
    }

    private static String usernameKey(String username) {
        Objects.requireNonNull(username, "username");
        if (username.isBlank()) throw new IllegalArgumentException("username cannot be blank");
        return username.toLowerCase(Locale.ROOT);
    }

    private void restorePlayer(SteorraPlayer player, World fallbackWorld) {
        if (dataStore == null) return;
        try {
            Optional<PlayerData> loaded = dataStore.load(player.uniqueId());
            if (loaded.isEmpty()) return;
            PlayerData data = loaded.get();
            if (!data.xuid().isBlank() && !player.xuid().isBlank() && !data.xuid().equals(player.xuid())) {
                throw new IllegalStateException("Player data XUID mismatch");
            }
            World savedWorld = worlds == null ? null : worlds.find(data.worldId()).orElse(null);
            if (savedWorld == null && worlds != null) savedWorld = worlds.find(data.worldName()).orElse(null);
            if (savedWorld == null && (data.worldId().equals(fallbackWorld.id())
                    || data.worldName().equals(fallbackWorld.name()))) savedWorld = fallbackWorld;
            if (savedWorld == null) {
                player.setGameMode(data.gameMode());
                player.restoreInventory(data);
                player.restoreExperience(data.experience());
                player.restoreHealth(data.health());
                player.restoreHunger(data.hunger());
                return;
            }
            player.restore(data, savedWorld);
        } catch (RuntimeException exception) {
            throw new IllegalStateException("Failed to restore player data for " + player.username(), exception);
        }
    }

    public void savePlayer(SteorraPlayer player) {
        if (dataStore == null) return;

        synchronized (player) {
            if (!player.closed()) dataStore.save(PlayerData.capture(player));
        }
    }
}
