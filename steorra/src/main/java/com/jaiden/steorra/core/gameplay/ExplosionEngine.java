package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.api.event.BlockExplodeEvent;
import com.jaiden.steorra.api.event.EntityExplodeEvent;
import com.jaiden.steorra.api.event.EventBus;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.IntUnaryOperator;

final class ExplosionEngine {
    private static final int RAY_GRID = 16;
    private static final double STEP = 0.3;
    private static final String AIR = "minecraft:air";
    private static final String TNT = "minecraft:tnt";
    private final World world;
    private final Consumer<BlockPosition> chainTnt;
    private final Consumer<com.jaiden.steorra.api.world.BlockChange> drops;
    private final IntUnaryOperator random;
    private EventBus events;

    ExplosionEngine(World world, Consumer<BlockPosition> chainTnt,
                    Consumer<com.jaiden.steorra.api.world.BlockChange> drops) {
        this(world, chainTnt, drops, bound -> ThreadLocalRandom.current().nextInt(bound));
    }

    ExplosionEngine(World world, Consumer<BlockPosition> chainTnt,
                    Consumer<com.jaiden.steorra.api.world.BlockChange> drops, IntUnaryOperator random) {
        this.world = Objects.requireNonNull(world, "world");
        this.chainTnt = Objects.requireNonNull(chainTnt, "chainTnt");
        this.drops = Objects.requireNonNull(drops, "drops");
        this.random = Objects.requireNonNull(random, "random");
    }

    void setEventBus(EventBus events) { this.events = events; }

    boolean explode(long entityId, float x, float y, float z, float power) {
        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)
                || !Float.isFinite(power) || power <= 0 || power > 16) throw new IllegalArgumentException("Invalid explosion");
        var origin = new BlockPosition((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
        if (entityId != 0 && events != null) {
            var entityEvent = new EntityExplodeEvent(world, entityId, origin);
            events.call(entityEvent);
            if (entityEvent.isCancelled()) return false;
        }
        var affected = findAffected(x, y, z, power);
        if (events != null) {
            var blockEvent = new BlockExplodeEvent(world, origin, new ArrayList<>(affected));
            events.call(blockEvent);
            if (blockEvent.isCancelled()) return false;
        }
        int air = world.blockStates().stateId(world.blockStates().type(AIR).defaultState());
        for (var position : affected) {
            var before = BlockAttachments.state(world, position);
            if (TNT.equals(before.identifier())) {
                chainTnt.accept(position);
                continue;
            }
            var change = world.compareAndSetBlockStateId(position, world.blockStates().stateId(before), air);
            if (change.isPresent() && random.applyAsInt(4) == 0) drops.accept(change.get());
        }
        return true;
    }

    private LinkedHashSet<BlockPosition> findAffected(float x, float y, float z, float power) {
        var affected = new LinkedHashSet<BlockPosition>();
        for (int ix = 0; ix < RAY_GRID; ix++) for (int iy = 0; iy < RAY_GRID; iy++)
            for (int iz = 0; iz < RAY_GRID; iz++) {
                if (ix != 0 && ix != RAY_GRID - 1 && iy != 0 && iy != RAY_GRID - 1
                        && iz != 0 && iz != RAY_GRID - 1) continue;
                double dx = ix / 7.5 - 1;
                double dy = iy / 7.5 - 1;
                double dz = iz / 7.5 - 1;
                double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
                dx /= length;
                dy /= length;
                dz /= length;
                double strength = power * (0.7 + random.applyAsInt(101) / 100.0 * 0.6);
                double px = x, py = y, pz = z;
                for (int step = 0; step < 64 && strength > 0; step++) {
                    var pos = new BlockPosition((int) Math.floor(px), (int) Math.floor(py), (int) Math.floor(pz));
                    if (!BlockAttachments.inside(world, pos)
                            || world.loadedChunk(Math.floorDiv(pos.x(), 16), Math.floorDiv(pos.z(), 16)).isEmpty()) break;
                    var block = BlockAttachments.state(world, pos);
                    strength -= (resistance(block.identifier()) + 0.3) * 0.3;
                    if (strength > 0 && !AIR.equals(block.identifier()) && resistance(block.identifier()) < 1000)
                        affected.add(pos);
                    px += dx * STEP;
                    py += dy * STEP;
                    pz += dz * STEP;
                    strength -= 0.225;
                }
            }
        return affected;
    }

    private static float resistance(String id) {
        if (id.equals("minecraft:bedrock") || id.equals("minecraft:barrier") || id.equals("minecraft:reinforced_deepslate")
                || id.equals("minecraft:obsidian") || id.equals("minecraft:crying_obsidian")) return 1200;
        if (id.contains("water") || id.contains("lava")) return 100;
        if (id.equals(AIR) || id.equals("minecraft:fire")) return 0;
        if (id.contains("stone") || id.equals("minecraft:deepslate") || id.equals("minecraft:brick_block")) return 6;
        if (id.endsWith("_wall") || id.endsWith("_bars") || id.endsWith("_chain") || id.endsWith("copper_grate")) return 6;
        if (id.contains("iron_block") || id.contains("diamond_block")) return 6;
        if (id.contains("log") || id.contains("planks") || id.contains("wood")) return 2;
        return 0.5F;
    }
}
