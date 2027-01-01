package com.jaiden.steorra.core;

import com.jaiden.steorra.core.gameplay.CombatSettings;
import com.jaiden.steorra.core.admin.*;
import com.jaiden.steorra.core.world.ServerBackup;
import com.jaiden.steorra.core.player.ChunkView;
import com.jaiden.steorra.core.player.PlayerDataStore;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

import com.jaiden.steorra.core.gameplay.BuildingStorage;
import com.jaiden.steorra.core.player.OperatorStore;
import java.io.UncheckedIOException;

import com.jaiden.steorra.api.block.BlockStateRegistry;
import com.jaiden.steorra.api.command.CommandManager;
import com.jaiden.steorra.api.event.EventBus;
import com.jaiden.steorra.api.plugin.PluginManager;
import com.jaiden.steorra.api.plugin.PluginServer;
import com.jaiden.steorra.api.scheduler.Scheduler;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.VanillaBiomeIds;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.WorldManager;
import com.jaiden.steorra.api.world.WorldSettings;
import com.jaiden.steorra.api.world.generator.WorldGenerator;
import com.jaiden.steorra.core.network.RakNetServer;
import com.jaiden.steorra.core.network.NetworkHost;
import com.jaiden.steorra.core.network.bedrock.BedrockSession;
import com.jaiden.steorra.core.network.bedrock.BedrockTransport;
import com.jaiden.steorra.core.network.bedrock.auth.BedrockIdentity;
import com.jaiden.steorra.core.admin.AccessRules;
import com.jaiden.steorra.core.network.NetworkPolicy;
import com.jaiden.steorra.core.network.bedrock.packet.SkinPolicy;
import com.jaiden.steorra.core.network.bedrock.BedrockPlayerTracker;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockBlockRuntimeRegistry;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockVanillaBlockData;
import com.jaiden.steorra.core.network.bedrock.world.BedrockChunkPreparation;
import com.jaiden.steorra.core.network.NetherNetProvider;
import com.jaiden.steorra.core.player.PlayerManager;
import com.jaiden.steorra.core.world.ChunkStorageException;
import com.jaiden.steorra.core.world.DiskWorldProvider;
import com.jaiden.steorra.core.world.LegacyBlockIds;
import com.jaiden.steorra.core.world.WorldEngine;
import com.jaiden.steorra.core.world.ManagedTerrain;
import com.jaiden.steorra.core.world.MemoryWorldProvider;
import com.jaiden.steorra.core.world.generator.FlatWorldGenerator;
import com.jaiden.steorra.core.world.generator.OverworldGenerator;
import com.jaiden.steorra.core.world.generator.SurvivalFlatWorldGenerator;
import com.jaiden.steorra.core.world.generator.VoidWorldGenerator;
import org.yaml.snakeyaml.Yaml;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Map;
import java.util.Scanner;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;

public class Server {
    private static final AtomicReference<Server> INSTANCE = new AtomicReference<>();
    private static final int TICKS_PER_SECOND = 20;
    private static final int MAX_PRELOADED_SPAWN_RADIUS = 4;
    private static final long TICK_INTERVAL_NS = 1_000_000_000L / TICKS_PER_SECOND;
    public static final String VERSION = implementationVersion();

    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicLong tickCount = new AtomicLong();
    private Thread tickThread;
    private AdminConfig admin = AdminConfig.read(Map.of());
    private RunGuard guard;
    private ServerLog log;
    private ServerConsole console;
    private ServerBackup backups;
    private final AtomicBoolean backupRequested = new AtomicBoolean();
    private final AtomicBoolean restart = new AtomicBoolean();
    private final CountDownLatch stopped = new CountDownLatch(1);
    private volatile int exitCode = 1;
    private volatile boolean failed;
    private volatile long lastTickDurationNs = TICK_INTERVAL_NS;
    private volatile long startTimeMillis = System.currentTimeMillis();

    private static final int TPS_WINDOW_SIZE = 100;
    private final Object tickMetricsLock = new Object();
    private final long[] recentTickDurationsNs = new long[TPS_WINDOW_SIZE];
    private final long[] recentTickStartsNs = new long[TPS_WINDOW_SIZE];
    private int recentTickIndex = 0;
    private int recentTickCount = 0;

    private static final double MAX_LAG_RATIO = 2.0;
    private volatile boolean debugMode = false;
    private String timingsViewerUrl = PasteUploader.DEFAULT_VIEWER;

    public String getTimingsViewerUrl() {
        return timingsViewerUrl;
    }

    private BlockStateRegistry blockStateRegistry;
    private LegacyBlockIds legacyIds;
    private BedrockBlockRuntimeRegistry bedrockBlockRuntimeRegistry;
    private BedrockChunkPreparation chunkPreparation;
    private volatile boolean canonicalBlockPalette;
    private WorldManager worldManager;
    private com.jaiden.steorra.core.world.PluginWorldCoordinator lifecycle;
    private final java.util.concurrent.ThreadPoolExecutor storageWriter = new java.util.concurrent.ThreadPoolExecutor(
            1, 1, 0L, java.util.concurrent.TimeUnit.SECONDS, new java.util.concurrent.ArrayBlockingQueue<>(32),
            Thread.ofPlatform().daemon(true).name("Steorra-Storage-Writer").factory());

    public String worldQueueStatus() {
        return "storage queued=" + storageWriter.getQueue().size()
                + " active=" + storageWriter.getActiveCount() + (lifecycle == null ? "" : lifecycle.status());
    }
    private java.util.List<?> additionalWorlds = java.util.List.of();
    private final java.util.Set<World> managedWorlds = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private WorldEngine worldEngine = new WorldEngine(Map.of());
    private volatile String worldName = "world";
    private volatile long worldSeed = 0L;
    private volatile String worldGenerator = "flat";
    private volatile int worldSurfaceY = 63;
    private volatile int worldSpawnX = 0;
    private volatile int worldSpawnY = 65;
    private volatile int worldSpawnZ = 0;
    private volatile int maxChunkRadius = 4;
    private volatile boolean worldPersistent = true;
    private volatile CombatSettings combatSettings = CombatSettings.read(Map.of());
    private volatile boolean pvpEnabled = true;
    private volatile boolean keepInventory = true;
    private volatile boolean naturalPassiveMobSpawns = true;
    private volatile boolean naturalHostileMobSpawns = true;
    private Integer worldGameMode;
    private volatile int autosaveIntervalSeconds = 60;
    private BuildingStorage buildingStorage;
    private final com.jaiden.steorra.api.item.ItemDropTables itemDropTables =
            new com.jaiden.steorra.api.item.ItemDropTables();
    private final java.util.concurrent.ConcurrentMap<World, BuildingStorage> worldStorage =
            new java.util.concurrent.ConcurrentHashMap<>();

    public BuildingStorage getBuildingStorage() {
        return buildingStorage;
    }
    public void forgetWorldStorage(World world) {
        if (!world.closed()) throw new IllegalStateException("World is still open");
        worldStorage.remove(world);
    }

    public BuildingStorage getBuildingStorage(World world) {
        if (world == null || world.closed() || worldManager == null
                || !worldManager.isRegistered(world)) return null;
        return worldStorage.computeIfAbsent(world, key -> {
            String directory = managedWorlds.contains(key)
                    ? validateWorldName(key.name()) : key.id().toString();
            var data = Path.of("worlds", directory, "building-storage.dat");
            var created = new BuildingStorage(key, worldPersistent || key.provider() instanceof DiskWorldProvider ? data : null);
            if (eventBus != null) created.setEventBus(eventBus);
            created.setExplosionDamageListener(bedrockPlayers::applyExplosion);
            created.setSpawnerHandler(bedrockPlayers);
            created.setDropTables(itemDropTables);
            return created;
        });
    }
    private volatile int chunkUnloadDelaySeconds = 30;
    private Scheduler scheduler;
    private PluginManager pluginManager;
    private EventBus eventBus;
    private CommandManager commandManager;
    private PlayerManager playerManager;
    private OperatorStore operatorStore;
    private final BedrockPlayerTracker bedrockPlayers = new BedrockPlayerTracker();
    private com.jaiden.steorra.core.network.bedrock.NativeItemPack nativeItemPack;

    private RakNetServer rakNetServer;
    private volatile int rakNetPort = 19132;
    private AccessRules access = AccessRules.from(Map.of());
    public AccessRules accessRules() { return access; }

    private final NetworkHost networkHost = new NetworkHost() {
        @Override public BedrockSession open(BedrockTransport transport, NetworkPolicy policy) {
            return new BedrockSession(transport, policy);
        }
        @Override public String denial(BedrockIdentity identity) { return access.denial(identity); }
        @Override public String name() { return "Steorra " + VERSION; }
        @Override public int online(int connected) { return playerManager.onlineCount(); }
        @Override public void startSection(String name) { TimingsProfiler.startSection(name); }
        @Override public void endSection(String name) { TimingsProfiler.endSection(name); }
    };
    private NetworkPolicy networkPolicy = new NetworkPolicy(Map.of(), networkHost);
    private NetherNetProvider.Listener netherNetServer;
    private boolean netherNetEnabled;
    private int netherNetSignalingPort = 19132;
    private int netherNetWebRtcPort = 19133;
    private String netherNetAdvertisedAddress = "";

    public void start(String[] args) {
        Server current = INSTANCE.get();
        if (current != this && !INSTANCE.compareAndSet(null, this)) {
            throw new IllegalStateException("Another server instance is already active");
        }
        startTimeMillis = System.currentTimeMillis();
        boolean networkStarted = false;
        try (var loader = Executors.newThreadPerTaskExecutor(Thread.ofPlatform().name("Steorra-Startup-", 1).factory())) {
            guard = new RunGuard(Path.of("."));
            var palette = CompletableFuture.supplyAsync(BedrockVanillaBlockData::load, loader);
            loadConfig();
            log = new ServerLog(Path.of("logs"), admin.logMiB() * 1024L * 1024, admin.archives());
            console = new ServerConsole(log);
            console.banner();
            log.detail("[INFO] " + BuildInfo.summary());
            logConfiguration();
            var netherNet = CompletableFuture.supplyAsync(this::prepareNetherNet, loader);
            backups = new ServerBackup(Path.of("."), admin.keep(), admin.backupMinutes());
            if (guard.crashed()) logWarn("Unclean shutdown detected. Checking interrupted player saves and loading committed regions.");
            PlayerDataStore.prepare(Path.of("playerdata"), guard.crashed(), admin.migratePlayers());
            access.open(Path.of("data", "access.properties"));
            SkinPolicy.initialize();
            initModules(palette.join());
            initWorld();
            initAPI();
            initRakNetServer();
            initNetherNetServer(netherNet.join());
            networkStarted = true;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            if (!networkStarted) closeNetwork();
        }
        console.row("Access", (access.enabled() ? "Whitelist on" : "Whitelist off")
                + "  /  PvP " + (pvpEnabled ? "on" : "off") + "  /  "
                + (worldGameMode == null ? "Saved mode" : worldGameMode == 1 ? "Creative" : "Survival"));
        if (access.enabled() && access.list("allow.").isEmpty())
            logInfo("Allow a player from the console with whitelist add xuid:<number>");
        console.row("RakNet", "active  /  UDP " + rakNetPort + "  /  " + networkPolicy.maxPlayers() + " slots");
        String netherNetStatus = netherNetServer == null ? "unavailable" : "active";
        console.row("NetherNet", netherNetEnabled
                ? netherNetStatus + "  /  TCP " + netherNetSignalingPort + "  /  UDP " + netherNetWebRtcPort
                : "disabled");

        running.set(true);
        tickThread = new Thread(this::runTickLoop, "Server-Tick-Thread");
        tickThread.setDaemon(true);
        tickThread.setUncaughtExceptionHandler((thread, error) -> {
            failed = true;
            error.printStackTrace();
            Thread.ofPlatform().daemon(false).name("Steorra-Failure").start(this::stop);
        });
        guard.watch(tickThread, admin.watchdogSeconds());
        tickThread.start();

        if (Boolean.getBoolean("steorra.launcher") ||
                System.getProperty("java.class.path", "").replace(java.io.File.separatorChar, '/').startsWith(".steorra-launcher/"))
            log.display("[INFO] Steorra Server started!");
        console.ready(getUptimeMillis());

        Thread consoleThread = new Thread(this::runConsole, "Server-Console-Thread");
        consoleThread.setDaemon(true);
        consoleThread.start();
    }

    public static Server getInstance() {
        return INSTANCE.get();
    }

    private void loadConfig() {
        File configFile = new File("steorra.yml");
        if (!configFile.exists()) {
            try (InputStream input = Server.class.getResourceAsStream("/steorra.yml")) {
                if (input == null) throw new IllegalStateException("Packaged steorra.yml is missing");
                Files.copy(input, configFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                logInfo("Created default steorra.yml");
            } catch (IOException exception) {
                throw new IllegalStateException("Failed to create steorra.yml", exception);
            }
        }

        var options = new org.yaml.snakeyaml.LoaderOptions();
        options.setAllowDuplicateKeys(false);
        Yaml yaml = new Yaml(new org.yaml.snakeyaml.constructor.SafeConstructor(options));
        try (FileInputStream fis = new FileInputStream(configFile)) {
            Object loaded = yaml.load(fis);
            if (!(loaded instanceof Map<?, ?> config)) throw new IllegalArgumentException("steorra.yml must be a mapping");
            if (config.containsKey("administration")) admin = AdminConfig.read(config.get("administration"));
            if (config.containsKey("network") && !(config.get("network") instanceof Map<?, ?>))
                throw new IllegalArgumentException("network must be a mapping");
            if (config.get("network") instanceof Map<?, ?> network) {
                access = AccessRules.from(network);
                networkPolicy = new NetworkPolicy(network, networkHost);
            }
            debugMode = booleanValue(config.get("debugMode"), false);
            timingsViewerUrl = PasteUploader.viewerBase(stringValue(config.get("timings-viewer-url"), PasteUploader.DEFAULT_VIEWER));
            if (config.get("combat") instanceof Map<?, ?> combat) combatSettings = CombatSettings.read(combat);
            rakNetPort = intValue(config.get("raknet-port"), 19132);
            if (rakNetPort < 1 || rakNetPort > 65535) throw new IllegalArgumentException("Invalid raknet-port");
            netherNetSignalingPort = rakNetPort;
            if (config.get("nethernet") instanceof Map<?, ?> netherNet) {
                netherNetEnabled = booleanValue(netherNet.get("enabled"), false);
                netherNetSignalingPort = intValue(netherNet.get("signaling-port"), rakNetPort);
                netherNetWebRtcPort = intValue(netherNet.get("webrtc-port"), 19133);
                netherNetAdvertisedAddress = stringValue(netherNet.get("advertised-address"), "");
            }
            maxChunkRadius = clamp(intValue(config.get("view-distance"), 4), 1, ChunkView.MAX_RADIUS);

            Object worldValue = config.get("world");
            if (worldValue instanceof Map<?, ?> world) {
                worldEngine = new WorldEngine(world);
                if (world.containsKey("additional-worlds")) {
                    if (!(world.get("additional-worlds") instanceof java.util.List<?> extras))
                        throw new IllegalArgumentException("world.additional-worlds must be a list");
                    additionalWorlds = extras;
                }
                worldName = validateWorldName(stringValue(world.get("name"), "world"));
                worldSeed = longValue(world.get("seed"), 0L);
                worldGenerator = stringValue(world.get("generator"), "flat").toLowerCase(Locale.ROOT);
                worldGameMode = switch (stringValue(world.get("game-mode"), "saved").toLowerCase(Locale.ROOT)) {
                    case "saved" -> null;
                    case "survival" -> 0;
                    case "creative" -> 1;
                    default -> throw new IllegalArgumentException("world.game-mode must be saved, survival, or creative");
                };
                worldSurfaceY = intValue(world.get("surface-y"), 63);
                worldPersistent = booleanValue(world.get("persistent"), true);
                pvpEnabled = booleanValue(world.get("pvp"), true);
                keepInventory = booleanValue(world.get("keep-inventory"), true);
                naturalPassiveMobSpawns = booleanValue(world.get("passive-mob-spawning"), true);
                naturalHostileMobSpawns = booleanValue(world.get("hostile-mob-spawning"), true);
                autosaveIntervalSeconds = clamp(
                        intValue(world.get("autosave-interval-seconds"), 60), 10, 3600);
                chunkUnloadDelaySeconds = clamp(
                        intValue(world.get("chunk-unload-delay-seconds"), 30), 5, 3600);

                Object spawnValue = world.get("spawn");
                if (spawnValue instanceof Map<?, ?> spawn) {
                    worldSpawnX = intValue(spawn.get("x"), 0);
                    worldSpawnY = intValue(spawn.get("y"), 65);
                    worldSpawnZ = intValue(spawn.get("z"), 0);
                }
            }
        } catch (IOException | RuntimeException exception) {
            throw new IllegalStateException("Failed to read steorra.yml", exception);
        }

    }

    private void logConfiguration() {
        logInfo("Debug mode: " + (debugMode ? "ENABLED" : "DISABLED"));
        logInfo("RakNet server port: " + rakNetPort);
        logInfo("Configured world: " + worldName + " (generator=" + worldGenerator + ", seed=" + worldSeed + ")");
        logInfo("World persistence: " + (worldPersistent ? "ENABLED" : "DISABLED")
                + " (autosave=" + autosaveIntervalSeconds + "s, unload=" + chunkUnloadDelaySeconds + "s)");
        logInfo("Maximum chunk radius: " + maxChunkRadius);
    }

    private static boolean booleanValue(Object value, boolean fallback) {
        return value == null ? fallback : Boolean.parseBoolean(value.toString());
    }

    private static int intValue(Object value, int fallback) {
        if (value == null) return fallback;
        if (value instanceof Number number) return number.intValue();
        return Integer.parseInt(value.toString());
    }

    private static long longValue(Object value, long fallback) {
        if (value == null) return fallback;
        if (value instanceof Number number) return number.longValue();
        return Long.parseLong(value.toString());
    }

    private static String stringValue(Object value, String fallback) {
        return value == null ? fallback : value.toString();
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static String validateWorldName(String name) {
        if (!name.matches("[A-Za-z0-9._-]{1,64}") || name.equals(".") || name.equals("..")) {
            throw new IllegalArgumentException("World name may only contain letters, numbers, dot, underscore and dash");
        }
        return name;
    }

    public AdminConfig adminSettings() { return admin; }

    public String requestBackup() {
        if (!running.get()) return "Server stopping";
        if (backups.busy()) return "Backup already running";
        if (!backupRequested.compareAndSet(false, true)) return "Backup already requested";
        return "Backup requested";
    }

    public String backupStatus() { return backupRequested.get() ? "Backup pending" : backups.status(); }

    private void checkpoint() {
        worldManager.saveDirtyChunks();
        playerManager.saveAll();
        saveWorldGameplay(true);
        playerManager.flush();
        for (var world : worldManager.worlds()) world.provider().flush();
    }

    public void requestRestart() {
        if (!running.get() || !restart.compareAndSet(false, true)) return;
        bedrockPlayers.broadcast("Server restarting. Please reconnect shortly.");
        Thread.ofPlatform().daemon(false).name("Steorra-Restart").start(this::stop);
    }

    private void initModules(BedrockVanillaBlockData.LoadedBlockData blockData) {
        logInfo("Initializing core modules...");
        Path bedrockDataDirectory = BedrockVanillaBlockData.ensureExternalDataDirectory();
        Path palettePath = BedrockVanillaBlockData.externalPalettePath();
        String paletteVersion = BedrockVanillaBlockData.PALETTE_VERSION;
        logInfo("Bedrock data directory: " + bedrockDataDirectory);
        logInfo("Bedrock " + paletteVersion + " palette path: " + palettePath);

        this.blockStateRegistry = blockData.blockStates();
        this.legacyIds = new LegacyBlockIds(blockStateRegistry);
        this.bedrockBlockRuntimeRegistry = blockData.runtimeIds();
        this.chunkPreparation = new BedrockChunkPreparation(bedrockBlockRuntimeRegistry);
        this.canonicalBlockPalette = blockData.canonical();
        if (canonicalBlockPalette) {
            logInfo("Loaded Minecraft " + paletteVersion + " block palette: " + blockStateRegistry.typeCount()
                    + " types / " + blockStateRegistry.stateCount() + " semantic states / "
                    + blockData.runtimeStateCount() + " runtime states");
        } else {
            logWarn("Canonical " + paletteVersion + " block palette is missing; using semantic bootstrap registry.");
            logWarn("Place canonical_block_states.nbt here: " + palettePath);
            logWarn("Non-air chunk networking remains disabled until that file is installed.");
        }
    }

    private World openOverworld(String worldName, String worldGenerator, long worldSeed, int worldSurfaceY,
                                int worldSpawnX, int worldSpawnY, int worldSpawnZ) {
        Path worldDirectory = Path.of("worlds", worldName);
        var configured = worldGenerator.equals("overworld")
                ? new ManagedTerrain(worldGenerator, worldSurfaceY, worldSeed, OverworldGenerator.Version.STRUCTURES)
                : new ManagedTerrain(worldGenerator, worldSurfaceY);
        if (worldPersistent && Files.notExists(worldDirectory) && worldGenerator.equals("overworld")
                && !canonicalBlockPalette) {
            throw new IllegalStateException("The Overworld generator requires the canonical block palette.");
        }
        var storedTerrain = worldPersistent ? ManagedTerrain.loadOrCreate(worldDirectory, configured)
                : java.util.Optional.<ManagedTerrain>empty();
        var terrain = storedTerrain.orElse(configured);
        if (!terrain.equals(configured)) logInfo("Using the saved terrain preset for '" + worldName + "'");
        WorldGenerator generator = switch (terrain.generator()) {
            case "void" -> new VoidWorldGenerator();
            case "overworld" -> {
                if (worldPersistent && storedTerrain.isEmpty()) {
                    throw new IllegalStateException("Choose a new world name for the Overworld preset. '"
                            + worldName + "' has no saved terrain profile.");
                }
                if (!canonicalBlockPalette) {
                    throw new IllegalStateException("The Overworld generator requires the canonical block palette.");
                }
                yield new OverworldGenerator(terrain.surfaceY(), terrain.overworldVersion());
            }
            case "flat", "survival-flat" -> {
                if (!canonicalBlockPalette) {
                    if (storedTerrain.isPresent()) {
                        throw new IllegalStateException("Managed flat terrain requires the canonical block palette.");
                    }
                    logWarn("Flat world requested but canonical block runtime palette is unavailable; "
                            + "using a temporary void generator until the palette is installed.");
                    yield new VoidWorldGenerator();
                }
                yield terrain.generator().equals("survival-flat") ? new SurvivalFlatWorldGenerator(terrain.surfaceY())
                        : new FlatWorldGenerator(terrain.surfaceY());
            }
            default -> throw new IllegalArgumentException("Unknown world generator '" + worldGenerator + "'");
        };
        if (worldPersistent && storedTerrain.isEmpty() && !generator.saveUnmodifiedChunks()) {
            WorldGenerator selected = generator;
            generator = selected::generate;
        }

        long seed = terrain.seed() == null ? worldSeed : terrain.seed();
        BlockPosition spawn = generator instanceof OverworldGenerator overworld
                ? overworld.spawnNear(seed, worldSpawnX, worldSpawnZ)
                : new BlockPosition(worldSpawnX, worldSpawnY, worldSpawnZ);
        WorldSettings settings = WorldSettings.overworld(
                worldName,
                seed,
                VanillaBiomeIds.PLAINS,
                spawn
        );
        var provider = worldPersistent
                ? new DiskWorldProvider(worldDirectory, blockStateRegistry,
                        legacyIds)
                : new MemoryWorldProvider();
        return new World(settings, blockStateRegistry, provider, generator);
    }

    private void initWorld() {
        logInfo("Initializing world manager...");
        this.worldManager = new WorldManager();

        World world = openOverworld(worldName, worldGenerator, worldSeed, worldSurfaceY, worldSpawnX, worldSpawnY, worldSpawnZ);
        Path worldDirectory = Path.of("worlds", worldName);
        worldManager.register(world);
        worldManager.setDefaultWorld(world);
        worldEngine.initialize(worldManager, worldPersistent, canonicalBlockPalette, legacyIds);
        for (Object entry : additionalWorlds) {
            if (!(entry instanceof Map<?, ?> options) || !(options.get("name") instanceof String name))
                throw new IllegalArgumentException("Each additional world needs a name");
            validateWorldName(name);
            if (worldManager.worlds().stream().anyMatch(existing -> existing.name().equalsIgnoreCase(name)))
                throw new IllegalArgumentException("Duplicate world name " + name);
            var pos = options.get("spawn") instanceof Map<?, ?> spawn ? spawn : Map.of();
            String generator = stringValue(options.get("generator"), "overworld").toLowerCase(Locale.ROOT);
            int surface = intValue(options.get("surface-y"), 63);
            World extra = openOverworld(name, generator, longValue(options.get("seed"), worldSeed), surface,
                    intValue(pos.get("x"), 0), intValue(pos.get("y"), surface + 1), intValue(pos.get("z"), 0));
            extra.setRules(world.rules());
            extra.setWeather(world.weather(), 12000);
            worldManager.register(extra);
        }
        managedWorlds.addAll(worldManager.worlds());
        for (World loaded : worldManager.worlds()) {
            int generated = worldEngine.pregenerate(loaded);
            logInfo("World " + loaded.name() + " dimension=" + loaded.settings().dimensionId()
                    + " pregenerated=" + generated + " border=" + loaded.rules().borderRadius());
        }
        for (World loaded : worldManager.worlds()) {
            if (loaded != world) getBuildingStorage(loaded);
        }
        buildingStorage = new BuildingStorage(world,
                worldPersistent ? worldDirectory.resolve("building-storage.dat") : null);
        worldStorage.put(world, buildingStorage);
        buildingStorage.setDropTables(itemDropTables);
        if (worldPersistent) {
            try {
                bedrockPlayers.loadRaisedCows(world, worldDirectory.resolve("raised-cows.dat"));
            } catch (UncheckedIOException exception) {
                logWarn(exception.getMessage());
            }
        }

        int spawnChunkX = Math.floorDiv(world.spawn().x(), 16);
        int spawnChunkZ = Math.floorDiv(world.spawn().z(), 16);
        int preloaded = 0;
        if (worldPersistent) {
            preloaded = preloadSpawnChunks(world, Math.min(maxChunkRadius, MAX_PRELOADED_SPAWN_RADIUS));
            logInfo("Preloaded " + preloaded + " spawn chunks for '" + world.name() + "'");
        }
        if (!worldPersistent) world.chunk(spawnChunkX, spawnChunkZ);
        logInfo("Loaded world '" + world.name() + "' at spawn " + world.spawn()
                + " using " + world.generator().getClass().getSimpleName());
        String terrain = world.generator().getClass().getSimpleName().replaceFirst("(World)?Generator$", "");
        console.row("World", world.name() + "  /  " + terrain + "  /  "
                + (worldPersistent ? preloaded + " spawn chunks" : "temporary"));
        console.row("Settings", maxChunkRadius + " chunk radius  /  "
                + (worldPersistent && autosaveIntervalSeconds > 0 ? "autosave every " + autosaveIntervalSeconds + "s" : "autosave off"));
    }

    int preloadSpawnChunks(World world, int radius) {
        int centerX = Math.floorDiv(world.spawn().x(), 16);
        int centerZ = Math.floorDiv(world.spawn().z(), 16);
        int count = 0;
        for (int x = centerX - radius; x <= centerX + radius; x++) {
            for (int z = centerZ - radius; z <= centerZ + radius; z++) {
                try {
                    if (world.generator().saveUnmodifiedChunks()) {
                        if (world.loadChunk(x, z).isEmpty()) continue;
                    } else {
                        world.chunk(x, z);
                    }
                    world.retainChunk(x, z);
                    count++;
                } catch (ChunkStorageException exception) {
                    logWarn("Could not preload spawn chunk " + x + "," + z + ": " + exception.getMessage());
                }
            }
        }
        return count;
    }

    private void initAPI() {
        logInfo("Initializing API subsystems...");
        this.scheduler = new Scheduler();
        this.eventBus = new EventBus();
        for (var storage : worldStorage.values()) storage.setEventBus(eventBus);
        if (buildingStorage != null) buildingStorage.setExplosionDamageListener(bedrockPlayers::applyExplosion);
        if (buildingStorage != null) buildingStorage.setSpawnerHandler(bedrockPlayers);
        bedrockPlayers.setEventBus(eventBus);
        this.commandManager = new CommandManager();
        this.commandManager.init();
        com.jaiden.steorra.core.network.NetworkCommands.register(this, commandManager);
        new AdminCommands(this).register();
        this.playerManager = new PlayerManager(Path.of("playerdata"), worldManager, this::getBuildingStorage);
        this.operatorStore = new OperatorStore(Path.of("data", "operators.tsv"));
        lifecycle = new com.jaiden.steorra.core.world.PluginWorldCoordinator(this, canonicalBlockPalette, legacyIds);
        this.pluginManager = new PluginManager(scheduler, eventBus, commandManager,
                new PluginServer(playerManager, worldManager, bedrockPlayers::broadcast,
                        bedrockPlayers::refreshCommands,
                        (world, position, entityType) -> {
                            var storage = getBuildingStorage(world);
                            return storage != null && storage.configureSpawner(position, entityType);
                        },
                        bedrockPlayers::transferPlayer, itemDropTables, bedrockPlayers::giveItem,
                        bedrockPlayers::sendMessage, bedrockPlayers::teleport, bedrockPlayers::setSidebar,
                        bedrockPlayers::setNameTags, bedrockPlayers, lifecycle::bind));
        File pluginFolder = new File("plugins");
        pluginManager.init(pluginFolder, line -> {
            if (debugMode || running.get() && line.startsWith("[INFO]")) System.out.println(line);
            else log.detail(line);
        });
        var plugins = pluginManager.getPlugins();
        String names = plugins.stream().limit(3).map(plugin -> plugin.getMeta().getName() + " v"
                + plugin.getMeta().getVersion()).collect(java.util.stream.Collectors.joining(", "));
        console.row("Plugins", plugins.isEmpty() ? "None" : names + (plugins.size() > 3 ? " +" + (plugins.size() - 3) : ""));
        lifecycle.started();
        com.jaiden.steorra.api.item.NativeItemRegistry.global().freeze();
        if (!com.jaiden.steorra.api.item.NativeItemRegistry.global().entries().isEmpty()) {
            nativeItemPack = new com.jaiden.steorra.core.network.bedrock.NativeItemPack(
                    com.jaiden.steorra.api.item.NativeItemRegistry.global());
            try {
                Path output = Path.of("generated-packs", "steorra-custom-items.mcpack");
                Files.createDirectories(output.getParent());
                Files.write(output, nativeItemPack.bytes());
                logInfo("Generated native item resource pack: " + output);
            } catch (java.io.IOException exception) {
                logWarn("Could not write generated item pack: " + exception.getMessage());
            }
        }
    }

    private void initRakNetServer() {
        try {
            rakNetServer = new RakNetServer(rakNetPort, networkPolicy);
            logInfo("RakNet server listening on port " + rakNetPort);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while starting RakNet server", exception);
        } catch (Exception exception) {
            throw new IllegalStateException("Failed to start RakNet server on port " + rakNetPort, exception);
        }
    }

    static long windowsSleepMillis(long nanos) {
        long millis = Math.ceilDiv(nanos, 1_000_000L);
        return millis % 10 == 0 ? millis - 1 : millis;
    }

    private static void sleepWindowsTick(long remaining) {
        try {
            Thread.sleep(windowsSleepMillis(remaining));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private void runTickLoop() {
        java.util.function.LongConsumer pause = System.getProperty("os.name", "").startsWith("Windows")
                ? Server::sleepWindowsTick : LockSupport::parkNanos;
        long nextTickTime = System.nanoTime();
        int consecutiveFailures = 0;

        while (running.get()) {
            guard.pulse();
            long tickStart = System.nanoTime();

            try {
                tick();
                consecutiveFailures = 0;
            } catch (RuntimeException | LinkageError | AssertionError failure) {
                if (++consecutiveFailures >= 3) throw failure;
                System.err.println("[Server] Tick " + tickCount.get() + " failed");
                failure.printStackTrace(System.err);
            } finally {
                TimingsProfiler.endSection("Tick");
            }

            long tickDuration = System.nanoTime() - tickStart;
            lastTickDurationNs = tickDuration;
            recordTickDuration(tickStart, tickDuration);
            TimingsProfiler.recordTick(tickDuration);

            nextTickTime += TICK_INTERVAL_NS;
            long sleepNs = nextTickTime - System.nanoTime();

            if (sleepNs > 0) {
                waitForTick(nextTickTime, System::nanoTime, pause);
            } else {
                double lagRatio = -sleepNs / (double) TICK_INTERVAL_NS;
                if (lagRatio > MAX_LAG_RATIO) {
                    logWarn(String.format("Server overloaded! Lag ratio: %.2fx", lagRatio));
                    nextTickTime = System.nanoTime();
                }
            }

            long currentTick = tickCount.get();
            if (currentTick % TICKS_PER_SECOND == 0 && debugMode) {
                double avgTickMs = lastTickDurationNs / 1_000_000.0;
                logDebug(String.format(Locale.ROOT, "TPS: %.2f | Tick #%d | Last Tick: %.3f ms",
                        getTps(), currentTick, avgTickMs));
            }
        }
    }

    static void waitForTick(long deadline, java.util.function.LongSupplier clock,
                            java.util.function.LongConsumer park) {
        boolean interrupted = false;
        long remaining;
        while ((remaining = deadline - clock.getAsLong()) > 0) {
            park.accept(remaining);
            interrupted |= Thread.interrupted();
        }
        if (interrupted) Thread.currentThread().interrupt();
    }

    private void tick() {
        long currentTick = tickCount.incrementAndGet();
        TimingsProfiler.startSection("Tick");

        if (chunkPreparation != null) chunkPreparation.beginTick();
        TimingsProfiler.startSection("Scheduler");
        scheduler.tick();
        TimingsProfiler.endSection("Scheduler");

        TimingsProfiler.startSection("EventBus");
        eventBus.fireTickEvent();
        TimingsProfiler.endSection("EventBus");

        TimingsProfiler.startSection("BlockUpdates");
        try {
            for (World world : worldManager.worlds()) {
                world.tickEnvironment();
                var storage = getBuildingStorage(world);
                if (storage != null) {
                    storage.tickBlocks();
                    storage.tickFurnaces();
                    storage.tickHoppers(currentTick);
                    if (storage.hasExperience()) bedrockPlayers.tickExperience(storage, playerManager.onlinePlayers());
                }
            }
            if (currentTick % (5L * TICKS_PER_SECOND) == 0) bedrockPlayers.syncWorldTime();
        } finally {
            TimingsProfiler.endSection("BlockUpdates");
        }

        bedrockPlayers.tickHazards();
        bedrockPlayers.tickProjectiles();
        bedrockPlayers.streamChunks();
        TimingsProfiler.startSection("Mobs");
        try {
            bedrockPlayers.tickMobs(currentTick, naturalPassiveMobSpawns, naturalHostileMobSpawns);
        } finally {
            TimingsProfiler.endSection("Mobs");
        }

        TimingsProfiler.startSection("Plugins");
        try {
            pluginManager.tickPlugins();
        } finally {
            TimingsProfiler.endSection("Plugins");
        }

        TimingsProfiler.startSection("WorldMaintenance");
        try {
            boolean scan = currentTick % TICKS_PER_SECOND == 0;
            boolean autosave = currentTick % (autosaveIntervalSeconds * (long) TICKS_PER_SECOND) == 0;
            worldManager.tickMaintenance(chunkUnloadDelaySeconds * 1_000_000_000L, scan, autosave);
            if (scan) {
                long now = System.currentTimeMillis();
                for (var storage : worldStorage.values()) storage.maintainDrops(now);
            }
            if (autosave) {
                playerManager.saveAll();
                saveWorldGameplay();
            }
        } finally {
            TimingsProfiler.endSection("WorldMaintenance");
        }

        if (backupRequested.getAndSet(false) || backups.due()) {
            TimingsProfiler.startSection("Backup checkpoint");
            try { backups.start(this::checkpoint); }
            finally { TimingsProfiler.endSection("Backup checkpoint"); }
        }
    }

    void recordTickDuration(long tickStartNs, long durationNs) {
        synchronized (tickMetricsLock) {
            recentTickDurationsNs[recentTickIndex] = durationNs;
            recentTickStartsNs[recentTickIndex] = tickStartNs;
            recentTickIndex = (recentTickIndex + 1) % TPS_WINDOW_SIZE;
            if (recentTickCount < TPS_WINDOW_SIZE) recentTickCount++;
        }
    }

    private NetherNetProvider.Prepared prepareNetherNet() {
        if (!netherNetEnabled) return null;
        if (netherNetSignalingPort < 1 || netherNetSignalingPort > 65535
                || netherNetWebRtcPort < 1 || netherNetWebRtcPort > 65535 || netherNetWebRtcPort == rakNetPort) {
            logWarn("NetherNet could not start. Use valid signaling and WebRTC ports and a separate UDP port from RakNet.");
            return null;
        }
        try {
            var provider = java.util.ServiceLoader.load(NetherNetProvider.class).findFirst();
            if (provider.isEmpty()) {
                logWarn("NetherNet requested but provider is absent. Build with -Pnethernet to enable it.");
                return null;
            }
            return provider.get().prepare(Path.of("data", "nethernet", "identity.pem"));
        } catch (Exception | LinkageError exception) {
            logWarn("NetherNet could not start: " + exception);
            return null;
        }
    }

    private void initNetherNetServer(NetherNetProvider.Prepared prepared) {
        if (prepared == null) return;
        try {
            netherNetServer = prepared.bind(netherNetSignalingPort, netherNetWebRtcPort,
                    netherNetAdvertisedAddress,
                    worldName, playerManager::onlineCount, networkPolicy);
            logInfo("NetherNet listening on TCP " + netherNetSignalingPort + " and UDP " + netherNetWebRtcPort);
        } catch (Exception | LinkageError exception) {
            logWarn("NetherNet could not start: " + exception);
        }
    }

    public boolean isRunning() { return running.get(); }

    public synchronized void stop() {
        if (!running.compareAndSet(true, false)) return;
        try {
            shutdown();
            if (!failed) {
                guard.clean();
                exitCode = restart.get() ? 42 : 0;
            }
        } catch (Exception failure) {
            failure.printStackTrace();
        } finally {
            try { guard.close(); } catch (IOException e) { e.printStackTrace(); }
            try { log.close(); } catch (IOException e) { e.printStackTrace(); }
            stopped.countDown();
        }
    }

    private void closeNetwork() {
        if (netherNetServer != null) cleanup(netherNetServer::close);
        if (rakNetServer != null) cleanup(rakNetServer::close);
    }

    private void shutdown() {
        console.status("STOP", "Saving worlds and player data...");

        try {
            if (tickThread != null && tickThread != Thread.currentThread()) tickThread.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        cleanup(networkPolicy::drain);
        closeNetwork();
        cleanup(backups::close);
        if (chunkPreparation != null) cleanup(chunkPreparation::close);
        if (pluginManager != null) cleanup(pluginManager::disableAll);
        if (lifecycle != null) cleanup(lifecycle::close);
        cleanup(storageWriter::close);
        if (eventBus != null) cleanup(eventBus::clear);
        if (playerManager != null) cleanup(playerManager::close);
        cleanup(() -> saveWorldGameplay(true));
        if (worldManager != null) cleanup(worldManager::close);
        if (scheduler != null) cleanup(scheduler::shutdown);
        cleanup(() -> {
            if (debugMode) TimingsProfiler.printSummary();
            else log.detail(TimingsProfiler.buildReport());
        });
        INSTANCE.compareAndSet(this, null);
        console.status("STOP", "Steorra Server stopped.");
    }

    private void cleanup(Runnable action) {
        try { action.run(); }
        catch (RuntimeException failure) {
            failed = true;
            failure.printStackTrace();
        }
    }

    private void logInfo(String message) {
        if (log == null || debugMode) System.out.println("[INFO] " + message);
        else log.detail("[INFO] " + message);
    }

    private void saveWorldGameplay() { saveWorldGameplay(false); }

    private void saveWorldGameplay(boolean strict) {
        if (pluginManager != null) {
            try { pluginManager.flushData(); }
            catch (UncheckedIOException e) { if (strict) throw e; logWarn(e.getMessage()); }
        }
        for (var world : managedWorlds) {
            if (world.generator() instanceof com.jaiden.steorra.core.world.generator.DimensionGenerator generator) {
                try { generator.battle().save(); } catch (UncheckedIOException failure) { if (strict) throw failure; logWarn(failure.getMessage()); }
            }
        }
        if (buildingStorage == null) return;
        for (var storage : worldStorage.values()) {
            if (storage == buildingStorage || storage.world().closed()) continue;
            try { if (strict) storage.save(); else storage.autosave(storageWriter); } catch (UncheckedIOException exception) { if (strict) throw exception; logWarn(exception.getMessage()); }
        }
        try { if (strict) buildingStorage.save(); else buildingStorage.autosave(storageWriter); }
        catch (UncheckedIOException e) { if (strict) throw e; logWarn(e.getMessage()); }
        try { bedrockPlayers.saveRaisedCows(); }
        catch (UncheckedIOException e) { if (strict) throw e; logWarn(e.getMessage()); }
    }

    private void logWarn(String message) {
        if (console == null) System.out.println("[WARN] " + message);
        else console.status("WARN", message);
    }

    private void logDebug(String message) {
        if (debugMode) {
            System.out.println("[DEBUG] " + message);
        }
    }

    public BlockStateRegistry getBlockStateRegistry() { return blockStateRegistry; }
    public BedrockBlockRuntimeRegistry getBedrockBlockRuntimeRegistry() { return bedrockBlockRuntimeRegistry; }
    public BedrockChunkPreparation getChunkPreparation() { return chunkPreparation; }
    public boolean hasCanonicalBlockPalette() { return canonicalBlockPalette; }
    public WorldManager getWorldManager() { return worldManager; }
    public World getDefaultWorld() { return worldManager.defaultWorld(); }
    public CombatSettings combatSettings() { return combatSettings; }
    public boolean isPvpEnabled() { return pvpEnabled; }
    public boolean isKeepInventoryEnabled() { return keepInventory; }
    public int getMaxChunkRadius() { return maxChunkRadius; }
    public Scheduler getScheduler() { return scheduler; }
    public PluginManager getPluginManager() { return pluginManager; }
    public EventBus getEventBus() { return eventBus; }
    public CommandManager getCommandManager() { return commandManager; }
    public NetworkPolicy networkPolicy() { return networkPolicy; }
    public PlayerManager getPlayerManager() { return playerManager; }
    public OperatorStore getOperatorStore() { return operatorStore; }
    public Integer getWorldGameMode() { return worldGameMode; }
    public BedrockPlayerTracker getBedrockPlayers() { return bedrockPlayers; }
    public com.jaiden.steorra.core.network.bedrock.NativeItemPack getNativeItemPack() { return nativeItemPack; }

    public long getUptimeMillis() {
        return System.currentTimeMillis() - startTimeMillis;
    }

    public long getTickCount() {
        return tickCount.get();
    }

    public double getAverageTickTimeMs() {
        return getTickMetrics().averageMspt();
    }

    public TickMetrics getTickMetrics() {
        synchronized (tickMetricsLock) {
            if (recentTickCount == 0) {
                double tickMs = lastTickDurationNs / 1_000_000.0;
                return new TickMetrics(0, TICKS_PER_SECOND, tickMs, tickMs, tickMs);
            }

            long total = 0;
            long minimum = Long.MAX_VALUE;
            long maximum = 0;
            for (int i = 0; i < recentTickCount; i++) {
                long duration = recentTickDurationsNs[i];
                total += duration;
                minimum = Math.min(minimum, duration);
                maximum = Math.max(maximum, duration);
            }
            int oldest = Math.floorMod(recentTickIndex - recentTickCount, TPS_WINDOW_SIZE);
            int latest = Math.floorMod(recentTickIndex - 1, TPS_WINDOW_SIZE);
            long elapsed = recentTickStartsNs[latest] - recentTickStartsNs[oldest];
            double tps = elapsed > 0
                    ? Math.min(TICKS_PER_SECOND, (recentTickCount - 1) * 1_000_000_000.0 / elapsed)
                    : TICKS_PER_SECOND;
            return new TickMetrics(recentTickCount, tps, total / (recentTickCount * 1_000_000.0),
                    minimum / 1_000_000.0, maximum / 1_000_000.0);
        }
    }

    public double getTps() {
        return getTickMetrics().tps();
    }

    public record TickMetrics(int samples, double tps, double averageMspt, double minMspt, double maxMspt) {}

    public static void main(String[] args) {
        var server = new Server();
        try {
            server.start(args);
            Runtime.getRuntime().addShutdownHook(new Thread(server::stop, "Steorra-Shutdown"));
            server.stopped.await();
            System.exit(server.exitCode);
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
    }

    private static String implementationVersion() {
        String version = Server.class.getPackage().getImplementationVersion();
        return version == null || version.isBlank() ? "local" : version;
    }

    private void runConsole() {
        try (Scanner scanner = new Scanner(System.in)) {
            while (running.get() && scanner.hasNextLine()) {
                String line = scanner.nextLine().trim();
                if (line.isEmpty()) continue;

                if (line.equalsIgnoreCase("stop")) {
                    stop();
                    break;
                }

                try {
                    scheduler.submitSyncTask(() -> commandManager.executeCommand(new ConsoleSender(), line)).get();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    break;
                } catch (java.util.concurrent.CancellationException cancelled) {
                    break;
                } catch (java.util.concurrent.ExecutionException failure) {
                    failure.getCause().printStackTrace(System.err);
                }
            }
        }
    }
}
