package com.jaiden.steorra.core.world;

import com.jaiden.steorra.api.event.PlayerBlockPlaceEvent.Edit;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.player.PlayerCollision;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public record PortalLink(BlockPosition feet, List<Edit> frame) {
    private static final int RADIUS = 12;

    public record ReturnTrip(World world, BlockPosition origin, BlockPosition arrival) {}

    public static PortalLink resolve(World target, BlockPosition from, ReturnTrip previous) {
        if (previous != null && previous.world() == target) {
            var p = previous.origin();
            var arrival = previous.arrival();
            if (Math.abs(from.x() - arrival.x()) + Math.abs(from.z() - arrival.z()) <= 1
                    && Math.abs(from.y() - arrival.y()) <= 2
                    && target.blockState(p.x(), p.y(), p.z()).identifier().equals("minecraft:portal")
                    && PlayerCollision.safeLanding(target, p)) return new PortalLink(p, List.of());
        }
        return resolve(target, from);
    }

    public static PortalLink resolve(World target, BlockPosition from) {
        boolean intoNether = target.settings().dimensionId() == 1;
        int limit = target.rules().borderRadius();
        if (limit == 0) limit = 29_999_980;
        int x = scaled(from.x(), intoNether, limit);
        int z = scaled(from.z(), intoNether, limit);
        int minY = target.settings().minY() + 1;
        int maxY = target.settings().maxY() - 3;
        int y = Math.clamp(from.y(), minY, maxY);
        BlockPosition nearest = null;
        long best = Long.MAX_VALUE;
        var states = target.blockStates();
        int defaultPortal = states.stateId(states.type("minecraft:portal").defaultState());
        int portalX = states.stateId(states.requireState("minecraft:portal", Map.of("portal_axis", "x")));
        int portalZ = states.stateId(states.requireState("minecraft:portal", Map.of("portal_axis", "z")));
        for (int i = x - RADIUS; i <= x + RADIUS; i++) for (int j = z - RADIUS; j <= z + RADIUS; j++) {
            if (!target.rules().contains(i, j)) continue;
            int horizontal = (i - x) * (i - x) + (j - z) * (j - z);
            if (horizontal >= best) continue;
            var chunk = target.chunk(i >> 4, j >> 4);
            for (int h = minY; h <= maxY; h++) {
                int id = chunk.blockStateId(i & 15, h, j & 15);
                if (id != defaultPortal && id != portalX && id != portalZ) continue;
                long distance = horizontal + (long) (h - y) * (h - y);
                if (distance >= best) continue;
                var p = new BlockPosition(i, h, j);
                if (PlayerCollision.safeLanding(target, p)) {
                    nearest = p;
                    best = distance;
                }
            }
        }
        if (nearest != null) return new PortalLink(nearest, List.of());
        for (int delta = 0; delta <= maxY - minY; delta++) {
            for (int height : new int[]{y - delta, y + delta}) {
                if (height <= minY || height > maxY || !target.rules().contains(x - 1, z - 1)
                        || !target.rules().contains(x + 2, z + 1)) continue;
                var p = new BlockPosition(x, height, z);
                if (!target.blockState(x, height, z).identifier().equals("minecraft:air")
                        || !PlayerCollision.safeLanding(target, new BlockPosition(x, height - 1, z))) continue;
                var frame = plan(target, p);
                if (!frame.isEmpty()) return new PortalLink(p, frame);
            }
        }
        return new PortalLink(target.spawn(), List.of());
    }

    private static int scaled(int value, boolean intoNether, int limit) {
        long scaled = intoNether ? Math.floorDiv(value, 8) : (long) value * 8;
        return Math.clamp(scaled, -limit + 2, limit - 3);
    }

    private static List<Edit> plan(World world, BlockPosition p) {
        var frame = new ArrayList<Edit>();
        var states = world.blockStates();
        var obsidian = states.type("minecraft:obsidian").defaultState();
        var portal = states.requireState("minecraft:portal", Map.of("portal_axis", "x"));
        for (int x = -1; x <= 2; x++) for (int y = -1; y <= 3; y++) {
            var pos = new BlockPosition(p.x() + x, p.y() + y, p.z());
            var old = world.blockState(pos.x(), pos.y(), pos.z());
            if (!old.identifier().equals("minecraft:air")) return List.of();
            boolean edge = x == -1 || x == 2 || y == -1 || y == 3;
            frame.add(new Edit(pos, old, edge ? obsidian : portal));
        }
        for (int dz : new int[]{-1, 1})
            if (PlayerCollision.safeLanding(world, new BlockPosition(p.x(), p.y() - 1, p.z() + dz)))
                return List.copyOf(frame);
        return List.of();
    }

    public boolean create(World world) {
        var states = world.blockStates();
        int applied = 0;
        for (var edit : frame) {
            if (world.compareAndSetBlockStateId(edit.position(), states.stateId(edit.previousState()),
                    states.stateId(edit.newState())).isEmpty()) {
                while (applied > 0) {
                    var rollback = frame.get(--applied);
                    world.compareAndSetBlockStateId(rollback.position(), states.stateId(rollback.newState()),
                            states.stateId(rollback.previousState()));
                }
                return false;
            }
            applied++;
        }
        return true;
    }
}
