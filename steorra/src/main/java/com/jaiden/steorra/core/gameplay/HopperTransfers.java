package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.api.block.BlockState;
import com.jaiden.steorra.api.event.EventBus;
import com.jaiden.steorra.api.event.HopperTransferEvent;
import com.jaiden.steorra.api.event.HopperTransferEvent.Action;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.gameplay.BuildingStorage.Drop;
import com.jaiden.steorra.core.player.BuildingInventory.Stack;
import com.jaiden.steorra.core.player.ItemRegistry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class HopperTransfers {
    public static final String BLOCK = "minecraft:hopper";
    public static final int SIZE = 5;
    static final List<Stack> EMPTY = Collections.nCopies(SIZE, Stack.EMPTY);
    private static final List<Stack> EMPTY_CHEST = Collections.nCopies(BuildingStorage.CHEST_SIZE, Stack.EMPTY);

    private final World world;
    private final EventBus events;
    private final Map<BlockPosition, List<Stack>> hoppers;
    private final Map<BlockPosition, List<Stack>> chests;
    private final Map<BlockPosition, FurnaceState> furnaces;
    private final Map<Long, Drop> drops;
    private final Map<BlockPosition, List<Stack>> beforeReceiving = new HashMap<>();
    private boolean rejected;

    HopperTransfers(World world, EventBus events, Map<BlockPosition, List<Stack>> hoppers,
                    Map<BlockPosition, List<Stack>> chests, Map<BlockPosition, FurnaceState> furnaces,
                    Map<Long, Drop> drops) {
        this.world = world;
        this.events = events;
        this.hoppers = hoppers;
        this.chests = chests;
        this.furnaces = furnaces;
        this.drops = drops;
    }

    private BlockState loaded(BlockPosition pos) {
        if (!BlockAttachments.inside(world, pos)) return null;
        var chunk = world.loadedChunk(pos.x() >> 4, pos.z() >> 4).orElse(null);
        if (chunk == null) return null;
        return world.blockStates().state(chunk.blockStateId(pos.x() & 15, pos.y(), pos.z() & 15));
    }

    private boolean enabled(BlockState state) {
        return state != null && BLOCK.equals(state.identifier()) && !Boolean.TRUE.equals(state.properties().get("toggle_bit"));
    }

    private BlockPosition outlet(BlockPosition pos, BlockState state) {
        int face = ((Number) state.properties().getOrDefault("facing_direction", 0)).intValue();
        return switch (face) {
            case 2 -> new BlockPosition(pos.x(), pos.y(), pos.z() - 1);
            case 3 -> new BlockPosition(pos.x(), pos.y(), pos.z() + 1);
            case 4 -> new BlockPosition(pos.x() - 1, pos.y(), pos.z());
            case 5 -> new BlockPosition(pos.x() + 1, pos.y(), pos.z());
            default -> BlockAttachments.below(pos);
        };
    }

    boolean run(long now) {
        boolean changed = false;
        var positions = List.copyOf(hoppers.keySet());
        for (var pos : positions) {
            var state = loaded(pos);
            if (state == null) continue;
            if (!BLOCK.equals(state.identifier())) {
                changed |= hoppers.remove(pos) != null;
                continue;
            }
            if (!enabled(state) || hoppers.getOrDefault(pos, EMPTY).equals(EMPTY)) continue;
            changed |= move(pos, outlet(pos, state), Action.PUSH);
        }
        for (var pos : positions) {
            if (beforeReceiving.containsKey(pos) || !enabled(loaded(pos))) continue;
            var above = BlockAttachments.above(pos);
            var state = loaded(above);
            if (state == null || BLOCK.equals(state.identifier())) continue;
            changed |= move(above, pos, Action.PULL);
        }
        if (!drops.isEmpty()) {
            for (var drop : List.copyOf(drops.values())) {
                if (drop.expiresAt() <= now || drop.pickupAt() > now) continue;
                int x = (int) Math.floor(drop.x()), z = (int) Math.floor(drop.z());
                var pos = new BlockPosition(x, (int) Math.floor(drop.y() - 0.625), z);
                if (!hoppers.containsKey(pos) || beforeReceiving.containsKey(pos) || !enabled(loaded(pos))) continue;
                var above = BlockAttachments.above(pos);
                var cover = loaded(above);
                if (cover == null || !cover.identifier().equals("minecraft:air") && !FluidFlow.isFluid(cover)) continue;
                changed |= pickup(pos, above, drop);
            }
        }
        return changed;
    }

    private record Port(BlockPosition pos, BlockState block, List<Stack> slots) {}

    private Port port(BlockPosition pos) {
        var state = loaded(pos);
        if (state == null) return null;
        String id = state.identifier();
        if (BLOCK.equals(id)) return new Port(pos, state, hoppers.getOrDefault(pos, EMPTY));
        if (BlockAttachments.CHEST.equals(id)) return new Port(pos, state, chests.getOrDefault(pos, EMPTY_CHEST));
        if (FurnaceState.isFurnace(id)) return new Port(pos, state, furnaces.getOrDefault(pos, FurnaceState.EMPTY).slots());
        return null;
    }

    private void write(Port port, int slot, Stack stack) {
        var slots = new ArrayList<>(port.slots);
        slots.set(slot, stack);
        String id = port.block.identifier();
        if (BLOCK.equals(id)) hoppers.put(port.pos, List.copyOf(slots));
        else if (BlockAttachments.CHEST.equals(id)) chests.put(port.pos, List.copyOf(slots));
        else furnaces.put(port.pos, furnaces.getOrDefault(port.pos, FurnaceState.EMPTY).withSlots(slots));
    }

    private boolean move(BlockPosition from, BlockPosition to, Action action) {
        var source = port(from);
        var target = port(to);
        if (source == null || target == null) return false;
        var container = action == Action.PUSH ? target : source;
        rejected = false;
        if (transfer(source, target, action)) return true;
        if (rejected) return false;
        if (!container.block.identifier().equals(BlockAttachments.CHEST)) return false;
        var pair = ChestPair.find(world, container.pos);
        if (pair == null) return false;
        var other = port(pair.other(container.pos));
        if (other == null) return false;
        return action == Action.PUSH ? transfer(source, other, action) : transfer(other, target, action);
    }

    private boolean transfer(Port source, Port target, Action action) {
        for (int i = 0; i < source.slots.size(); i++) {
            var item = source.slots.get(i);
            if (item.count() == 0) continue;
            var original = beforeReceiving.get(source.pos);
            if (original != null && !original.get(i).sameKind(item)) continue;
            if (FurnaceState.isFurnace(source.block.identifier()) && i != FurnaceState.OUTPUT
                    && !(i == FurnaceState.FUEL && bucket(item))) continue;
            int slot = insertion(target, item, source.pos.y() > target.pos.y());
            if (slot < 0) continue;
            var moved = item.withCount(1);
            if (!allowed(action, source.pos, target.pos, moved) || !source.equals(port(source.pos))
                    || !target.equals(port(target.pos))) {
                rejected = true;
                return false;
            }
            var existing = target.slots.get(slot);
            write(source, i, item.withCount(item.count() - 1));
            write(target, slot, item.withCount(existing.count() + 1));
            if (target.block.identifier().equals(BLOCK)) beforeReceiving.putIfAbsent(target.pos, target.slots);
            return true;
        }
        return false;
    }

    private static boolean bucket(Stack item) {
        int id = ItemRegistry.MATERIALS.get(item.materialIndex()).itemId();
        return id == Bucket.EMPTY.itemId() || id == Bucket.WATER.itemId();
    }

    private int insertion(Port target, Stack item, boolean top) {
        if (FurnaceState.isFurnace(target.block.identifier())) {
            int slot = top ? FurnaceState.INPUT : FurnaceState.FUEL;
            if (top ? FurnaceState.result(item).count() == 0 : !FurnaceState.acceptsFuel(item.withCount(1))) return -1;
            if (!top && bucket(item) && target.slots.get(slot).count() != 0) return -1;
            return fits(target.slots.get(slot), item) ? slot : -1;
        }
        for (int i = 0; i < target.slots.size(); i++) if (fits(target.slots.get(i), item)) return i;
        return -1;
    }

    private static boolean fits(Stack existing, Stack item) {
        return existing.count() == 0 || existing.sameKind(item) && existing.count() < existing.maxStackSize();
    }

    private boolean pickup(BlockPosition pos, BlockPosition above, Drop drop) {
        var target = port(pos);
        if (target == null) return false;
        var item = drop.stack();
        int slot = insertion(target, item, true);
        if (slot < 0) return false;
        int current = target.slots.get(slot).count();
        int count = Math.min(item.count(), item.maxStackSize() - current);
        if (!allowed(Action.PICKUP, above, pos, item.withCount(count))
                || !target.equals(port(pos)) || !drop.equals(drops.get(drop.id()))) return false;
        if (count == item.count()) drops.remove(drop.id());
        else drops.put(drop.id(), new Drop(drop.id(), item.withCount(item.count() - count),
                drop.x(), drop.y(), drop.z(), drop.pickupAt(), drop.expiresAt(), drop.velocityY()));
        write(target, slot, item.withCount(current + count));
        beforeReceiving.putIfAbsent(pos, target.slots);
        return true;
    }

    private boolean allowed(Action action, BlockPosition from, BlockPosition to, Stack item) {
        if (events == null) return true;
        var event = new HopperTransferEvent(world, action, from, to, item);
        events.call(event);
        return !event.isCancelled();
    }
}
