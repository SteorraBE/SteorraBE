package com.jaiden.steorra.core.world;

import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.WorldService.Definition;
import com.jaiden.steorra.api.world.WorldSettings;
import com.jaiden.steorra.core.world.generator.OverworldGenerator.Version;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

final class PluginWorldCatalog {
    record Entry(String owner, Definition definition, Version terrain) {}
    private final Path root;
    private final Map<String, Entry> entries = new ConcurrentHashMap<>();

    PluginWorldCatalog(Path root) {
        this.root = root;
        if (!Files.isDirectory(root)) return;
        try (var dirs = Files.list(root)) {
            for (Path dir : dirs.toList()) {
                Path file = dir.resolve("plugin-world.properties");
                if (!Files.isRegularFile(file)) continue;
                try (var input = Files.newInputStream(file)) {
                    Properties props = new Properties();
                    props.load(input);
                    String name = props.getProperty("name");
                    var spawn = new BlockPosition(integer(props,"x"),integer(props,"y"),integer(props,"z"));
                    var settings = settings(name, Long.parseLong(props.getProperty("seed")), spawn);
                    if (!dir.getFileName().toString().equals(settings.id().toString()))
                        throw new IOException("World identity mismatch in " + dir);
                    var definition = new Definition(settings.id(),name,settings.seed(),
                            Objects.requireNonNull(props.getProperty("generator")),spawn);
                    var entry = new Entry(Objects.requireNonNull(props.getProperty("owner")), definition,
                            Version.valueOf(props.getProperty("overworldVersion", Version.FRONTIER.name())));
                    if (entries.putIfAbsent(key(name),entry) != null)
                        throw new IOException("Conflicting plugin world name " + name);
                }
            }
        } catch (IOException error) {
            throw new UncheckedIOException("Cannot read plugin world catalog",error);
        }
    }

    static String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    static WorldSettings settings(String name, long seed, BlockPosition spawn) {
        if (!name.matches("[a-zA-Z0-9][a-zA-Z0-9_-]{0,31}"))
            throw new IllegalArgumentException("Use 1-32 letters, numbers, underscores or hyphens, starting with a letter or number.");
        return WorldSettings.overworld(name,seed,com.jaiden.steorra.api.world.VanillaBiomeIds.PLAINS,spawn);
    }

    private static int integer(Properties props, String key) {
        return Integer.parseInt(props.getProperty(key));
    }

    Path directory(UUID id) { return root.resolve(id.toString()); }
    Entry find(String name) { return entries.get(key(name)); }

    List<Definition> stored(String owner) {
        return entries.values().stream().filter(e -> e.owner().equals(owner)).map(Entry::definition)
                .sorted(Comparator.comparing(Definition::name)).toList();
    }

    Version version(String name, UUID id) {
        Entry entry = find(name);
        if (entry != null) return entry.terrain();
        return Files.exists(directory(id)) ? Version.FRONTIER : Version.CONTINENTS;
    }

    void add(String owner, Definition definition) throws IOException {
        add(owner, definition, version(definition.name(), definition.id()));
    }

    void add(String owner, Definition definition, Version version) throws IOException {
        Path dir = directory(definition.id());
        Path file = dir.resolve("plugin-world.properties");
        if (Files.exists(file) || find(definition.name()) != null) throw new IOException("World already stored");
        Properties props = new Properties();
        props.setProperty("owner",owner);
        props.setProperty("name",definition.name());
        props.setProperty("seed",Long.toString(definition.seed()));
        props.setProperty("generator",definition.generator());
        if ("OVERWORLD".equals(definition.generator())) props.setProperty("overworldVersion", version.name());
        props.setProperty("x",Integer.toString(definition.spawn().x()));
        props.setProperty("y",Integer.toString(definition.spawn().y()));
        props.setProperty("z",Integer.toString(definition.spawn().z()));
        Files.createDirectories(dir);
        Path temp = Files.createTempFile(dir,"plugin-world",".tmp");
        try {
            try (var output = Files.newOutputStream(temp)) { props.store(output,null); }
            Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE);
            entries.put(key(definition.name()),new Entry(owner,definition,version));
        } finally { Files.deleteIfExists(temp); }
    }
}
