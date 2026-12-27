package com.jaiden.steorra.api.plugin;

import com.jaiden.steorra.api.command.CommandManager;
import com.jaiden.steorra.api.event.EventBus;
import com.jaiden.steorra.api.scheduler.Scheduler;
import com.jaiden.steorra.core.TimingsProfiler;
import org.yaml.snakeyaml.Yaml;
import com.jaiden.steorra.api.event.PluginLifecycleEvent;
import static com.jaiden.steorra.api.event.PluginLifecycleEvent.Stage;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public class PluginManager {
    private final Scheduler scheduler;
    private final EventBus events;
    private final CommandManager commands;
    private final PluginServer server;
    private final Map<String, LoadedPlugin> loadedPlugins = new ConcurrentHashMap<>();
    private final CopyOnWriteArrayList<LoadedPlugin> enabledOrder = new CopyOnWriteArrayList<>();
    private File pluginFolder;
    private java.util.function.Consumer<String> diagnostics = line -> {
        if (!line.startsWith("[DEBUG]")) System.out.println(line);
    };

    public PluginManager(Scheduler scheduler, EventBus events, CommandManager commands, PluginServer server) {
        this.scheduler = java.util.Objects.requireNonNull(scheduler, "scheduler");
        this.events = java.util.Objects.requireNonNull(events, "events");
        this.commands = java.util.Objects.requireNonNull(commands, "commands");
        this.server = java.util.Objects.requireNonNull(server, "server");
    }

    public void init(File folder, java.util.function.Consumer<String> diagnostics) {
        this.diagnostics = java.util.Objects.requireNonNull(diagnostics);
        init(folder);
    }

    public void init(File folder) {
        this.pluginFolder = folder;
        if (!pluginFolder.exists() && !pluginFolder.mkdirs()) {
            System.out.println("Failed to create plugin folder at: " + pluginFolder.getAbsolutePath());
        }
        loadPlugins();
    }

    public synchronized void loadPlugins() {
        if (!loadedPlugins.isEmpty()) throw new IllegalStateException("Disable plugins before loading again");
        TimingsProfiler.startSection("PluginManager");
        try {
            doLoadPlugins();
        } finally {
            TimingsProfiler.endSection("PluginManager");
        }
    }

    private void doLoadPlugins() {
        File[] jars = pluginFolder.listFiles((dir, name) -> name.endsWith(".jar"));
        if (jars == null || jars.length == 0) {
            diagnostics.accept("[DEBUG] No plugin JARs found in folder: " + pluginFolder.getAbsolutePath());
            return;
        }

        Arrays.sort(jars, java.util.Comparator.comparing(File::getName));

        diagnostics.accept("[DEBUG] Found " + jars.length + " plugin JAR(s).");

        Map<String, LoadedPlugin> tempPlugins = new LinkedHashMap<>();
        TimingsProfiler.startSection("Discover");
        try {
            for (File jar : jars) {
                diagnostics.accept("[DEBUG] Attempting to load plugin: " + jar.getName());
                String section = "Load > " + jar.getName();
                LoadedPlugin plugin = null;
                TimingsProfiler.startSection(section);
                try {
                    plugin = loadPluginJar(jar);
                    if (plugin != null) {
                        if (tempPlugins.putIfAbsent(plugin.getMeta().getName(), plugin) != null) {
                            throw new IllegalStateException("Duplicate plugin name " + plugin.getMeta().getName());
                        }
                        diagnostics.accept("[DEBUG] Plugin detected: " + plugin.getMeta().getName() +
                                " v" + plugin.getMeta().getVersion());
                    } else {
                        System.out.println("[WARN] JAR " + jar.getName() + " does not contain a valid plugin.");
                    }
                } catch (Exception | LinkageError e) {
                    System.out.println("[ERROR] Failed to load plugin " + jar.getName() + ": " + e.getMessage());
                    e.printStackTrace();
                    if (plugin != null) closeLoader(plugin);
                } finally {
                    TimingsProfiler.endSection(section);
                }
            }
        } finally {
            TimingsProfiler.endSection("Discover");
        }

        List<LoadedPlugin> sorted = resolveDependencies(tempPlugins);
        tempPlugins.values().stream().filter(plugin -> !sorted.contains(plugin)).forEach(PluginManager::closeLoader);
        TimingsProfiler.startSection("Enable");
        try {
            for (LoadedPlugin plugin : sorted) {
                String pluginName = plugin.getMeta().getName();
                if (plugin.getMeta().getDependencies().stream().anyMatch(dep -> !loadedPlugins.containsKey(dep))) {
                    System.out.println("[ERROR] Skipping plugin " + pluginName + ": a dependency failed to enable");
                    closeLoader(plugin);
                    continue;
                }
                String loadSection = pluginName + " > onLoad";
                String enableSection = pluginName + " > onEnable";
                boolean enabling = false;
                Runnable undoItems = com.jaiden.steorra.api.item.NativeItemRegistry.global().rollbackPoint();
                try {
                    var providers = new LinkedHashMap<String, Plugin>();
                    var loaders = new ArrayList<PluginClassLoader>();
                    var names = new java.util.LinkedHashSet<>(plugin.meta.dependencies);
                    names.addAll(plugin.meta.optional);
                    for (String name : names) {
                        var dependency = loadedPlugins.get(name);
                        if (dependency == null) continue;
                        providers.put(name, dependency.instance);
                        loaders.add((PluginClassLoader) dependency.classLoader);
                    }
                    ((PluginClassLoader) plugin.classLoader).dependencies(loaders);
                    plugin.instance = Class.forName(plugin.main, true, plugin.classLoader).asSubclass(Plugin.class)
                            .getDeclaredConstructor().newInstance();
                    plugin.instance.init(scheduler);
                    Path dataFolder = pluginFolder.toPath().toAbsolutePath().normalize().resolve(pluginName);
                    Files.createDirectories(dataFolder);
                    var context = new PluginContext(events, commands, scheduler, server, dataFolder);
                    context.dependencies(providers);
                    plugin.context = context;
                    plugin.getInstance().bindContext(context);
                    TimingsProfiler.startSection(loadSection);
                    try {
                        plugin.getInstance().onLoad();
                    } finally {
                        TimingsProfiler.endSection(loadSection);
                    }

                    TimingsProfiler.startSection(enableSection);
                    try {
                        enabling = true;
                        plugin.getInstance().onEnable();
                    } finally {
                        TimingsProfiler.endSection(enableSection);
                    }

                    loadedPlugins.put(pluginName, plugin);
                    enabledOrder.add(plugin);
                    events.call(new PluginLifecycleEvent(pluginName, Stage.ENABLED));
                    diagnostics.accept("[INFO] Loaded plugin: " + pluginName +
                            " v" + plugin.getMeta().getVersion());
                } catch (Exception | LinkageError e) {
                    System.out.println("[ERROR] Error enabling plugin " + pluginName + ": " + e.getMessage());
                    e.printStackTrace();
                    events.call(new PluginLifecycleEvent(pluginName, Stage.FAILED));
                    if (enabling) {
                        try { plugin.getInstance().onDisable(); }
                        catch (Exception | LinkageError failure) { e.addSuppressed(failure); }
                    }
                    loadedPlugins.remove(pluginName);
                    enabledOrder.remove(plugin);
                    if (plugin.context != null) plugin.context.close();
                    undoItems.run();
                    closeLoader(plugin);
                }
            }
        } finally {
            TimingsProfiler.endSection("Enable");
        }
    }

    private LoadedPlugin loadPluginJar(File jarFile) throws Exception {
        var options = new org.yaml.snakeyaml.LoaderOptions();
        options.setAllowDuplicateKeys(false);
        Yaml yaml = new Yaml(new org.yaml.snakeyaml.constructor.SafeConstructor(options));
        var loader = new PluginClassLoader(jarFile.toURI().toURL());
        boolean keepLoader = false;
        try {
            URL descriptor = loader.findResource("plugin.yml");
            var connection = descriptor == null ? null : descriptor.openConnection();
            if (connection != null) connection.setUseCaches(false);
            try (var ymlStream = connection == null ? null : connection.getInputStream()) {
                if (ymlStream == null) {
                    return null;
                }

                Map<String, Object> data = yaml.load(ymlStream);
                if (data == null) throw new IllegalArgumentException("plugin.yml is empty");
                String main = (String) data.get("main");
                String name = (String) data.get("name");
                String version = data.getOrDefault("version", "1.0").toString();
                String apiVersion = data.getOrDefault("api-version", "1.0").toString();

                var dependencies = names(data.get("dependencies"));
                var optional = names(data.get("optional-dependencies"));
                if (main == null || main.isBlank() || name == null || !name.matches("[A-Za-z0-9_-]+"))
                    throw new IllegalArgumentException("plugin.yml requires a main class and a simple plugin name");
                if (!PluginApi.SUPPORTED.contains(apiVersion))
                    throw new IllegalArgumentException("Unsupported plugin API version " + apiVersion);

                PluginMeta meta = new PluginMeta(name, version, dependencies, apiVersion, optional);
                var discovered = new LoadedPlugin(meta, null, loader, jarFile);
                discovered.main = main;
                keepLoader = true;
                return discovered;
            }
        } finally {
            if (!keepLoader) {
                loader.close();
            }
        }
    }

    private static List<String> names(Object value) {
        if (value == null) return List.of();
        if (!(value instanceof List<?> list)) throw new IllegalArgumentException("Expected dependency list");
        var result = new ArrayList<String>();
        for (Object element : list) {
            if (!(element instanceof String name) || !name.matches("[A-Za-z0-9_-]+") || result.contains(name))
                throw new IllegalArgumentException("Invalid or duplicate dependency " + element);
            result.add(name);
        }
        return List.copyOf(result);
    }

    private List<LoadedPlugin> resolveDependencies(Map<String, LoadedPlugin> plugins) {
        List<LoadedPlugin> sorted = new ArrayList<>();
        Map<String, Integer> states = new HashMap<>();

        for (LoadedPlugin plugin : plugins.values()) {
            visit(plugin, plugins, states, sorted);
        }

        var ordered = new ArrayList<LoadedPlugin>();
        while (!sorted.isEmpty()) {
            var next = sorted.stream().filter(p -> p.meta.dependencies.stream().noneMatch(d -> sorted.contains(plugins.get(d)))
                    && p.meta.optional.stream().noneMatch(d -> sorted.contains(plugins.get(d))))
                    .findFirst().orElse(sorted.getFirst());
            ordered.add(next);
            sorted.remove(next);
        }
        return ordered;
    }

    private boolean visit(LoadedPlugin plugin,
                       Map<String, LoadedPlugin> plugins,
                       Map<String, Integer> states,
                       List<LoadedPlugin> sorted) {
        String name = plugin.getMeta().getName();
        int state = states.getOrDefault(name, 0);
        if (state == 2) return true;
        if (state == 3) return false;
        if (state == 1) {
            System.out.println("[ERROR] Plugin dependency cycle involving " + name);
            return false;
        }
        states.put(name, 1);

        for (String dep : plugin.getMeta().getDependencies()) {
            LoadedPlugin depPlugin = plugins.get(dep);
            if (depPlugin == null || !visit(depPlugin, plugins, states, sorted)) {
                System.out.println("[ERROR] Skipping plugin " + name + ": missing or invalid dependency " + dep);
                states.put(name, 3);
                return false;
            }
        }

        states.put(name, 2);
        sorted.add(plugin);
        return true;
    }

    public boolean grantedByDefault(String node) {
        return server.permissionDefaults.getOrDefault(node.toLowerCase(java.util.Locale.ROOT), false);
    }

    public java.util.Optional<Plugin> find(String name) {
        return java.util.Optional.ofNullable(loadedPlugins.get(name)).map(LoadedPlugin::getInstance);
    }

    public synchronized void reloadPlugins() {
        disableAll();
        loadPlugins();
    }

    public void flushData() {
        for (var plugin : enabledOrder) plugin.context.data().flush();
    }

    public void tickPlugins() {
        for (LoadedPlugin plugin : enabledOrder) {
            String section = plugin.getMeta().getName();
            TimingsProfiler.startSection(section);
            try {
                plugin.getInstance().onTick();
            } catch (Exception | LinkageError exception) {
                System.out.println("[PluginManager] ERROR in " + section + " onTick: " + exception.getMessage());
            } finally {
                TimingsProfiler.endSection(section);
            }
        }
    }

    public synchronized void disableAll() {
        TimingsProfiler.startSection("PluginManager");
        try {
            TimingsProfiler.startSection("Disable");
            try {
                List<LoadedPlugin> plugins = new ArrayList<>(enabledOrder);
                Collections.reverse(plugins);
                for (LoadedPlugin plugin : plugins) {
                    String section = plugin.getMeta().getName();
                    TimingsProfiler.startSection(section);
                    try {
                        events.call(new PluginLifecycleEvent(section, Stage.DISABLING));
                        plugin.getInstance().onDisable();
                    } catch (Exception | LinkageError e) {
                        System.out.println("Error disabling plugin " + plugin.getMeta().getName() + ": " + e.getMessage());
                    } finally {
                        loadedPlugins.remove(section);
                        enabledOrder.remove(plugin);
                        if (plugin.context != null) plugin.context.close();
                        closeLoader(plugin);
                        TimingsProfiler.endSection(section);
                    }
                }
                loadedPlugins.clear();
                enabledOrder.clear();
            } finally {
                TimingsProfiler.endSection("Disable");
            }
        } finally {
            TimingsProfiler.endSection("PluginManager");
        }
    }

    public Collection<LoadedPlugin> getPlugins() {
        return List.copyOf(enabledOrder);
    }

    private static void closeLoader(LoadedPlugin plugin) {
        try {
            plugin.getClassLoader().close();
        } catch (IOException exception) {
            System.out.println("[WARN] Failed to close plugin loader for "
                    + plugin.getMeta().getName() + ": " + exception.getMessage());
        }
    }

    public static class LoadedPlugin {
        private final PluginMeta meta;
        private Plugin instance;
        private String main;
        private final URLClassLoader classLoader;
        private final File sourceFile;
        private PluginContext context;

        public LoadedPlugin(PluginMeta meta, Plugin instance, URLClassLoader classLoader, File sourceFile) {
            this.meta = meta;
            this.instance = instance;
            this.classLoader = classLoader;
            this.sourceFile = sourceFile;
        }

        public PluginMeta getMeta() { return meta; }
        public Plugin getInstance() { return instance; }
        public URLClassLoader getClassLoader() { return classLoader; }
        public File getSourceFile() { return sourceFile; }
    }

    public static class PluginMeta {
        private final String name;
        private final String version;
        private final List<String> dependencies;
        private final String apiVersion;
        private final List<String> optional;

        public PluginMeta(String name, String version, List<String> dependencies, String apiVersion) {
            this(name, version, dependencies, apiVersion, List.of());
        }

        public PluginMeta(String name, String version, List<String> dependencies, String apiVersion, List<String> optional) {
            this.optional = List.copyOf(optional);
            this.name = name;
            this.version = version;
            this.dependencies = List.copyOf(dependencies);
            this.apiVersion = apiVersion;
        }

        public String getName() { return name; }
        public String getVersion() { return version; }
        public List<String> getDependencies() { return dependencies; }
        public List<String> getOptionalDependencies() { return optional; }
        public String getApiVersion() { return apiVersion; }
    }
}
