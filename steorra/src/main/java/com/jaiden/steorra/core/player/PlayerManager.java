package com.jaiden.steorra.core.player;

import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.gameplay.BuildingStorage;
import java.lang.ref.WeakReference;
import java.util.WeakHashMap;
import java.util.function.Function;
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
    private final Function<World, BuildingStorage> storage;
    private final WeakHashMap<UUID, WeakReference<SteorraPlayer>> disconnected = new WeakHashMap<>();
    private final WorldManager worlds;

    public PlayerManager() {
        this.storage = null;
        this.dataStore = null;
        this.worlds = null;
    }

    public PlayerManager(Path dataDirectory) {
        this(dataDirectory, null);
    }

    public PlayerManager(Path dataDirectory, WorldManager worlds) {
        this(dataDirectory, worlds, null);
    }

    public PlayerManager(Path dataDirectory, WorldManager worlds, Function<World, BuildingStorage> storage) {
        this.storage = storage;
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
        disconnected.remove(uniqueId);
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
            if (storage != null && player.alive() && player.takesSurvivalDamage())
                disconnected.put(player.uniqueId(), new WeakReference<>(player));
        }
        return removed;
    }

    public boolean resolveOfflineDeath(SteorraPlayer player, World world, float x, float feetY, float z) {
        if (storage == null || !player.closed() || player.world() != world || world.closed()
                || !Float.isFinite(x) || !Float.isFinite(feetY) || !Float.isFinite(z)
                || !world.rules().containsPlayer(x, z) || feetY < world.settings().minY() || feetY > world.settings().maxY() + 1)
            return false;
        var target = storage.apply(world);
        if (target == null || target.world() != world) return false;
        List<BuildingInventory.Stack> drops;
        synchronized (this) {
            UUID id = player.uniqueId();
            var session = disconnected.get(id);
            if (session == null || session.get() != player || byUniqueId.containsKey(id)) return false;
            var data = dataStore.load(id).orElse(null);
            if (data == null || data.health() <= 0 || !data.worldId().equals(world.id())) return false;
            drops = data.inventory().survivalContents();
            var empty = new PlayerInventory(0, BuildingInventory.empty(), SurvivalSlots.EMPTY);
            dataStore.save(new PlayerData(id, data.username(), data.xuid(), data.worldId(), data.worldName(),
                    x, feetY + com.jaiden.steorra.core.network.bedrock.BedrockProtocol.PLAYER_POSITION_OFFSET, z,
                    data.pitch(), data.yaw(), data.headYaw(), false, data.gameMode(), System.currentTimeMillis(),
                    empty, 0, data.hunger(), data.experience(), data.enderChest(), java.util.Map.of(), data.inventoryReceipt()));
            dataStore.flush();
            disconnected.remove(id);
        }
        target.dropDeathLoot(new SteorraPlayer.DeathLoot(x, z, drops), feetY);
        return true;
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
            disconnected.clear();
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

    public boolean commitInventory(SteorraPlayer player, PlayerInventory expected, BuildingInventory next, UUID receipt) {
        Objects.requireNonNull(receipt);
        synchronized (player) {
            if (dataStore == null || player.closed() || byUniqueId.get(player.uniqueId()) != player
                    || player.inventory() != expected || receipt.equals(player.inventoryReceipt())) return false;
            player.commitInventoryReceipt(dataStore, expected.withContents(next), receipt);
            return true;
        }
    }

    public void savePlayer(SteorraPlayer player) {
        if (dataStore == null) return;
        player.saveIfOpen(dataStore);
    }
}
