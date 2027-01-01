package com.jaiden.steorra.core.extension;

import com.jaiden.steorra.core.player.BuildingInventory.Stack;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

public final class CustomInventory {
    public static final int SIZE = 27;
    private volatile List<Stack> contents = Collections.nCopies(SIZE, Stack.EMPTY);
    private final boolean readOnly;

    public CustomInventory(boolean readOnly) { this.readOnly = readOnly; }
    public boolean readOnly() { return readOnly; }
    public List<Stack> contents() { return contents; }

    public synchronized void set(int slot, Stack item) {
        var next = new ArrayList<>(contents);
        next.set(slot, Objects.requireNonNull(item));
        contents = List.copyOf(next);
    }

    public synchronized void replace(List<Stack> items) {
        if (items.size() != SIZE) throw new IllegalArgumentException("Expected 27 slots");
        contents = List.copyOf(items);
    }
}
