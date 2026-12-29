package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.api.block.BlockState;
import com.jaiden.steorra.api.event.BlockBurnEvent;
import com.jaiden.steorra.api.event.BlockSpreadEvent;
import com.jaiden.steorra.api.event.EventBus;
import com.jaiden.steorra.api.world.BlockChange;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.player.PlayerCollision;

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

    private static final String[] FACES = {"east", "west", "up", null, "south", "north"};

    BlockState placement(BlockPosition pos) {
        return supported(pos) || adjacentFuel(pos) ? shape(pos, 0) : null;
    }

    private BlockState shape(BlockPosition pos, int age) {
        var type = world.blockStates().type(FIRE);
        var values = new java.util.HashMap<>(type.defaultState().properties());
        values.put("age", age);
        if (values.containsKey("minecraft:connection_up") && !supported(pos)) {
            for (int i = 0; i < DIRECTIONS.length; i++) {
                if (FACES[i] == null) continue;
                var neighbor = offset(pos, DIRECTIONS[i]);
                if (loaded(neighbor) && flammable(BlockAttachments.state(world, neighbor).identifier()))
                    values.put("minecraft:connection_" + FACES[i], true);
            }
        }
        return type.state(values);
    }

    void changed(BlockChange change) {
        String old = change.oldState().identifier();
        String next = change.newState().identifier();
        if (FIRE.equals(next) && !FIRE.equals(old)) {
            refresh(change.position(), change.newState());
            schedule.schedule(change.position(), 30 + random.applyAsInt(10));
        }
        if (old.equals(next)) return;
        boolean fuelChanged = flammable(old) != flammable(next);
        for (int[] direction : DIRECTIONS) {
            if (direction[1] != 1 && !fuelChanged) continue;
            var neighbor = offset(change.position(), direction);
            if (!loaded(neighbor)) continue;
            var state = BlockAttachments.state(world, neighbor);
            if (FIRE.equals(state.identifier())) refresh(neighbor, state);
        }
    }

    private void refresh(BlockPosition pos, BlockState state) {
        var blocks = world.blockStates();
        var next = supported(pos) || adjacentFuel(pos)
                ? shape(pos, ((Number) state.get("age")).intValue()) : blocks.type(AIR).defaultState();
        if (!state.equals(next)) world.compareAndSetBlockStateId(pos, blocks.stateId(state), blocks.stateId(next));
    }

    void tick(BlockPosition source) {
        var original = BlockAttachments.state(world, source);
        if (!FIRE.equals(original.identifier())) return;
        var blocks = world.blockStates();
        int current = blocks.stateId(original);
        int air = blocks.stateId(blocks.type(AIR).defaultState());
        int age = ((Number) original.get("age")).intValue();
        var below = BlockAttachments.below(source);
        boolean eternal = loaded(below) && BlockAttachments.state(world, below).identifier().equals("minecraft:netherrack");
        boolean fuel = adjacentFuel(source);
        if (!eternal && !fuel && (!supported(source) || age >= 3)) {
            world.compareAndSetBlockStateId(source, current, air);
            return;
        }

        if (random.applyAsInt(3) != 0) spread(source);
        if (age >= 2) {
            int start = random.applyAsInt(DIRECTIONS.length);
            for (int i = 0; i < DIRECTIONS.length; i++) {
                var target = offset(source, DIRECTIONS[(start + i) % DIRECTIONS.length]);
                if (!loaded(target)) continue;
                var previous = BlockAttachments.state(world, target);
                String id = previous.identifier();
                if (!flammable(id)) continue;
                int chance = id.endsWith("_leaves") || id.endsWith("_wool") || id.endsWith("_carpet") ? 3
                        : id.endsWith("_log") || id.endsWith("_wood") ? 12 : 6;
                if (random.applyAsInt(chance) != 0) continue;
                var event = new BlockBurnEvent(world, target, previous);
                if (events != null) events.call(event);
                if (!event.isCancelled()) world.compareAndSetBlockStateId(target, blocks.stateId(previous), air);
                break;
            }
        }
        if (world.blockStateId(source.x(), source.y(), source.z()) != current) return;
        if (age < 15) {
            var aged = shape(source, age + 1);
            world.compareAndSetBlockStateId(source, current, blocks.stateId(aged));
        }
        schedule.schedule(source, 30 + random.applyAsInt(10));
    }

    private void spread(BlockPosition source) {
        int start = random.applyAsInt(DIRECTIONS.length);
        for (int i = 0; i < DIRECTIONS.length; i++) {
            var direction = DIRECTIONS[(start + i) % DIRECTIONS.length];
            var target = offset(source, direction);
            if (!loaded(target)) continue;
            String id = BlockAttachments.state(world, target).identifier();
            if (direction[1] == 0 && flammable(id)) {
                var above = BlockAttachments.above(source);
                if (!loaded(above) || !AIR.equals(BlockAttachments.state(world, above).identifier())) continue;
                target = BlockAttachments.above(target);
            }
            if (!loaded(target) || !AIR.equals(BlockAttachments.state(world, target).identifier())
                    || !adjacentFuel(target)) continue;
            var blocks = world.blockStates();
            var fire = shape(target, 0);
            var event = new BlockSpreadEvent(world, source, target, fire);
            if (events != null) events.call(event);
            if (!event.isCancelled()) world.compareAndSetBlockStateId(target,
                    blocks.stateId(blocks.type(AIR).defaultState()), blocks.stateId(fire));
            return;
        }
    }

    private static BlockPosition offset(BlockPosition pos, int[] direction) {
        return new BlockPosition(pos.x() + direction[0], pos.y() + direction[1], pos.z() + direction[2]);
    }

    private boolean loaded(BlockPosition pos) {
        return BlockAttachments.inside(world, pos) && world.loadedChunk(pos.x() >> 4, pos.z() >> 4).isPresent();
    }

    private boolean supported(BlockPosition pos) {
        var below = BlockAttachments.below(pos);
        if (!loaded(below)) return false;
        var support = BlockAttachments.state(world, below);
        return PlayerCollision.supportsAttachment(support, true) || flammable(support.identifier());
    }

    private boolean adjacentFuel(BlockPosition position) {
        for (int[] direction : DIRECTIONS) {
            var neighbor = offset(position, direction);
            if (loaded(neighbor) && flammable(BlockAttachments.state(world, neighbor).identifier())) return true;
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
