package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.api.block.BlockState;
import com.jaiden.steorra.api.event.EventBus;
import com.jaiden.steorra.api.event.FluidFlowEvent;
import com.jaiden.steorra.api.event.BlockSpreadEvent;
import com.jaiden.steorra.api.world.BlockChange;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.player.PlayerCollision;

import java.util.Map;
import java.util.function.ObjIntConsumer;

public final class FluidFlow {
    private static final String AIR = "minecraft:air";
    private static final int FALLING = 8;
    private static final int UNKNOWN_EDGE_RETRY = 20;
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private final World world;
    private final boolean nether;
    private final ObjIntConsumer<BlockPosition> schedule;
    private EventBus eventBus;

    FluidFlow(World world, ObjIntConsumer<BlockPosition> schedule) {
        this.world = world;
        this.nether = world.settings().dimensionId() == 1;
        this.schedule = schedule;
    }

    void setEventBus(EventBus eventBus) { this.eventBus = eventBus; }

    private int delay(Fluid fluid) {
        return nether && fluid == Fluid.LAVA ? 10 : fluid.delay;
    }

    void changed(BlockChange change) {
        BlockPosition pos = change.position();
        Fluid oldFluid = Fluid.of(change.oldState());
        Fluid newFluid = Fluid.of(change.newState());
        if (oldFluid == null && newFluid == null && !isAir(change.oldState()) && !isAir(change.newState())) return;

        var above = BlockAttachments.above(pos);
        Fluid overhead = Fluid.of(read(above));
        if (overhead != null) {
            scheduleSides(above, delay(overhead));
            if (overhead == Fluid.WATER && isAir(change.oldState()) && !isAir(change.newState()))
                scheduleOpen(above, delay(overhead));
        }
        if (oldFluid != null || newFluid != null) {
            int delay = newFluid != null ? delay(newFluid) : delay(oldFluid);
            scheduleOpen(pos, delay);
            scheduleOpen(above, delay);
            scheduleOpen(BlockAttachments.below(pos), delay);
            scheduleSides(pos, delay);
        } else if (isAir(change.newState())) {
            int delay = overhead == null ? Integer.MAX_VALUE : delay(overhead);
            for (int[] side : SIDES) {
                Fluid adjacent = Fluid.of(read(offset(pos, side)));
                if (adjacent != null) delay = Math.min(delay, delay(adjacent));
            }
            if (delay < Integer.MAX_VALUE) schedule.accept(pos, delay);
        }
    }

    void tick(BlockPosition pos) {
        BlockState current = read(pos);
        Fluid present = Fluid.of(current);
        if (current == null || (!isAir(current) && present == null)) return;
        BlockState above = read(BlockAttachments.above(pos));
        Fluid overhead = Fluid.of(above);
        boolean unknownNeighbor = false;

        if (present == Fluid.LAVA && (overhead == Fluid.WATER || besideWater(pos))) {
            replace(pos, current, depth(current) == 0 ? "minecraft:obsidian" : "minecraft:cobblestone");
            return;
        }
        if (present == Fluid.WATER && overhead == Fluid.LAVA) {
            replace(pos, current, "minecraft:stone");
            return;
        }
        if (present != null && depth(current) == 0) return;
        if (overhead != null) {
            replace(pos, current, overhead, FALLING, BlockAttachments.above(pos));
            return;
        }

        Fluid incoming = null;
        BlockPosition incomingSource = null;
        int bestDepth = FALLING;
        int waterSources = 0;
        for (int[] side : SIDES) {
            BlockPosition from = offset(pos, side);
            if (!loaded(from)) {
                unknownNeighbor = true;
                continue;
            }
            BlockState neighbor = read(from);
            Fluid candidate = Fluid.of(neighbor);
            if (candidate == null || (present != null && candidate != present)) continue;
            int fromDepth = depth(neighbor);
            if (!nether && candidate == Fluid.WATER && fromDepth == 0 && ++waterSources == 2) {
                var floor = read(BlockAttachments.below(pos));
                if (floor != null && (Bucket.source(floor) == Bucket.WATER || PlayerCollision.supportsAttachment(floor, true))) {
                    replace(pos, current, world.blockStates().type(Bucket.WATER.liquid()).defaultState(), from);
                    return;
                }
            }
            int nextDepth = (fromDepth >= FALLING ? 0 : fromDepth) + (nether ? 1 : candidate.step);
            if (nextDepth >= FALLING || nextDepth > bestDepth || canFlowDown(from, candidate)) continue;
            if (nextDepth < bestDepth || candidate == Fluid.WATER) {
                bestDepth = nextDepth;
                incoming = candidate;
                incomingSource = from;
            }
        }
        if (incoming != null && (!unknownNeighbor || present == null || bestDepth <= depth(current))) {
            replace(pos, current, incoming, bestDepth, incomingSource);
        } else if (unknownNeighbor) {
            schedule.accept(pos, UNKNOWN_EDGE_RETRY);
        } else if (present != null) {
            replace(pos, current, AIR);
        }
    }

    private boolean besideWater(BlockPosition pos) {
        for (int[] side : SIDES) {
            if (Fluid.of(read(offset(pos, side))) == Fluid.WATER) return true;
        }
        return false;
    }

    private boolean canFlowDown(BlockPosition pos, Fluid fluid) {
        BlockState below = read(BlockAttachments.below(pos));
        return below != null && (isAir(below) || Fluid.of(below) == fluid && depth(below) != 0);
    }

    private void scheduleSides(BlockPosition pos, int delay) {
        for (int[] side : SIDES) scheduleOpen(offset(pos, side), delay);
    }

    private void scheduleOpen(BlockPosition pos, int delay) {
        if (!BlockAttachments.inside(world, pos)) return;
        BlockState state = read(pos);
        if (state == null || isAir(state) || isFluid(state)) schedule.accept(pos, delay);
    }

    private BlockState read(BlockPosition pos) {
        if (!BlockAttachments.inside(world, pos)) return null;
        var chunk = world.loadedChunk(pos.x() >> 4, pos.z() >> 4).orElse(null);
        return chunk == null ? null : chunk.blockState(pos.x() & 15, pos.y(), pos.z() & 15, world.blockStates());
    }

    private boolean loaded(BlockPosition pos) {
        return world.loadedChunk(pos.x() >> 4, pos.z() >> 4).isPresent();
    }

    private static BlockPosition offset(BlockPosition pos, int[] side) {
        return new BlockPosition(pos.x() + side[0], pos.y(), pos.z() + side[1]);
    }

    private void replace(BlockPosition pos, BlockState before, String id) {
        replace(pos, before, world.blockStates().type(id).defaultState(), null);
    }

    private void replace(BlockPosition pos, BlockState before, Fluid fluid, int depth, BlockPosition source) {
        if (Fluid.of(before) == fluid && depth(before) == depth) return;
        world.blockStates().findState(fluid.flowing, Map.of("liquid_depth", depth))
                .ifPresent(after -> replace(pos, before, after, source));
    }

    private void replace(BlockPosition pos, BlockState before, BlockState after, BlockPosition source) {
        if (eventBus != null) {
            if (source != null && isAir(before)) {
                var spread = new BlockSpreadEvent(world, source, pos, after);
                eventBus.call(spread);
                if (spread.isCancelled()) return;
            }
            var flow = new FluidFlowEvent(world, pos, before, after);
            eventBus.call(flow);
            if (flow.isCancelled()) return;
        }
        var registry = world.blockStates();
        world.compareAndSetBlockStateId(pos, registry.stateId(before), registry.stateId(after));
    }

    public static boolean isFluid(BlockState state) {
        return Fluid.of(state) != null;
    }

    public static boolean isSource(BlockState state) {
        return isFluid(state) && depth(state) == 0;
    }

    public static boolean canReplace(BlockState state) {
        return isAir(state) || isFluid(state);
    }

    private static boolean isAir(BlockState state) { return state != null && AIR.equals(state.identifier()); }

    private static int depth(BlockState state) {
        return state.properties().get("liquid_depth") instanceof Number number ? number.intValue() : 0;
    }

    private enum Fluid {
        WATER("minecraft:flowing_water", 5, 1), LAVA("minecraft:flowing_lava", 30, 2);

        private final String flowing;
        private final int delay;
        private final int step;

        Fluid(String flowing, int delay, int step) {
            this.flowing = flowing;
            this.delay = delay;
            this.step = step;
        }

        static Fluid of(BlockState state) {
            if (state == null) return null;
            return switch (state.identifier()) {
                case "minecraft:water", "minecraft:flowing_water" -> WATER;
                case "minecraft:lava", "minecraft:flowing_lava" -> LAVA;
                default -> null;
            };
        }
    }
}
