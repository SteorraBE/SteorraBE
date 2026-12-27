package com.jaiden.steorra.api.item;

import com.jaiden.steorra.core.player.ItemRegistry;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public final class NativeItemRegistry {
    private static final NativeItemRegistry GLOBAL = new NativeItemRegistry();
    private final List<Entry> entries = new ArrayList<>();
    private boolean frozen;
    public static NativeItemRegistry global() { return GLOBAL; }
    public synchronized Entry register(String identifier, String baseMaterial, int maxStackSize) {
        Objects.requireNonNull(identifier, "identifier");
        if (!identifier.matches("[a-z0-9_.-]+:[a-z0-9_./-]+") || identifier.startsWith("minecraft:"))
            throw new IllegalArgumentException("Use a namespaced custom item ID");
        int baseIndex = ItemRegistry.materialIndex(baseMaterial);
        if (baseIndex < 0 || maxStackSize < 1 || maxStackSize > 64 || entries.size() >= 1000)
            throw new IllegalArgumentException("Invalid native item definition");
        Entry existing = find(identifier);
        if (existing != null) {
            if (existing.baseMaterialIndex() == baseIndex && existing.maxStackSize() == maxStackSize)
                return existing;
            throw new IllegalArgumentException("Item already registered with different settings: " + identifier);
        }
        if (frozen) throw new IllegalStateException("Native items must be registered before players connect");
        Entry entry = new Entry(identifier, 30000 + entries.size(), baseIndex, maxStackSize);
        entries.add(entry);
        return entry;
    }
    public synchronized Runnable rollbackPoint() {
        int size = entries.size();
        return () -> {
            synchronized (this) {
                if (!frozen && size < entries.size()) entries.subList(size, entries.size()).clear();
            }
        };
    }
    public synchronized List<Entry> entries() { return List.copyOf(entries); }
    public synchronized Entry find(String identifier) {
        return entries.stream().filter(item -> item.identifier().equals(identifier)).findFirst().orElse(null);
    }
    public synchronized Entry find(int runtimeId) {
        return entries.stream().filter(item -> item.runtimeId() == runtimeId).findFirst().orElse(null);
    }
    public synchronized void freeze() { frozen = true; }
    public synchronized boolean frozen() { return frozen; }
    public synchronized UUID packId() {
        String names = entries.stream().map(item -> item.identifier() + ':' + item.baseMaterialIndex()
                + ':' + item.maxStackSize()).sorted().reduce("", (a, b) -> a + b + ';');
        return UUID.nameUUIDFromBytes(("steorra-items:" + names).getBytes(StandardCharsets.UTF_8));
    }
    public record Entry(String identifier, int runtimeId, int baseMaterialIndex, int maxStackSize) {}
}
