package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.api.world.BlockPosition;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.NavigableSet;
import java.util.TreeSet;

final class ScheduledBlockUpdates {
    private final NavigableSet<Update> due = new TreeSet<>(Comparator.comparingLong(Update::dueTick)
            .thenComparingInt(update -> update.position().x())
            .thenComparingInt(update -> update.position().y())
            .thenComparingInt(update -> update.position().z()));
    private final Map<BlockPosition, Update> byPosition = new HashMap<>();
    private long tick;

    void advance() { tick++; }
    int size() { return due.size(); }
    Iterable<Update> pending() { return due; }
    long remaining(Update update) { return Math.max(0, update.dueTick() - tick); }

    void schedule(BlockPosition position, Kind kind, long delay) {
        long deadline = tick + delay;
        Update previous = byPosition.get(position);
        if (previous != null && previous.kind() == kind && previous.dueTick() <= deadline) return;
        cancel(position);
        Update update = new Update(position, kind, deadline);
        byPosition.put(position, update);
        due.add(update);
    }

    void cancel(BlockPosition position) {
        Update previous = byPosition.remove(position);
        if (previous != null) due.remove(previous);
    }

    void defer(Update update, long delay) {
        if (!byPosition.containsKey(update.position())) schedule(update.position(), update.kind(), delay);
    }

    Update pollReady() {
        if (due.isEmpty()) return null;
        Update update = due.first();
        if (update.dueTick() > tick) return null;
        due.removeFirst();
        byPosition.remove(update.position());
        return update;
    }

    enum Kind { WHEAT, FALL, FLUID, FIRE, CROP, THAW }

    record Update(BlockPosition position, Kind kind, long dueTick) {}
}
