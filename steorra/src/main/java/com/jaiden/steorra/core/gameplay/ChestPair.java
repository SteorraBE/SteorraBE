package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.api.block.BlockState;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;

public record ChestPair(BlockPosition first, BlockPosition second) {
    public BlockPosition other(BlockPosition position) {
        return first.equals(position) ? second : first;
    }

    private static BlockPosition side(BlockPosition pos, BlockState state, int offset) {
        Object facing = state.properties().get("minecraft:cardinal_direction");
        boolean alongZ = "east".equals(facing) || "west".equals(facing);
        return new BlockPosition(pos.x() + (alongZ ? 0 : offset), pos.y(), pos.z() + (alongZ ? offset : 0));
    }

    private static boolean matches(World world, BlockPosition pos, BlockState state, int offset) {
        var neighbor = side(pos, state, offset);
        return world.loadedChunk(neighbor.x() >> 4, neighbor.z() >> 4).isPresent()
                && BlockAttachments.state(world, neighbor).equals(state);
    }

    public static boolean canPlace(World world, BlockPosition pos, BlockState state) {
        boolean left = matches(world, pos, state, -1);
        boolean right = matches(world, pos, state, 1);
        if (left && right) return false;
        if (left) return !matches(world, pos, state, -2);
        return !right || !matches(world, pos, state, 2);
    }

    public static ChestPair find(World world, BlockPosition pos) {
        var state = BlockAttachments.state(world, pos);
        if (!state.identifier().equals(BlockAttachments.CHEST)) return null;
        boolean left = matches(world, pos, state, -1);
        boolean right = matches(world, pos, state, 1);
        if (left == right || matches(world, pos, state, left ? -2 : 2)) return null;
        return left ? new ChestPair(side(pos, state, -1), pos) : new ChestPair(pos, side(pos, state, 1));
    }
}
