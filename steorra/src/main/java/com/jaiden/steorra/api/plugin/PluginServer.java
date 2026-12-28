package com.jaiden.steorra.api.plugin;

import com.jaiden.steorra.core.gameplay.SplashPotion;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.WorldService;
import java.util.function.Function;
import com.jaiden.steorra.api.world.WorldManager;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.core.player.PlayerManager;
import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.api.item.ItemDropTables;
import com.jaiden.steorra.api.item.NativeItemRegistry;
import com.jaiden.steorra.core.player.BuildingInventory.Stack;

import java.util.Collection;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.BooleanSupplier;

public final class PluginServer {
    private final PlayerManager players;
    final java.util.concurrent.ConcurrentMap<String, Boolean> permissionDefaults = new java.util.concurrent.ConcurrentHashMap<>();
    final java.util.Set<String> customBlocks = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final BiConsumer<UUID, Sidebar> sidebars;
    private final Teleporter teleporter;
    private final WorldManager worlds;
    private final Consumer<String> broadcast;
    private final BiConsumer<UUID, String> messenger;
    private final Runnable refreshCommands;
    private final SpawnerConfigurer spawners;
    private final BiFunction<SteorraPlayer, World, CompletableFuture<Boolean>> worldTransfer;
    private final ItemDropTables dropTables;
    private final BiFunction<SteorraPlayer, Stack, CompletableFuture<Stack>> itemGranter;

    public PluginServer(PlayerManager players, WorldManager worlds, Consumer<String> broadcast,
                        Runnable refreshCommands) {
        this(players, worlds, broadcast, refreshCommands, (world, position, type) -> false);
    }

    public PluginServer(PlayerManager players, WorldManager worlds, Consumer<String> broadcast,
                        Runnable refreshCommands, SpawnerConfigurer spawners) {
        this(players, worlds, broadcast, refreshCommands, spawners,
                (player, world) -> CompletableFuture.completedFuture(false));
    }

    public PluginServer(PlayerManager players, WorldManager worlds, Consumer<String> broadcast,
                        Runnable refreshCommands, SpawnerConfigurer spawners,
                        BiFunction<SteorraPlayer, World, CompletableFuture<Boolean>> worldTransfer) {
        this(players, worlds, broadcast, refreshCommands, spawners, worldTransfer, new ItemDropTables());
    }

    public PluginServer(PlayerManager players, WorldManager worlds, Consumer<String> broadcast,
                        Runnable refreshCommands, SpawnerConfigurer spawners,
                        BiFunction<SteorraPlayer, World, CompletableFuture<Boolean>> worldTransfer,
                        ItemDropTables dropTables) {
        this(players, worlds, broadcast, refreshCommands, spawners, worldTransfer, dropTables,
                (player, stack) -> CompletableFuture.completedFuture(stack));
    }

    public PluginServer(PlayerManager players, WorldManager worlds, Consumer<String> broadcast,
                        Runnable refreshCommands, SpawnerConfigurer spawners,
                        BiFunction<SteorraPlayer, World, CompletableFuture<Boolean>> worldTransfer,
                        ItemDropTables dropTables,
                        BiFunction<SteorraPlayer, Stack, CompletableFuture<Stack>> itemGranter) {
        this(players, worlds, broadcast, refreshCommands, spawners, worldTransfer, dropTables, itemGranter,
                (id, message) -> {});
    }

    public PluginServer(PlayerManager players, WorldManager worlds, Consumer<String> broadcast,
                        Runnable refreshCommands, SpawnerConfigurer spawners,
                        BiFunction<SteorraPlayer, World, CompletableFuture<Boolean>> worldTransfer,
                        ItemDropTables dropTables,
                        BiFunction<SteorraPlayer, Stack, CompletableFuture<Stack>> itemGranter,
                        BiConsumer<UUID, String> messenger) {
        this(players, worlds, broadcast, refreshCommands, spawners, worldTransfer, dropTables, itemGranter, messenger,
                (player, world, feet, guard) -> CompletableFuture.completedFuture(false));
    }

    public PluginServer(PlayerManager players, WorldManager worlds, Consumer<String> broadcast,
                        Runnable refreshCommands, SpawnerConfigurer spawners,
                        BiFunction<SteorraPlayer, World, CompletableFuture<Boolean>> worldTransfer,
                        ItemDropTables dropTables,
                        BiFunction<SteorraPlayer, Stack, CompletableFuture<Stack>> itemGranter,
                        BiConsumer<UUID, String> messenger, Teleporter teleporter) {
        this(players, worlds, broadcast, refreshCommands, spawners, worldTransfer, dropTables, itemGranter,
                messenger, teleporter, (id, sidebar) -> {});
    }

    public PluginServer(PlayerManager players, WorldManager worlds, Consumer<String> broadcast,
                        Runnable refreshCommands, SpawnerConfigurer spawners,
                        BiFunction<SteorraPlayer, World, CompletableFuture<Boolean>> worldTransfer,
                        ItemDropTables dropTables,
                        BiFunction<SteorraPlayer, Stack, CompletableFuture<Stack>> itemGranter,
                        BiConsumer<UUID, String> messenger, Teleporter teleporter,
                        BiConsumer<UUID, Sidebar> sidebars) {
        this(players, worlds, broadcast, refreshCommands, spawners, worldTransfer, dropTables, itemGranter,
                messenger, teleporter, sidebars, ignored -> {});
    }

    private final Consumer<NameTagProvider> nameTags;

    public void setNameTags(NameTagProvider provider) {
        nameTags.accept(Objects.requireNonNull(provider));
    }

    public PluginServer(PlayerManager players, WorldManager worlds, Consumer<String> broadcast,
                        Runnable refreshCommands, SpawnerConfigurer spawners,
                        BiFunction<SteorraPlayer, World, CompletableFuture<Boolean>> worldTransfer,
                        ItemDropTables dropTables,
                        BiFunction<SteorraPlayer, Stack, CompletableFuture<Stack>> itemGranter,
                        BiConsumer<UUID, String> messenger, Teleporter teleporter,
                        BiConsumer<UUID, Sidebar> sidebars, Consumer<NameTagProvider> nameTags) {
        this(players, worlds, broadcast, refreshCommands, spawners, worldTransfer, dropTables, itemGranter,
                messenger, teleporter, sidebars, nameTags, null);
    }

    public interface PlayerActions {
        default Optional<PluginEntity> spawn(PluginEntity.Type type, World world, float x, float y, float z) {
            return Optional.empty();
        }
        default CompletableFuture<java.util.OptionalInt> show(SteorraPlayer player, PluginScreen screen) {
            return CompletableFuture.completedFuture(java.util.OptionalInt.empty());
        }
        default boolean hasPermission(SteorraPlayer player, String node) { return node.isEmpty(); }
        CompletableFuture<Boolean> logout(SteorraPlayer player, BooleanSupplier guard);
        void applyEffect(SteorraPlayer player, SplashPotion effect, int ticks);
    }

    private final PlayerActions actions;

    Optional<PluginEntity> spawn(PluginEntity.Type type, World world, float x, float y, float z) {
        return actions == null ? Optional.empty() : actions.spawn(type, world, x, y, z);
    }

    CompletableFuture<java.util.OptionalInt> show(SteorraPlayer player, PluginScreen screen) {
        Objects.requireNonNull(player);
        Objects.requireNonNull(screen);
        return actions == null ? CompletableFuture.completedFuture(java.util.OptionalInt.empty()) : actions.show(player, screen);
    }

    public boolean hasPermission(SteorraPlayer player, String node) {
        Objects.requireNonNull(player);
        Objects.requireNonNull(node);
        return node.isEmpty() || actions != null && actions.hasPermission(player, node);
    }

    public CompletableFuture<Boolean> logout(SteorraPlayer player, BooleanSupplier guard) {
        return actions == null ? CompletableFuture.completedFuture(false)
                : actions.logout(Objects.requireNonNull(player), Objects.requireNonNull(guard));
    }

    public void applyEffect(SteorraPlayer player, SplashPotion effect, int ticks) {
        if (ticks < 1 || effect.ticks == 0) throw new IllegalArgumentException("Expected a timed effect");
        if (actions != null) actions.applyEffect(Objects.requireNonNull(player), effect, ticks);
    }

    private final Function<PluginContext, WorldService> services;

    WorldService worldService(PluginContext context) {
        if (services == null) throw new IllegalStateException("World lifecycle unavailable");
        return services.apply(context);
    }

    public PluginServer(PlayerManager players, WorldManager worlds, Consumer<String> broadcast,
                        Runnable refreshCommands, SpawnerConfigurer spawners,
                        BiFunction<SteorraPlayer, World, CompletableFuture<Boolean>> worldTransfer,
                        ItemDropTables dropTables,
                        BiFunction<SteorraPlayer, Stack, CompletableFuture<Stack>> itemGranter,
                        BiConsumer<UUID, String> messenger, Teleporter teleporter,
                        BiConsumer<UUID, Sidebar> sidebars, Consumer<NameTagProvider> nameTags,
                        PlayerActions actions) {
        this(players, worlds, broadcast, refreshCommands, spawners, worldTransfer, dropTables,
                itemGranter, messenger, teleporter, sidebars, nameTags, actions, null);
    }

    public PluginServer(PlayerManager players, WorldManager worlds, Consumer<String> broadcast,
                        Runnable refreshCommands, SpawnerConfigurer spawners,
                        BiFunction<SteorraPlayer, World, CompletableFuture<Boolean>> worldTransfer,
                        ItemDropTables dropTables,
                        BiFunction<SteorraPlayer, Stack, CompletableFuture<Stack>> itemGranter,
                        BiConsumer<UUID, String> messenger, Teleporter teleporter,
                        BiConsumer<UUID, Sidebar> sidebars, Consumer<NameTagProvider> nameTags,
                        PlayerActions actions, Function<PluginContext, WorldService> services) {
        this.services = services;
        this.actions = actions;
        this.nameTags = Objects.requireNonNull(nameTags);
        this.sidebars = Objects.requireNonNull(sidebars, "sidebars");
        this.teleporter = Objects.requireNonNull(teleporter, "teleporter");
        this.messenger = Objects.requireNonNull(messenger, "messenger");
        this.players = Objects.requireNonNull(players, "players");
        this.worlds = Objects.requireNonNull(worlds, "worlds");
        this.broadcast = Objects.requireNonNull(broadcast, "broadcast");
        this.refreshCommands = Objects.requireNonNull(refreshCommands, "refreshCommands");
        this.spawners = Objects.requireNonNull(spawners, "spawners");
        this.worldTransfer = Objects.requireNonNull(worldTransfer, "worldTransfer");
        this.dropTables = Objects.requireNonNull(dropTables, "dropTables");
        this.itemGranter = Objects.requireNonNull(itemGranter, "itemGranter");
    }

    public Collection<SteorraPlayer> onlinePlayers() { return players.onlinePlayers(); }
    public Optional<SteorraPlayer> player(UUID id) { return players.find(id); }
    public boolean resolveOfflineDeath(SteorraPlayer session, World world, float x, float feetY, float z) {
        return players.resolveOfflineDeath(session, world, x, feetY, z);
    }

    public Optional<World> world(String name) { return worlds.find(name); }
    public Collection<World> worlds() { return worlds.worlds(); }

    public void registerWorld(World world) { worlds.register(Objects.requireNonNull(world, "world")); }
    public World defaultWorld() { return worlds.defaultWorld(); }
    public ItemDropTables dropTables() { return dropTables; }

    public NativeItemRegistry.Entry registerNativeItem(String identifier, String baseMaterial, int maxStackSize) {
        return NativeItemRegistry.global().register(identifier, baseMaterial, maxStackSize);
    }

    public CompletableFuture<Stack> giveItem(SteorraPlayer player, Stack stack) {
        return itemGranter.apply(Objects.requireNonNull(player, "player"), Objects.requireNonNull(stack, "stack"));
    }

    public CompletableFuture<Boolean> transferPlayer(SteorraPlayer player, World target) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(target, "target");
        if (!worlds.isRegistered(target)) return CompletableFuture.completedFuture(false);
        return worldTransfer.apply(player, target);
    }

    public CompletableFuture<Boolean> teleport(SteorraPlayer player, World world, BlockPosition feet,
                                               BooleanSupplier guard) {
        return teleporter.teleport(player, world, feet, guard);
    }

    @FunctionalInterface public interface Teleporter {
        CompletableFuture<Boolean> teleport(SteorraPlayer player, World world, BlockPosition feet, BooleanSupplier guard);
    }

    public void showSidebar(UUID playerId, Sidebar sidebar) {
        sidebars.accept(playerId, Objects.requireNonNull(sidebar, "sidebar"));
    }

    public void clearSidebar(UUID playerId) {
        sidebars.accept(playerId, null);
    }

    public void sendMessage(UUID playerId, String message) { messenger.accept(playerId, message); }
    public void broadcast(String message) { broadcast.accept(Objects.requireNonNull(message, "message")); }

    public boolean configureSpawner(World world, BlockPosition position, String entityType) {
        return spawners.configure(Objects.requireNonNull(world, "world"),
                Objects.requireNonNull(position, "position"), Objects.requireNonNull(entityType, "entityType"));
    }
    void refreshCommands() { refreshCommands.run(); }

    @FunctionalInterface public interface SpawnerConfigurer {
        boolean configure(World world, BlockPosition position, String entityType);
    }
}
