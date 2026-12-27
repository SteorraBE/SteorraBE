package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.api.block.BlockState;
import com.jaiden.steorra.api.world.BlockChange;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.player.PlayerCollision;

import java.util.HashMap;
import java.util.Map;

public final class BlockAttachments {
    public static final String DOOR = "minecraft:wooden_door";
    public static final String TORCH = "minecraft:torch";
    public static final String CHEST = "minecraft:chest";
    public static final String ENDER_CHEST = "minecraft:ender_chest";

    private BlockAttachments() {}

    public static BlockPosition above(BlockPosition pos) {
        return new BlockPosition(pos.x(), pos.y() + 1, pos.z());
    }

    public static BlockPosition below(BlockPosition pos) {
        return new BlockPosition(pos.x(), pos.y() - 1, pos.z());
    }

    public static BlockState state(World world, BlockPosition pos) {
        return world.blockState(pos.x(), pos.y(), pos.z());
    }

    public static boolean inside(World world, BlockPosition pos) {
        return pos.y() >= world.settings().minY() && pos.y() <= world.settings().maxY();
    }

    public static boolean door(String id) {
        return id.endsWith("_door") && !id.equals("minecraft:iron_door");
    }

    public static boolean toggleable(String id) {
        return id.endsWith("fence_gate") || id.endsWith("trapdoor") && !id.equals("minecraft:iron_trapdoor");
    }

    public static boolean sign(String id) {
        return id.endsWith("standing_sign") || id.endsWith("wall_sign");
    }

    public static String signBlock(String item, boolean wall) {
        String prefix = item.substring(0, item.length() - "sign".length());
        if (prefix.equals("minecraft:oak_")) prefix = "minecraft:";
        if (prefix.equals("minecraft:dark_oak_")) prefix = "minecraft:darkoak_";
        return prefix + (wall ? "wall_sign" : "standing_sign");
    }

    public static String signItem(String block) {
        String prefix = block.substring(0, block.length() - (block.endsWith("wall_sign") ? "wall_sign" : "standing_sign").length());
        if (prefix.equals("minecraft:")) prefix = "minecraft:oak_";
        if (prefix.equals("minecraft:darkoak_")) prefix = "minecraft:dark_oak_";
        return prefix + "sign";
    }

    public static boolean upperDoor(BlockState state) {
        return Boolean.TRUE.equals(state.properties().get("upper_block_bit"));
    }

    public static BlockState changed(World world, BlockState state, Map<String, ?> changes) {
        var properties = new HashMap<>(state.properties());
        properties.putAll(changes);
        return world.blockStates().findState(state.identifier(), properties).orElse(null);
    }

    public static boolean toggleDoor(World world, BlockPosition clicked, BlockState door) {
        BlockPosition lowerPos = upperDoor(door) ? below(clicked) : clicked;
        BlockPosition upperPos = above(lowerPos);
        if (!inside(world, lowerPos) || !inside(world, upperPos)) return false;
        BlockState lower = state(world, lowerPos);
        BlockState upper = state(world, upperPos);
        if (!door(door.identifier()) || !state(world, clicked).equals(door)
                || !lower.identifier().equals(door.identifier()) || !upper.identifier().equals(door.identifier())
                || upperDoor(lower) || !upperDoor(upper)) return false;
        var toggle = Map.of("open_bit", !Boolean.TRUE.equals(lower.properties().get("open_bit")));
        BlockState newLower = changed(world, lower, toggle);
        BlockState newUpper = changed(world, upper, toggle);
        if (newLower == null || newUpper == null) return false;
        return world.compareAndSetVerticalPair(lowerPos, world.blockStates().stateId(lower),
                world.blockStates().stateId(upper), world.blockStates().stateId(newLower),
                world.blockStates().stateId(newUpper));
    }

    public static void supportChanged(BlockChange change) {
        World world = change.world();
        BlockPosition pos = change.position();
        BlockState current = state(world, pos);
        if (door(change.oldState().identifier()) && !current.identifier().equals(change.oldState().identifier())) {
            boolean upper = upperDoor(change.oldState());
            BlockPosition otherPos = upper ? below(pos) : above(pos);
            if (inside(world, otherPos)) {
                BlockState other = state(world, otherPos);
                if (other.identifier().equals(change.oldState().identifier()) && upperDoor(other) != upper) remove(world, otherPos, other);
            }
        }
        BlockPosition up = above(pos);
        if (inside(world, up) && PlayerCollision.supportsAttachment(change.oldState(), true)
                && !PlayerCollision.supportsAttachment(current, true)) {
            BlockState block = state(world, up);
            if (door(block.identifier()) && !upperDoor(block)) remove(world, up, block);
            removeTorch(world, up, "top");
        }
        if (PlayerCollision.supportsAttachment(change.oldState(), false)
                && !PlayerCollision.supportsAttachment(current, false)) {
            removeTorch(world, new BlockPosition(pos.x() + 1, pos.y(), pos.z()), "east");
            removeTorch(world, new BlockPosition(pos.x() - 1, pos.y(), pos.z()), "west");
            removeTorch(world, new BlockPosition(pos.x(), pos.y(), pos.z() + 1), "south");
            removeTorch(world, new BlockPosition(pos.x(), pos.y(), pos.z() - 1), "north");
        }
    }

    private static void removeTorch(World world, BlockPosition position, String facing) {
        BlockState state = state(world, position);
        if (state.identifier().equals(TORCH) && facing.equals(state.properties().get("torch_facing_direction"))) {
            remove(world, position, state);
        }
    }

    private static void remove(World world, BlockPosition pos, BlockState expected) {
        int air = world.blockStates().stateId(world.blockStates().type("minecraft:air").defaultState());
        world.compareAndSetBlockStateId(pos, world.blockStates().stateId(expected), air);
    }
}
