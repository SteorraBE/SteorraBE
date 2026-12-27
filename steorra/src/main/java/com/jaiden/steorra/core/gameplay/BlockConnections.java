package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.api.block.BlockState;
import com.jaiden.steorra.api.world.BlockChange;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.player.PlayerCollision;

import java.util.HashMap;

public final class BlockConnections {
    private enum Kind { WALL, PANE, BARS, FENCE, NETHER_FENCE, OTHER }

    private enum Side {
        NORTH(0, -1), SOUTH(0, 1), WEST(-1, 0), EAST(1, 0);

        final int dx, dz;
        final String wall, connection;

        Side(int dx, int dz) {
            this.dx = dx;
            this.dz = dz;
            String suffix = name().toLowerCase(java.util.Locale.ROOT);
            wall = "wall_connection_type_" + suffix;
            connection = "minecraft:connection_" + suffix;
        }
    }

    private static final Side[] SIDES = Side.values();

    private BlockConnections() {}

    private static Kind kind(BlockState state) {
        String id = state.identifier();
        if (id.endsWith("_wall")) return Kind.WALL;
        if (id.endsWith("glass_pane")) return Kind.PANE;
        if (id.endsWith("_bars")) return Kind.BARS;
        if (id.equals("minecraft:nether_brick_fence")) return Kind.NETHER_FENCE;
        if (id.endsWith("_fence")) return Kind.FENCE;
        return Kind.OTHER;
    }

    private static BlockState loaded(World world, int x, int y, int z) {
        if (y < world.settings().minY() || y > world.settings().maxY()) return null;
        var chunk = world.loadedChunk(x >> 4, z >> 4).orElse(null);
        return chunk == null ? null : world.blockStates().state(chunk.blockStateId(x & 15, y, z & 15));
    }

    private static boolean connects(Kind kind, BlockState neighbor, Side side) {
        if (kind == kind(neighbor) || PlayerCollision.supportsAttachment(neighbor, false)) return true;
        if (kind == Kind.PANE || kind == Kind.BARS || !neighbor.identifier().endsWith("fence_gate")) return false;
        Object facing = neighbor.properties().get("minecraft:cardinal_direction");
        return (side.dx != 0) == ("north".equals(facing) || "south".equals(facing));
    }

    public static BlockState shape(World world, BlockPosition pos, BlockState state) {
        Kind kind = kind(state);
        if (kind == Kind.OTHER) return state;
        boolean wall = kind == Kind.WALL;
        if (!state.properties().containsKey(wall ? Side.NORTH.wall : Side.NORTH.connection)) return state;
        var properties = new HashMap<>(state.properties());
        BlockState above = wall ? loaded(world, pos.x(), pos.y() + 1, pos.z()) : null;
        boolean covered = above != null && PlayerCollision.supportsAttachment(above, false);
        int mask = 0;
        for (Side side : SIDES) {
            var neighbor = loaded(world, pos.x() + side.dx, pos.y(), pos.z() + side.dz);
            boolean joined = neighbor != null ? connects(kind, neighbor, side)
                    : wall ? !"none".equals(properties.get(side.wall)) : Boolean.TRUE.equals(properties.get(side.connection));
            if (joined) mask |= 1 << side.ordinal();
            if (wall) {
                boolean stacked = above != null && kind(above) == Kind.WALL
                        && !"none".equals(above.properties().get(side.wall));
                properties.put(side.wall, !joined ? "none" : covered || stacked ? "tall" : "short");
            } else properties.put(side.connection, joined);
        }
        if (wall) {
            boolean straight = mask == 0b0011 || mask == 0b1100;
            boolean postAbove = above != null && Boolean.TRUE.equals(above.properties().get("wall_post_bit"));
            properties.put("wall_post_bit", !straight || covered || postAbove);
        }
        return properties.equals(state.properties()) ? state : state.type().state(properties);
    }

    static void changed(BlockChange change) {
        var before = change.oldState();
        var after = change.newState();
        if (before.identifier().equals(after.identifier())) return;
        if (kind(before) == Kind.OTHER && kind(after) == Kind.OTHER
                && !before.identifier().endsWith("fence_gate") && !after.identifier().endsWith("fence_gate")
                && PlayerCollision.supportsAttachment(before, false) == PlayerCollision.supportsAttachment(after, false)) return;
        var world = change.world();
        var pos = change.position();
        if (kind(after) != Kind.OTHER) refresh(world, pos.x(), pos.y(), pos.z());
        for (Side side : SIDES) refresh(world, pos.x() + side.dx, pos.y(), pos.z() + side.dz);
        refreshBelow(world, pos.x(), pos.y() - 1, pos.z());
    }

    private static void refresh(World world, int x, int y, int z) {
        var state = loaded(world, x, y, z);
        if (state == null || kind(state) == Kind.OTHER) return;
        if (update(world, new BlockPosition(x, y, z), state) && kind(state) == Kind.WALL)
            refreshBelow(world, x, y - 1, z);
    }

    private static void refreshBelow(World world, int x, int y, int z) {
        for (; y >= world.settings().minY(); y--) {
            var state = loaded(world, x, y, z);
            if (state == null || kind(state) != Kind.WALL || !update(world, new BlockPosition(x, y, z), state)) break;
        }
    }

    private static boolean update(World world, BlockPosition pos, BlockState state) {
        var next = shape(world, pos, state);
        var registry = world.blockStates();
        return next != state && world.compareAndSetBlockStateId(pos, registry.stateId(state), registry.stateId(next)).isPresent();
    }
}
