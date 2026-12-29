package com.jaiden.steorra.core.world;

import com.jaiden.steorra.api.event.PlayerBlockPlaceEvent.Edit;
import com.jaiden.steorra.api.world.*;

import java.util.*;

public final class Portals {
    private static final String OBSIDIAN = "minecraft:obsidian";
    private static final String PORTAL = "minecraft:portal";
    private static final int MAX_INTERIOR = 21;
    private static final String FRAME = "minecraft:end_portal_frame";
    private static final String EYE = "end_portal_eye_bit";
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
            for (int axis = 0; axis < 2; axis++) {
                var result = netherFrame(world, base, 1 - axis, axis);
                if (!result.isEmpty()) return result;
            }
        }
        if (destination(worlds, world, END) == null) return List.of();
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            var center = new BlockPosition(base.x() + dx, base.y(), base.z() + dz);
            var result = horizontalFrame(world, center);
            if (!result.isEmpty()) return result;
        }
        return List.of();
    }

    private static boolean open(World world, BlockPosition pos) {
        return matches(world, pos, "minecraft:air") || matches(world, pos, "minecraft:fire");
    }

    private static List<Edit> netherFrame(World world, BlockPosition hit, int dx, int dz) {
        int y = hit.y();
        while (hit.y() - y < MAX_INTERIOR && open(world, new BlockPosition(hit.x(), y - 1, hit.z()))) y--;
        if (!matches(world, new BlockPosition(hit.x(), y - 1, hit.z()), OBSIDIAN)) return List.of();
        int x = hit.x(), z = hit.z();
        for (int i = 1; i < MAX_INTERIOR && open(world, new BlockPosition(x - dx, y, z - dz)); i++) {
            x -= dx;
            z -= dz;
        }
        if (!matches(world, new BlockPosition(x - dx, y, z - dz), OBSIDIAN)) return List.of();
        int width = 0;
        while (width < MAX_INTERIOR && open(world, new BlockPosition(x + width * dx, y, z + width * dz))) {
            if (!matches(world, new BlockPosition(x + width * dx, y - 1, z + width * dz), OBSIDIAN)) return List.of();
            width++;
        }
        if (width < 2) return List.of();
        var portal = world.blockStates().requireState(PORTAL, Map.of("portal_axis", dx == 1 ? "x" : "z"));
        var edits = new ArrayList<Edit>();
        for (int h = 0; h <= MAX_INTERIOR; h++) {
            boolean cap = matches(world, new BlockPosition(x, y + h, z), OBSIDIAN);
            if (!cap && (!matches(world, new BlockPosition(x - dx, y + h, z - dz), OBSIDIAN)
                    || !matches(world, new BlockPosition(x + width * dx, y + h, z + width * dz), OBSIDIAN))) return List.of();
            for (int i = 0; i < width; i++) {
                var pos = new BlockPosition(x + i * dx, y + h, z + i * dz);
                if (cap) {
                    if (!matches(world, pos, OBSIDIAN)) return List.of();
                } else {
                    if (!open(world, pos)) return List.of();
                    edits.add(new Edit(pos, world.blockState(pos.x(), pos.y(), pos.z()), portal));
                }
            }
            if (cap) return h >= 3 && hit.y() < y + h ? List.copyOf(edits) : List.of();
        }
        return List.of();
    }

    public static List<Edit> insertEye(WorldManager worlds, World world, BlockPosition clicked) {
        if (destination(worlds, world, END) == null || !matches(world, clicked, FRAME)) return List.of();
        var frame = world.blockState(clicked.x(), clicked.y(), clicked.z());
        if (Boolean.TRUE.equals(frame.get(EYE))) return List.of();
        var properties = new HashMap<>(frame.properties());
        properties.put(EYE, true);
        var eye = new Edit(clicked, frame, world.blockStates().requireState(FRAME, properties));
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            if (Math.max(Math.abs(dx), Math.abs(dz)) != 2 || Math.abs(dx) + Math.abs(dz) > 3) continue;
            var center = new BlockPosition(clicked.x() + dx, clicked.y(), clicked.z() + dz);
            var edits = endRing(world, center, eye);
            if (!edits.isEmpty()) return edits;
        }
        return List.of(eye);
    }

    private static List<Edit> endRing(World world, BlockPosition center, Edit eye) {
        var edits = new ArrayList<Edit>();
        edits.add(eye);
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            if (Math.abs(x) == 2 && Math.abs(z) == 2) continue;
            var p = new BlockPosition(center.x() + x, center.y(), center.z() + z);
            if (Math.abs(x) == 2 || Math.abs(z) == 2) {
                if (!matches(world, p, FRAME)) return List.of();
                var state = p.equals(eye.position()) ? eye.newState() : world.blockState(p.x(), p.y(), p.z());
                String facing = x == -2 ? "east" : x == 2 ? "west" : z == -2 ? "south" : "north";
                if (!Boolean.TRUE.equals(state.get(EYE)) || !facing.equals(state.get("minecraft:cardinal_direction")))
                    return List.of();
            } else {
                if (!open(world, p) && !matches(world, p, "minecraft:lava") && !matches(world, p, "minecraft:flowing_lava"))
                    return List.of();
                edits.add(new Edit(p, world.blockState(p.x(), p.y(), p.z()), world.blockStates().type(END).defaultState()));
            }
        }
        return List.copyOf(edits);
    }

    private static List<Edit> horizontalFrame(World world, BlockPosition base) {
        var edits = new ArrayList<Edit>();
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            var p = new BlockPosition(base.x() + x, base.y(), base.z() + z);
            if (Math.abs(x) == 2 || Math.abs(z) == 2) {
                if (!matches(world, p, OBSIDIAN)) return List.of();
            } else {
                if (!open(world, p)) return List.of();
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
        if (edits.isEmpty()) return false;
        var expected = FRAME.equals(edits.getFirst().previousState().identifier())
                ? insertEye(worlds, world, base) : ignition(worlds, world, base);
        if (!edits.equals(expected)) return false;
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
        if (FRAME.equals(old) && FRAME.equals(change.newState().identifier())) return;
        if ((!FRAME.equals(old) && !OBSIDIAN.equals(old) && !PORTAL.equals(old) && !END.equals(old)) || removing.get()) return;
        World world = change.world();
        var queue = new ArrayDeque<BlockPosition>();
        queue.add(change.position());
        removing.set(true);
        try {
            int air = world.blockStates().stateId(world.blockStates().type("minecraft:air").defaultState());
            for (int count = 0; !queue.isEmpty() && count <= MAX_INTERIOR * MAX_INTERIOR; count++) {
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
