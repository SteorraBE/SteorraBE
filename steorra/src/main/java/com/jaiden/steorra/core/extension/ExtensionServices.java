package com.jaiden.steorra.core.extension;

import com.jaiden.steorra.extension.Entities;
import com.jaiden.steorra.extension.Messages;
import com.jaiden.steorra.extension.Players;
import com.jaiden.steorra.extension.Services;
import com.jaiden.steorra.extension.Storage;
import com.jaiden.steorra.extension.Tasks;
import com.jaiden.steorra.extension.Worlds;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;

final class ExtensionServices implements Services {
    private final ExtensionScope scope;
    private final Map<String, Map<Class<?>, Object>> dependencies;
    private final Map<Class<?>, Object> domains;

    ExtensionServices(ExtensionScope scope, Map<String, Map<Class<?>, Object>> dependencies,
                      Map<String, CustomBlock> blocks) {
        this.scope = scope;
        this.dependencies = Map.copyOf(dependencies);
        domains = Map.of(Storage.class, scope.data(), Tasks.class, new Work(scope),
                Worlds.class, new ExtensionWorlds(scope, blocks), Players.class, new ExtensionPlayers(scope),
                Messages.class, new Presentation(scope), Entities.class, entities(scope));
    }

    public <T> T use(Class<T> type) {
        scope.requireOpen();
        if (!domains.containsKey(type)) throw new IllegalArgumentException("Unknown domain " + type);
        return type.cast(domains.get(type));
    }

    public <T> Optional<T> from(String dependency, Class<T> contract) {
        scope.requireOpen();
        return Optional.ofNullable(dependencies.getOrDefault(dependency, Map.of()).get(contract)).map(contract::cast);
    }

    public void own(AutoCloseable resource) {
        synchronized (scope) {
            scope.requireOpen();
            scope.own(Objects.requireNonNull(resource));
        }
    }

    private record Work(ExtensionScope scope) implements Tasks {
        public Future<?> next(Runnable task) { return scope.sync(task); }
        public Future<?> after(long ticks, Runnable task) { return scope.later(task, ticks); }
        public Future<?> repeatAsync(long ticks, Runnable task) { return scope.repeatAsync(task, ticks); }
        public <T> CompletableFuture<T> async(Callable<T> task) { return scope.supplyAsync(task); }
        public AutoCloseable eachTick(Runnable task) { return scope.eachTick(task); }
        public int pending() { return scope.pendingTasks(); }
    }

    private static Entities entities(ExtensionScope scope) {
        return (id, model, health, world, x, y, z) -> scope.spawn(new PluginEntity.Type(id, model, health),
                scope.server().worlds.find(world).orElseThrow(), x, y, z).map(entity -> new Entities.Handle() {
            public long id() { return entity.runtimeId(); }
            public Optional<Entities.State> state() {
                return entity.state().map(p -> new Entities.State(p.x(), p.y(), p.z(), p.yaw(), p.health()));
            }
            public boolean move(float x, float y, float z, float yaw) {
                return scope.isOpen() && entity.move(x, y, z, yaw);
            }
            public void close() { entity.close(); }
        });
    }
}
