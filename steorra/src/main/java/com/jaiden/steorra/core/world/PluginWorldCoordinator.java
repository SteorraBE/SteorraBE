package com.jaiden.steorra.core.world;

import com.jaiden.steorra.api.event.WorldLifecycleEvent;
import com.jaiden.steorra.core.extension.ExtensionScope;
import com.jaiden.steorra.api.world.*;
import com.jaiden.steorra.api.world.WorldService.*;
import com.jaiden.steorra.api.world.generator.WorldGenerator;
import com.jaiden.steorra.api.world.generator.GenerationContext;
import com.jaiden.steorra.api.world.chunk.Chunk;
import com.jaiden.steorra.core.Server;
import com.jaiden.steorra.core.world.generator.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.IntUnaryOperator;
import static com.jaiden.steorra.core.world.PluginWorldCatalog.key;

public final class PluginWorldCoordinator implements AutoCloseable {
    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(32), Thread.ofPlatform().daemon(true).name("Steorra-World-IO-", 1).factory());
    private final Semaphore admission = new Semaphore(34);

    public String status() {
        return " world operations=" + (34-admission.availablePermits()) + " queued=" + workers.getQueue().size()
                + " active=" + workers.getActiveCount();
    }

    @Override public void close() { workers.close(); }

    private final Server server;
    private final WorldManager manager;
    private final PluginWorldCatalog catalog = new PluginWorldCatalog(Path.of("worlds"));
    private final Map<String,State> states = new ConcurrentHashMap<>();
    private final Map<String,World> owned = new ConcurrentHashMap<>();
    private final IntUnaryOperator legacyIds;
    private final boolean canonical;
    private volatile boolean starting = true;

    public PluginWorldCoordinator(Server server, boolean canonical, LegacyBlockIds legacyIds) {
        this.server = server;
        this.canonical = canonical;
        manager = server.getWorldManager();
        this.legacyIds = legacyIds;
    }

    public void started() { starting = false; }
    public WorldService bind(ExtensionScope context) { return new Handle(context); }

    private Optional<World> find(String name) {
        return manager.worlds().stream().filter(w -> w.name().equalsIgnoreCase(name)).findFirst();
    }

    private static WorldGenerator terrain(String id, WorldGenerator custom, OverworldGenerator.Version version) {
        return switch (id) {
            case "OVERWORLD" -> new OverworldGenerator(63, version);
            case "FLAT" -> new FlatWorldGenerator(63);
            case "SURVIVAL_FLAT" -> new SurvivalFlatWorldGenerator(63);
            case "VOID" -> new VoidWorldGenerator();
            default -> Objects.requireNonNull(custom,"Supply the custom generator for "+id);
        };
    }

    private static final class CustomTerrain implements WorldGenerator {
        private volatile WorldGenerator delegate;
        private final boolean save;

        CustomTerrain(WorldGenerator generator) {
            save = generator.saveUnmodifiedChunks();
        }

        synchronized void bind(WorldGenerator generator) {
            if (generator.saveUnmodifiedChunks() != save) throw new IllegalArgumentException("Generator persistence changed");
            if (delegate != null && delegate != generator) throw new IllegalStateException("Generator already bound");
            delegate = generator;
        }

        synchronized void detach() { delegate = null; }

        @Override public void generate(GenerationContext context, Chunk chunk) {
            WorldGenerator current = delegate;
            if (current == null) throw new IllegalStateException("Custom generator is disabled");
            current.generate(context,chunk);
        }

        @Override public boolean saveUnmodifiedChunks() { return save; }
    }

    private static boolean busy(State state) {
        return state == State.LOADING || state == State.SAVING || state == State.CLOSING;
    }

    private final class Handle implements WorldService {
        private final ExtensionScope context;
        private final String owner;
        private final Set<CustomTerrain> generators = ConcurrentHashMap.newKeySet();
        private final Set<CompletableFuture<?>> pending = ConcurrentHashMap.newKeySet();

        Handle(ExtensionScope context) {
            this.context = context;
            owner = context.dataFolder().getFileName().toString();
            context.onClose(() -> {
                pending.forEach(f -> f.cancel(false));
                generators.forEach(CustomTerrain::detach);
                generators.clear();
            });
        }

        @Override public List<World> loaded() { return List.copyOf(manager.worlds()); }
        @Override public List<Definition> stored() { return catalog.stored(owner); }
        @Override public State state(String name) {
            State state = states.get(key(name));
            if (state != null) return state;
            if (find(name).isPresent()) return State.READY;
            return catalog.find(name) == null ? State.ABSENT : State.CLOSED;
        }

        @Override public CompletableFuture<World> create(String name, long seed, Preset preset) {
            return load(name,seed,preset.name(),null,null,false);
        }

        @Override public CompletableFuture<World> createCustom(String name, long seed, String id,
                                                                BlockPosition spawn, WorldGenerator generator) {
            if (!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+") || id.length()>100)
                return CompletableFuture.failedFuture(new IllegalArgumentException("Expected a namespaced generator ID"));
            return load(name,seed,id,Objects.requireNonNull(spawn),Objects.requireNonNull(generator),false);
        }

        @Override public CompletableFuture<World> open(String name, WorldGenerator generator) {
            return load(name,0,null,null,generator,false);
        }

        @Override public CompletableFuture<World> adoptLegacy(String name, long seed, Preset preset) {
            return load(name,seed,preset.name(),null,null,true);
        }

        private CompletableFuture<World> load(String name, long seed, String id, BlockPosition spawn,
                                              WorldGenerator custom, boolean legacy) {
            return submit(name,null,State.LOADING,() -> {
                var entry = catalog.find(name);
                if (entry != null) {
                    var d = entry.definition();
                    if (!owner.equals(entry.owner()) || id != null && (!legacy || seed != d.seed() || !id.equals(d.generator())))
                        throw new IllegalArgumentException("World name already in use: "+name);
                    return d;
                }
                if (id == null) throw new IllegalArgumentException("No stored world named "+name);
                var initial = new BlockPosition(0,64,0);
                var settings = PluginWorldCatalog.settings(name,seed,spawn == null ? initial : spawn);
                if (!legacy && Files.exists(catalog.directory(settings.id())))
                    throw new IllegalArgumentException("World directory already exists");
                var generator = terrain(id, custom, catalog.version(name, settings.id()));
                var landing = generator instanceof OverworldGenerator g ? g.spawnNear(seed,0,0) : settings.spawn();
                return new Definition(settings.id(),name,seed,id,landing);
            }, d -> activate(d,custom));
        }

        private World activate(Definition d, WorldGenerator custom) throws Exception {
            boolean requiresCustom = d.generator().contains(":");
            if (requiresCustom && custom == null)
                throw new IllegalArgumentException("Missing custom generator for " + d.generator());
            if (!requiresCustom && custom != null)
                throw new IllegalArgumentException("Unexpected custom generator for " + d.generator());
            if (!canonical && !d.generator().equals("VOID") && !requiresCustom)
                throw new IllegalStateException("The canonical palette is required");
            World loaded = find(d.name()).orElse(null);
            if (loaded != null && loaded == owned.get(key(d.name())) && loaded.id().equals(d.id())) {
                if (loaded.generator() instanceof CustomTerrain terrain) {
                    if (custom == null) throw new IllegalStateException("Loaded world requires a custom generator");
                    terrain.bind(custom);
                    generators.add(terrain);
                }
                states.put(key(d.name()),State.READY);
                return loaded;
            }
            World result;
            synchronized (manager) {
                if (find(d.name()).isPresent() || manager.find(d.id()).isPresent() || find(d.id().toString()).isPresent())
                    throw new IllegalArgumentException("Conflicting world name or ID: "+d.name());
                var settings = PluginWorldCatalog.settings(d.name(),d.seed(),d.spawn());
                var version = catalog.version(d.name(), d.id());
                WorldGenerator generator = terrain(d.generator(), custom, version);
                if (custom != null) {
                    var wrapper = new CustomTerrain(custom);
                    wrapper.bind(custom);
                    generator = wrapper;
                }
                var blocks = manager.defaultWorld().blockStates();
                var provider = new DiskWorldProvider(catalog.directory(d.id()),blocks,legacyIds);
                try {
                    result = new World(settings,blocks,provider,generator);
                    result.setRules(manager.defaultWorld().rules());
                    if (catalog.find(d.name()) == null) catalog.add(owner, d, version);
                    manager.register(result);
                    owned.put(key(d.name()),result);
                    if (generator instanceof CustomTerrain wrapper) generators.add(wrapper);
                } catch (Exception error) {
                    provider.close();
                    throw error;
                }
            }
            notifyChange(result,WorldLifecycleEvent.Action.LOAD);
            return result;
        }

        @Override public CompletableFuture<Void> save(World world) {
            return submit(world.name(),world,State.SAVING,() -> {
                requireRegistered(world);
                world.provider().flush();
                return world;
            }, saved -> {
                requireRegistered(saved);
                server.getBuildingStorage(saved).save();
                notifyChange(saved,WorldLifecycleEvent.Action.SAVE);
                return null;
            });
        }

        @Override public CompletableFuture<Void> unload(World world) {
            return submit(world.name(),world,State.CLOSING,() -> {
                checkUnload(world);
                world.provider().flush();
                return world;
            }, target -> {
                synchronized (server.getPlayerManager()) {
                    synchronized (manager) {
                        checkUnload(target);
                        server.getBuildingStorage(target).save();
                        try {
                            manager.unload(target.name(),true);
                        } finally {
                            if (target.closed()) {
                                if (target.generator() instanceof CustomTerrain wrapper) {
                                    wrapper.detach();
                                    generators.remove(wrapper);
                                }
                                owned.remove(key(target.name()),target);
                                server.forgetWorldStorage(target);
                            }
                        }
                    }
                }
                notifyChange(target,WorldLifecycleEvent.Action.UNLOAD);
                return null;
            });
        }

        private void requireRegistered(World world) {
            if (!manager.isRegistered(world) || world.closed()) throw new IllegalStateException("World is not loaded");
        }

        private void checkUnload(World world) {
            requireRegistered(world);
            if (world == manager.defaultWorld()) throw new IllegalStateException("Cannot unload the default world");
            var entry = catalog.find(world.name());
            if (entry == null || !owner.equals(entry.owner()) || owned.get(key(world.name())) != world)
                throw new IllegalStateException("Only the owning plugin can unload this world");
            if (world.hasChunkUsers() || server.getPlayerManager().onlinePlayers().stream().anyMatch(p -> p.world()==world))
                throw new IllegalStateException("World has players, transfers or active chunk users");
        }

        private void notifyChange(World world, WorldLifecycleEvent.Action action) {
            states.put(key(world.name()),world.closed()?State.CLOSED:State.READY);
            server.getEventBus().call(new WorldLifecycleEvent(world,action));
        }

        private <I,T> CompletableFuture<T> submit(String name, World world, State operation, Callable<I> work,
                                                   Finish<I,T> finish) {
            if (!context.isOpen() || (!starting && !server.isRunning()))
                return CompletableFuture.failedFuture(new IllegalStateException("Plugin or server stopped"));
            String key = key(name);
            if (!admission.tryAcquire())
                return CompletableFuture.failedFuture(new RejectedExecutionException("World operation queue full"));
            try {
                states.compute(key,(ignored,old) -> {
                    if (busy(old)) throw new IllegalStateException("Operation already in progress for "+name);
                    return operation;
                });
            } catch (IllegalStateException failure) {
                admission.release();
                return CompletableFuture.failedFuture(failure);
            }
            var result = new CompletableFuture<T>();
            pending.add(result);
            result.whenComplete((value,error) -> {
                pending.remove(result);
                admission.release();
            });
            Runnable start = () -> {
                if (!context.isOpen() || result.isDone()) {
                    states.remove(key,operation);
                    result.cancel(false);
                    return;
                }
                try {
                    if (operation != State.LOADING) {
                        requireRegistered(world);
                        if (operation == State.CLOSING) checkUnload(world);
                        world.saveDirtyChunks();
                    }
                    if (starting) {
                        complete(key,operation,result,finish,work.call(),null);
                    } else {
                        workers.execute(() -> {
                            try {
                                String section = "World " + name + " " + operation;
                                com.jaiden.steorra.core.TimingsProfiler.startSection(section);
                                I value;
                                try { value = work.call(); }
                                finally { com.jaiden.steorra.core.TimingsProfiler.endSection(section); }
                                server.getScheduler().submitSyncTask(() -> complete(key,operation,result,finish,value,null));
                            } catch (Exception | LinkageError failure) {
                                server.getScheduler().submitSyncTask(() -> complete(key,operation,result,finish,null,failure));
                            }
                        });
                    }
                } catch (Exception | LinkageError failure) {
                    complete(key,operation,result,finish,null,failure);
                }
            };
            try {
                if (starting) start.run();
                else server.getScheduler().submitSyncTask(start);
            } catch (RuntimeException failure) {
                states.remove(key,operation);
                result.completeExceptionally(failure);
            }
            return result;
        }

        private <I,T> void complete(String key, State operation, CompletableFuture<T> result,
                                     Finish<I,T> finish, I value, Throwable error) {
            if (!context.isOpen() || result.isDone()) {
                states.remove(key,operation);
                result.cancel(false);
                return;
            }
            if (error == null) {
                try {
                    T answer = finish.apply(value);
                    result.complete(answer);
                    return;
                } catch (Exception | LinkageError failure) { error = failure; }
            }
            states.replace(key,operation,find(key).isPresent() ? State.READY : State.FAILED);
            result.completeExceptionally(error);
        }
    }

    @FunctionalInterface
    private interface Finish<I,T> { T apply(I value) throws Exception; }
}
