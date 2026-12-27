package com.jaiden.steorra.core.world;

import com.jaiden.steorra.api.event.PlayerBlockPlaceEvent.Edit;
import com.jaiden.steorra.api.world.*;

import java.util.*;

public final class Portals {
    private static final String OBSIDIAN = "minecraft:obsidian";
    private static final String PORTAL = "minecraft:portal";
    private static final String END = "minecraft:end_portal";
    private static final int[][] DIRECTIONS = {{1,0,0},{-1,0,0},{0,0,1},{0,0,-1},{0,1,0},{0,-1,0}};
    private static final ThreadLocal<Boolean> removing = ThreadLocal.withInitial(() -> false);

    private Portals() {}

    public static World destination(WorldManager worlds, World from, String block) {
        int dimension = from.settings().dimensionId();
        int target = PORTAL.equals(block) ? 1 : END.equals(block) ? 2 : -1;
        if (target < 0) return null;
        if (dimension == target) return worlds.defaultWorld();
        if (dimension != 0) return null;
        String suffix = target == 1 ? "_nether" : "_end";
        return worlds.find(from.name() + suffix).filter(w -> w.settings().dimensionId() == target).orElse(null);
    }

    public static List<Edit> ignition(WorldManager worlds, World world, BlockPosition base) {
        if (destination(worlds, world, PORTAL) != null) {
            for (int axis = 0; axis < 2; axis++) for (int offset = 0; offset < 2; offset++) {
                int dx = 1 - axis, dz = axis;
                var edits = new ArrayList<Edit>();
                boolean valid = true;
                for (int i = -1; i <= 2 && valid; i++) for (int j = -1; j <= 3; j++) {
                    boolean side = i == -1 || i == 2, cap = j == -1 || j == 3;
                    if (side && cap) continue;
                    var p = new BlockPosition(base.x() + dx * (i - offset), base.y() + j, base.z() + dz * (i - offset));
                    if (!matches(world, p, side || cap ? OBSIDIAN : "minecraft:air")) {
                        valid = false;
                        break;
                    }
                    if (!side && !cap) edits.add(new Edit(p, world.blockState(p.x(), p.y(), p.z()),
                            world.blockStates().requireState(PORTAL, Map.of("portal_axis", axis == 0 ? "x" : "z"))));
                }
                if (valid) return List.copyOf(edits);
            }
        }
        if (destination(worlds, world, END) == null) return List.of();
        var edits = new ArrayList<Edit>();
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            var p = new BlockPosition(base.x() + x, base.y(), base.z() + z);
            if (Math.abs(x) == 2 || Math.abs(z) == 2) {
                if (!matches(world, p, OBSIDIAN)) return List.of();
            } else {
                if (!matches(world, p, "minecraft:air")) return List.of();
                edits.add(new Edit(p, world.blockState(p.x(), p.y(), p.z()), world.blockStates().type(END).defaultState()));
            }
        }
        return List.copyOf(edits);
    }

    private static boolean matches(World world, BlockPosition pos, String id) {
        return pos.y() >= world.settings().minY() && pos.y() <= world.settings().maxY()
                && world.rules().contains(pos.x(), pos.z())
                && world.blockState(pos.x(), pos.y(), pos.z()).identifier().equals(id);
    }

    public static boolean activate(WorldManager worlds, World world, BlockPosition base, List<Edit> edits) {
        if (edits.isEmpty() || !edits.equals(ignition(worlds, world, base))) return false;
        var states = world.blockStates();
        for (Edit edit : edits) {
            if (world.compareAndSetBlockStateId(edit.position(), states.stateId(edit.previousState()),
                    states.stateId(edit.newState())).isEmpty()) {
                for (Edit placed : edits) {
                    if (placed == edit) break;
                    world.compareAndSetBlockStateId(placed.position(), states.stateId(placed.newState()),
                            states.stateId(placed.previousState()));
                }
                return false;
            }
        }
        return true;
    }

    static void onChange(BlockChange change) {
        String old = change.oldState().identifier();
        if ((!OBSIDIAN.equals(old) && !PORTAL.equals(old) && !END.equals(old)) || removing.get()) return;
        World world = change.world();
        var queue = new ArrayDeque<BlockPosition>();
        queue.add(change.position());
        removing.set(true);
        try {
            int air = world.blockStates().stateId(world.blockStates().type("minecraft:air").defaultState());
            for (int count = 0; !queue.isEmpty() && count < 32; count++) {
                var origin = queue.remove();
                for (int[] d : DIRECTIONS) {
                    var p = new BlockPosition(origin.x() + d[0], origin.y() + d[1], origin.z() + d[2]);
                    if (!matches(world, p, PORTAL) && !matches(world, p, END)) continue;
                    int previous = world.blockStateId(p.x(), p.y(), p.z());
                    String id = world.blockStates().state(previous).identifier();
                    if ((PORTAL.equals(id) || END.equals(id)) && world.compareAndSetBlockStateId(p, previous, air).isPresent())
                        queue.add(p);
                }
            }
        } finally {
            removing.remove();
        }
    }
}
