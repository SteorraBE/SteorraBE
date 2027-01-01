package com.jaiden.steorra.core.extension;

import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class PluginData implements com.jaiden.steorra.extension.Storage {
    @Override public Path directory() { return file.getParent(); }
    private final Path file;
    private final Properties entries = new Properties();
    private boolean dirty;
    private boolean closed;

    PluginData(Path folder) {
        file = folder.resolve("metadata.properties");
        if (!Files.notExists(file)) {
            try (var input = Files.newInputStream(file)) { entries.load(input); }
            catch (IOException e) { throw new UncheckedIOException(e); }
        }
    }

    public synchronized Optional<String> get(String key) { return Optional.ofNullable(entries.getProperty(key)); }

    public synchronized Map<String,String> snapshot() {
        Map<String,String> copy = new HashMap<>();
        entries.forEach((k,v) -> copy.put((String) k, (String) v));
        return Map.copyOf(copy);
    }

    public synchronized void put(String key, String value) {
        if (closed) throw new IllegalStateException("Plugin data closed");
        if (key.isBlank() || key.length() > 256 || value.length() > 65536)
            throw new IllegalArgumentException("Invalid metadata key or value length");
        if (!value.equals(entries.setProperty(key, value))) dirty = true;
    }

    public synchronized void remove(String key) {
        if (closed) throw new IllegalStateException("Plugin data closed");
        if (entries.remove(key) != null) dirty = true;
    }

    public synchronized void flush() {
        if (!dirty) return;
        Path temp = file.resolveSibling("metadata.properties.tmp");
        try {
            Files.createDirectories(file.getParent());
            try (var out = Files.newOutputStream(temp)) { entries.store(out, "Steorra plugin metadata"); }
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            dirty = false;
        } catch (IOException failure) { throw new UncheckedIOException(failure); }
    }

    synchronized boolean closed() { return closed; }

    synchronized void close() {
        closed = true;
        flush();
    }
}
