package com.jaiden.steorra.core.player;

import com.jaiden.steorra.api.world.ChunkPos;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

public final class ChunkView {
    public static final int MAX_RADIUS = 32;
    private final Set<ChunkPos> visible = new HashSet<>();
    private final ArrayDeque<ChunkPos> pending = new ArrayDeque<>();

    public List<ChunkPos> update(int centerX, int centerZ, int radius, double forwardX, double forwardZ) {
        if (radius < 1 || radius > MAX_RADIUS) {
            throw new IllegalArgumentException("radius outside [1," + MAX_RADIUS + "]");
        }
        List<ChunkPos> removed = visible.stream().filter(position -> distance(position, centerX, centerZ) > radius).toList();
        removed.forEach(visible::remove);
        var needed = new ArrayList<ChunkPos>();
        for (int x = centerX - radius; x <= centerX + radius; x++) {
            for (int z = centerZ - radius; z <= centerZ + radius; z++) {
                var position = new ChunkPos(x, z);
                if (!visible.contains(position)) needed.add(position);
            }
        }
        needed.sort(Comparator
                .comparingInt((ChunkPos position) -> distance(position, centerX, centerZ))
                .thenComparingDouble(position -> -((position.x() - centerX) * forwardX
                        + (position.z() - centerZ) * forwardZ))
                .thenComparingInt(ChunkPos::x)
                .thenComparingInt(ChunkPos::z));
        pending.clear();
        pending.addAll(needed);
        return removed;
    }

    public ChunkPos next() {
        return pending.peekFirst();
    }

    public void visitPending(int limit, Predicate<ChunkPos> visitor) {
        for (ChunkPos position : pending) {
            if (limit-- == 0 || !visitor.test(position)) break;
        }
    }

    public void markSent(ChunkPos position) {
        if (!position.equals(pending.peekFirst())) throw new IllegalStateException("Chunk is not next in the queue");
        pending.removeFirst();
        visible.add(position);
    }

    public boolean contains(ChunkPos position) {
        return visible.contains(position);
    }

    public int size() {
        return visible.size();
    }

    public Set<ChunkPos> positions() {
        return Set.copyOf(visible);
    }

    public void clear() {
        visible.clear();
        pending.clear();
    }

    private static int distance(ChunkPos position, int centerX, int centerZ) {
        return Math.max(Math.abs(position.x() - centerX), Math.abs(position.z() - centerZ));
    }
}
