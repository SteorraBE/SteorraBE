package com.jaiden.steorra.core.extension;

import com.jaiden.steorra.core.CallbackFailure;
import com.jaiden.steorra.extension.Extension;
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

public class ExtensionManager {
    private final Scheduler scheduler;
    private final EventBus events;
    private final CommandManager commands;
    private final ExtensionBindings server;
    private final Map<String, LoadedPlugin> loadedPlugins = new ConcurrentHashMap<>();
    private final CopyOnWriteArrayList<LoadedPlugin> enabledOrder = new CopyOnWriteArrayList<>();
    private File pluginFolder;
    private java.util.function.Consumer<String> diagnostics = line -> {
        if (!line.startsWith("[DEBUG]")) System.out.println(line);
    };

    public ExtensionManager(Scheduler scheduler, EventBus events, CommandManager commands, ExtensionBindings server) {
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
        TimingsProfiler.startSection("ExtensionManager");
        try {
            doLoadPlugins();
        } finally {
            TimingsProfiler.endSection("ExtensionManager");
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
            var seen = new java.util.HashSet<String>();
            for (File jar : jars) {
                diagnostics.accept("[DEBUG] Attempting to load plugin: " + jar.getName());
                String section = "Load > " + jar.getName();
                LoadedPlugin plugin = null;
                TimingsProfiler.startSection(section);
                try {
                    plugin = loadPluginJar(jar);
                    if (plugin != null) {
                        if (!seen.add(plugin.meta.name.toLowerCase(java.util.Locale.ROOT))) {
                            throw new IllegalStateException("Duplicate plugin name " + plugin.getMeta().getName());
                        }
                        tempPlugins.put(plugin.meta.name, plugin);
                        diagnostics.accept("[DEBUG] Plugin detected: " + plugin.getMeta().getName() +
                                " v" + plugin.getMeta().getVersion());
                    } else {
                        System.out.println("[WARN] JAR " + jar.getName() + " does not contain a valid plugin.");
                    }
                } catch (Throwable e) {
                    CallbackFailure.report("[ExtensionManager] Loading " + jar.getName(), e);
                    if (plugin != null) closeLoader(plugin);
                } finally {
                    TimingsProfiler.endSection(section);
                }
            }
        } finally {
            TimingsProfiler.endSection("Discover");
        }

        List<LoadedPlugin> sorted = resolveDependencies(tempPlugins);
        tempPlugins.values().stream().filter(plugin -> !sorted.contains(plugin)).forEach(ExtensionManager::closeLoader);
        TimingsProfiler.startSection("Enable");
        try {
            for (LoadedPlugin plugin : sorted) {
                String pluginName = plugin.getMeta().getName();
                if (plugin.getMeta().getDependencies().stream().anyMatch(dep -> !loadedPlugins.containsKey(dep))) {
                    System.out.println("[ERROR] Skipping plugin " + pluginName + ": a dependency failed to enable");
                    closeLoader(plugin);
                    continue;
                }
                Runnable undoItems = com.jaiden.steorra.api.item.NativeItemRegistry.global().rollbackPoint();
                try {
                    var providers = new LinkedHashMap<String, Map<Class<?>, Object>>();
                    var loaders = new ArrayList<ExtensionClassLoader>();
                    var names = new java.util.LinkedHashSet<>(plugin.meta.dependencies);
                    names.addAll(plugin.meta.optional);
                    for (String name : names) {
                        var dependency = loadedPlugins.get(name);
                        if (dependency == null) continue;
                        providers.put(name, dependency.exports);
                        loaders.add((ExtensionClassLoader) dependency.classLoader);
                    }
                    ((ExtensionClassLoader) plugin.classLoader).dependencies(loaders);
                    var definition = Class.forName(plugin.main, true, plugin.classLoader).asSubclass(Extension.class)
                            .getDeclaredConstructor().newInstance();
                    Path dataFolder = pluginFolder.toPath().toAbsolutePath().normalize().resolve(pluginName);
                    Files.createDirectories(dataFolder);
                    var context = new ExtensionScope(events, commands, scheduler, server, dataFolder);
                    plugin.context = context;
                    context.onClose(undoItems);
                    var plan = new ExtensionPlan();
                    var activation = java.util.Objects.requireNonNull(definition.define(plan));
                    plugin.exports = plan.install(context);
                    activation.connect(new ExtensionServices(context, providers, plan.blocks()));
                    loadedPlugins.put(pluginName, plugin);
                    enabledOrder.add(plugin);
                    events.call(new PluginLifecycleEvent(pluginName, Stage.ENABLED));
                    diagnostics.accept("[INFO] Loaded plugin: " + pluginName +
                            " v" + plugin.getMeta().getVersion());
                } catch (Throwable e) {
                    CallbackFailure.report("[ExtensionManager] Enabling " + pluginName, e);
                    events.call(new PluginLifecycleEvent(pluginName, Stage.FAILED));
                    loadedPlugins.remove(pluginName);
                    enabledOrder.remove(plugin);
                    if (plugin.context != null) plugin.context.close();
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
        var loader = new ExtensionClassLoader(jarFile.toURI().toURL());
        boolean keepLoader = false;
        try {
            URL descriptor = loader.findResource("steorra.yml");
            var connection = descriptor == null ? null : descriptor.openConnection();
            if (connection != null) connection.setUseCaches(false);
            try (var ymlStream = connection == null ? null : connection.getInputStream()) {
                if (ymlStream == null) {
                    diagnostics.accept("[WARN] Missing steorra.yml in " + jarFile.getName()
                            + ". Rebuild 1.x plugins against steorra-extension-api.");
                    return null;
                }

                Map<String, Object> data = yaml.load(ymlStream);
                if (data == null) throw new IllegalArgumentException("steorra.yml is empty");
                String main = (String) data.get("entry");
                String name = (String) data.get("id");
                String version = java.util.Objects.requireNonNull(data.get("version"), "Missing version").toString();
                String apiVersion = data.getOrDefault("api-version", "1.0").toString();

                var dependencies = names(data.get("dependencies"));
                var optional = names(data.get("optional-dependencies"));
                if (version.isBlank() || main == null || main.isBlank() || name == null || !name.matches("[A-Za-z0-9_-]+"))
                    throw new IllegalArgumentException("steorra.yml requires an entry class and a simple extension id");
                if (!ExtensionApi.SUPPORTED.contains(apiVersion))
                    throw new IllegalArgumentException("Unsupported plugin API version " + apiVersion);

                PluginMeta meta = new PluginMeta(name, version, dependencies, apiVersion, optional);
                var discovered = new LoadedPlugin(meta, loader, jarFile);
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

    public synchronized void reloadPlugins() {
        disableAll();
        loadPlugins();
    }

    public void flushData() {
        for (var plugin : enabledOrder) plugin.context.data().flush();
    }

    public void tickPlugins() {
        for (LoadedPlugin plugin : enabledOrder) plugin.context.tick();
    }

    public synchronized void disableAll() {
        TimingsProfiler.startSection("ExtensionManager");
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
                    } catch (Throwable e) {
                        CallbackFailure.report("[ExtensionManager] Disabling " + section, e);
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
            TimingsProfiler.endSection("ExtensionManager");
        }
    }

    public Collection<LoadedPlugin> getPlugins() {
        return List.copyOf(enabledOrder);
    }

    private static void closeLoader(LoadedPlugin plugin) {
        try {
            plugin.getClassLoader().close();
        } catch (IOException exception) {
            CallbackFailure.report("[ExtensionManager] Closing " + plugin.getMeta().getName(), exception);
        }
    }

    public static class LoadedPlugin {
        private final PluginMeta meta;
        private Map<Class<?>, Object> exports = Map.of();
        private String main;
        private final URLClassLoader classLoader;
        private final File sourceFile;
        private ExtensionScope context;

        public LoadedPlugin(PluginMeta meta, URLClassLoader classLoader, File sourceFile) {
            this.meta = meta;
            this.classLoader = classLoader;
            this.sourceFile = sourceFile;
        }

        public PluginMeta getMeta() { return meta; }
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
