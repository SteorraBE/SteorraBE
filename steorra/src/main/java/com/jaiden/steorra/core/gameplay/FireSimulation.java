package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.api.event.BlockBurnEvent;
import com.jaiden.steorra.api.event.BlockSpreadEvent;
import com.jaiden.steorra.api.event.EventBus;
import com.jaiden.steorra.api.world.BlockChange;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;

import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntUnaryOperator;

final class FireSimulation {
    private static final String FIRE = "minecraft:fire";
    private static final String AIR = "minecraft:air";
    private static final int[][] DIRECTIONS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
    private final World world;
    private final Scheduler schedule;
    private final IntUnaryOperator random;
    private EventBus events;

    FireSimulation(World world, Scheduler schedule) {
        this(world, schedule, bound -> ThreadLocalRandom.current().nextInt(bound));
    }

    FireSimulation(World world, Scheduler schedule, IntUnaryOperator random) {
        this.world = Objects.requireNonNull(world, "world");
        this.schedule = Objects.requireNonNull(schedule, "schedule");
        this.random = Objects.requireNonNull(random, "random");
    }

    void setEventBus(EventBus events) { this.events = events; }

    void changed(BlockChange change) {
        if (FIRE.equals(change.newState().identifier())) schedule.schedule(change.position(), 20 + random.applyAsInt(10));
    }

    void tick(BlockPosition source) {
        if (!FIRE.equals(BlockAttachments.state(world, source).identifier())) return;
        var fireType = world.blockStates().findType(FIRE).orElse(null);
        if (fireType == null) return;
        var fire = fireType.defaultState();
        var air = world.blockStates().type(AIR).defaultState();
        for (int[] direction : DIRECTIONS) {
            var target = new BlockPosition(source.x() + direction[0], source.y() + direction[1], source.z() + direction[2]);
            if (!BlockAttachments.inside(world, target)
                    || world.loadedChunk(Math.floorDiv(target.x(), 16), Math.floorDiv(target.z(), 16)).isEmpty()) continue;
            var previous = BlockAttachments.state(world, target);
            if (flammable(previous.identifier()) && random.applyAsInt(5) == 0) {
                var event = new BlockBurnEvent(world, target, previous);
                if (events != null) events.call(event);
                if (!event.isCancelled()) world.compareAndSetBlockStateId(target,
                        world.blockStates().stateId(previous), world.blockStates().stateId(air));
            } else if (AIR.equals(previous.identifier()) && random.applyAsInt(3) == 0
                    && adjacentFuel(target)) {
                var event = new BlockSpreadEvent(world, source, target, fire);
                if (events != null) events.call(event);
                if (!event.isCancelled()) world.compareAndSetBlockStateId(target,
                        world.blockStates().stateId(air), world.blockStates().stateId(fire));
            }
        }
        if (!adjacentFuel(source) && random.applyAsInt(3) == 0) {
            world.compareAndSetBlockStateId(source, world.blockStates().stateId(fire),
                    world.blockStates().stateId(air));
            return;
        }
        schedule.schedule(source, 20 + random.applyAsInt(10));
    }

    private boolean adjacentFuel(BlockPosition position) {
        for (int[] direction : DIRECTIONS) {
            var neighbor = new BlockPosition(position.x() + direction[0], position.y() + direction[1],
                    position.z() + direction[2]);
            if (BlockAttachments.inside(world, neighbor)
                    && flammable(BlockAttachments.state(world, neighbor).identifier())) return true;
        }
        return false;
    }

    private static boolean flammable(String id) {
        boolean wood = id.contains("oak") || id.contains("spruce") || id.contains("birch")
                || id.contains("jungle") || id.contains("acacia") || id.contains("mangrove")
                || id.contains("cherry") || id.contains("bamboo");
        return wood && (id.endsWith("_planks") || id.endsWith("_log") || id.endsWith("_wood")
                || id.endsWith("_leaves") || id.endsWith("_fence") || id.endsWith("_fence_gate")
                || id.endsWith("_stairs") || id.endsWith("_slab") || id.endsWith("_door"))
                || id.endsWith("_wool") || id.endsWith("_carpet")
                || id.equals("minecraft:bookshelf") || id.equals("minecraft:hay_block")
                || id.equals("minecraft:short_grass") || id.equals("minecraft:tall_grass");
    }

    @FunctionalInterface interface Scheduler { void schedule(BlockPosition position, long delay); }
}
