package com.jaiden.steorra.api.plugin;

import com.jaiden.steorra.core.CallbackFailure;
import com.jaiden.steorra.api.command.CommandManager;
import com.jaiden.steorra.api.command.CommandNode;
import com.jaiden.steorra.api.event.BlockPlaceCompleteEvent;
import com.jaiden.steorra.api.event.Event;
import com.jaiden.steorra.api.event.EventBus;
import com.jaiden.steorra.api.event.EventListener;
import com.jaiden.steorra.api.item.EnchantmentRegistry;
import com.jaiden.steorra.api.item.ItemDropTables;
import com.jaiden.steorra.api.item.NativeItemRegistry;
import com.jaiden.steorra.api.scheduler.Scheduler;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.WorldService;
import com.jaiden.steorra.core.player.SteorraPlayer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

public final class PluginContext implements AutoCloseable {
    private final EventBus events;
    private final CommandManager commands;
    private final Scheduler scheduler;
    private final PluginServer server;
    private final Path dataFolder;
    private final List<PluginRegistration> registrations = new ArrayList<>();
    private final List<PluginEntity> entities = new ArrayList<>();

    private final List<Future<?>> tasks = new ArrayList<>();
    private volatile boolean closed;
    private final PluginData data;
    private Map<String,Plugin> dependencies = Map.of();

    public synchronized Optional<PluginEntity> spawn(PluginEntity.Type type,
            World world, float x, float y, float z) {
        requireOpen();
        entities.removeIf(e -> e.state().isEmpty());
        var entity = server.spawn(type, world, x, y, z);
        entity.ifPresent(entities::add);
        return entity;
    }

    void dependencies(Map<String,Plugin> providers) { dependencies = Map.copyOf(providers); }

    public Optional<Plugin> dependency(String name) {
        requireOpen();
        return Optional.ofNullable(dependencies.get(name));
    }

    public synchronized CompletableFuture<OptionalInt> show(
            SteorraPlayer player, PluginScreen screen) {
        requireOpen();
        var result = server.show(player, screen);
        track(result);
        return result;
    }

    private WorldService worldService;

    public synchronized WorldService worlds() {
        requireOpen();
        if (worldService == null) worldService = server.worldService(this);
        return worldService;
    }

    public String apiVersion() { return PluginApi.VERSION; }
    public boolean isOpen() { return !closed; }
    public PluginData data() { return data; }

    public synchronized PluginRegistration onClose(Runnable cleanup) {
        requireOpen();
        return track(Objects.requireNonNull(cleanup));
    }

    public synchronized <T> CompletableFuture<T> supplyAsync(Callable<T> task) {
        requireOpen();
        Objects.requireNonNull(task);
        var result = new CompletableFuture<T>();
        var worker = scheduler.submitAsyncTask(() -> {
            try { result.complete(task.call()); }
            catch (Throwable failure) {
                result.completeExceptionally(failure);
                CallbackFailure.report("[PluginContext] Async provider failed", failure);
            }
        });
        result.whenComplete((value, failure) -> {
            if (result.isCancelled()) worker.cancel(true);
        });
        track(result);
        return result;
    }

    public synchronized Future<?> later(Runnable task, long ticks) {
        requireOpen();
        return track(scheduler.submitDelayedTask(task, ticks));
    }

    public synchronized int pendingTasks() {
        tasks.removeIf(Future::isDone);
        return tasks.size();
    }

    PluginContext(EventBus events, CommandManager commands, Scheduler scheduler, PluginServer server, Path dataFolder) {
        this.events = Objects.requireNonNull(events, "events");
        this.commands = Objects.requireNonNull(commands, "commands");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.server = Objects.requireNonNull(server, "server");
        this.dataFolder = Objects.requireNonNull(dataFolder, "dataFolder");
        this.data = new PluginData(dataFolder);
    }

    static void checkId(String id) {
        if (id.length() > 100 || !id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+") || id.startsWith("minecraft:"))
            throw new IllegalArgumentException("Expected a namespaced plugin ID");
    }

    public synchronized CustomBlock registerBlock(String id, String base) {
        requireOpen();
        checkId(id);
        var block = new CustomBlock(id, base, data, events);
        if (NativeItemRegistry.global().find(id) != null || !server.customBlocks.add(id))
            throw new IllegalArgumentException("Duplicate custom block or item " + id);
        EventListener<BlockPlaceCompleteEvent> listener = block::placed;
        PluginRegistration cleanup = () -> {
            try {
                events.unregister(BlockPlaceCompleteEvent.class, listener);
                block.detach();
            } finally {
                server.customBlocks.remove(id);
            }
        };
        try {
            server.worlds().forEach(block::watch);
            events.register(BlockPlaceCompleteEvent.class, listener);
            registrations.add(cleanup);
            return block;
        } catch (RuntimeException | Error failure) {
            cleanup.close();
            throw failure;
        }
    }

    public synchronized NativeItemRegistry.Entry registerItem(
            String id, String baseMaterial, int stackSize) {
        requireOpen();
        checkId(id);
        if (server.customBlocks.contains(id)) throw new IllegalArgumentException("Custom block already uses " + id);
        return server.registerNativeItem(id, baseMaterial, stackSize);
    }

    public Path dataFolder() { return dataFolder; }
    public PluginServer server() { return server; }

    public synchronized <T extends Event> PluginRegistration listen(Class<T> type, EventListener<T> listener) {
        requireOpen();
        events.register(type, listener);
        return track(() -> events.unregister(type, listener));
    }

    public synchronized PluginRegistration permission(String node, boolean grantedByDefault) {
        requireOpen();
        if (node.length() > 128 || node.startsWith("steorra.") || !node.matches("[a-z0-9_-]+([.][a-z0-9_-]+)+"))
            throw new IllegalArgumentException("Expected a lowercase plugin permission node");
        if (server.permissionDefaults.putIfAbsent(node, grantedByDefault) != null)
            throw new IllegalArgumentException("Permission already declared " + node);
        var registration = track(() -> {
            server.permissionDefaults.remove(node);
            server.refreshCommands();
        });
        server.refreshCommands();
        return registration;
    }

    public synchronized PluginRegistration command(CommandNode command) {
        requireOpen();
        commands.register(command);
        PluginRegistration registration = track(() -> {
            if (commands.unregister(command)) server.refreshCommands();
        });
        server.refreshCommands();
        return registration;
    }

    public synchronized PluginRegistration blockDrops(String identifier, ItemDropTables.BlockDrops drops) {
        requireOpen();
        return own(server.dropTables().block(identifier, drops));
    }

    public synchronized PluginRegistration mobDrops(String identifier, ItemDropTables.MobDrops drops) {
        requireOpen();
        return own(server.dropTables().mob(identifier, drops));
    }

    public synchronized PluginRegistration enchantment(String identifier, EnchantmentRegistry.Effect effect) {
        requireOpen();
        return own(EnchantmentRegistry.global().register(identifier, effect));
    }

    private PluginRegistration own(AutoCloseable registration) {
        return track(() -> {
            try {
                registration.close();
            } catch (Exception exception) {
                throw new IllegalStateException("Could not close plugin registration", exception);
            }
        });
    }

    public synchronized Future<?> sync(Runnable task) {
        requireOpen();
        Future<?> future = scheduler.submitSyncTask(task);
        return track(future);
    }

    public synchronized Future<?> async(Runnable task) {
        requireOpen();
        Future<?> future = scheduler.submitAsyncTask(task);
        return track(future);
    }

    public synchronized Future<?> repeatAsync(Runnable task, long ticks) {
        requireOpen();
        Future<?> future = scheduler.scheduleAsyncRepeatingTask(task, ticks);
        return track(future);
    }

    private Future<?> track(Future<?> future) {
        tasks.removeIf(Future::isDone);
        tasks.add(future);
        return future;
    }

    private PluginRegistration track(Runnable remove) {
        AtomicBoolean active = new AtomicBoolean(true);
        PluginRegistration registration = () -> {
            if (active.compareAndSet(true, false)) remove.run();
        };
        registrations.add(registration);
        return registration;
    }

    private void requireOpen() {
        if (closed) throw new IllegalStateException("Plugin context is closed");
    }

    @Override
    public synchronized void close() {
        if (closed) return;
        closed = true;
        for (Future<?> task : List.copyOf(tasks)) task.cancel(true);
        for (int i = registrations.size() - 1; i >= 0; i--) {
            try {
                registrations.get(i).close();
            } catch (Throwable exception) {
                CallbackFailure.report("[PluginContext] Cleanup failed", exception);
            }
        }
        for (var entity : entities) {
            try { entity.close(); }
            catch (Throwable e) { CallbackFailure.report("[PluginContext] Entity removal failed", e); }
        }
        entities.clear();
        tasks.clear();
        registrations.clear();
        dependencies = Map.of();
        try { data.close(); }
        catch (java.io.UncheckedIOException e) { CallbackFailure.report("[PluginContext] Metadata save failed", e); }
    }
}
