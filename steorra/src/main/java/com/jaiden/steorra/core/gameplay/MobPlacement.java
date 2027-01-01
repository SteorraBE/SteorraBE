package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.gameplay.MobManager.SpawnPoint;
import com.jaiden.steorra.core.gameplay.MobNavigation.Point;
import com.jaiden.steorra.core.player.PlayerCollision;

final class MobPlacement {
    private static final int SPAWN_HEIGHT_RANGE = 8;
    private MobPlacement() {}

    static Integer grassSurface(SpawnPoint anchor, int x, int z) {
        var world = anchor.world();
        var loaded = world.loadedChunk(chunkAt(x), chunkAt(z));
        if (loaded.isEmpty()) return null;
        var chunk = loaded.get();
        int localX = Math.floorMod(x, 16);
        int localZ = Math.floorMod(z, 16);
        int referenceY = (int) Math.floor(anchor.feetY());
        int top = Math.min(chunk.maxY() - 1, referenceY + SPAWN_HEIGHT_RANGE);
        int bottom = Math.max(chunk.minY() + 1, referenceY - SPAWN_HEIGHT_RANGE);
        int air = chunk.airStateId();
        var registry = world.blockStates();
        for (int y = top; y >= bottom; y--) {
            if (chunk.blockStateId(localX, y, localZ) == air && chunk.blockStateId(localX, y + 1, localZ) == air
                    && chunk.blockState(localX, y - 1, localZ, registry).identifier().equals("minecraft:grass_block")) {
                return y;
            }
        }
        return null;
    }

    static Integer darkSurface(SpawnPoint anchor, int x, int z) {
        var world = anchor.world();
        var loaded = world.loadedChunk(chunkAt(x), chunkAt(z));
        if (loaded.isEmpty()) return null;
        var chunk = loaded.get();
        int lx = Math.floorMod(x, 16), lz = Math.floorMod(z, 16);
        int reference = (int) Math.floor(anchor.feetY());
        int air = chunk.airStateId();
        for (int y = Math.min(chunk.maxY() - 1, reference + SPAWN_HEIGHT_RANGE);
             y >= Math.max(chunk.minY() + 1, reference - SPAWN_HEIGHT_RANGE); y--) {
            if (chunk.blockStateId(lx, y, lz) != air || chunk.blockStateId(lx, y + 1, lz) != air
                    || chunk.blockStateId(lx, y - 1, lz) == air) continue;
            if (canStand(MobSpecies.ZOMBIE, world, x + 0.5F, y, z + 0.5F, false)
                    && WorldLight.isDark(world, x, y + 1, z)) return y;
        }
        return null;
    }

    static boolean validCustomPosition(MobSpecies species, World world, float x, float y, float z) {
        return !world.closed() && Float.isFinite(y) && PlayerCollision.insideHorizontalBounds(x, z)
                && world.rules().containsPlayer(x, z) && y > world.settings().minY() && y < world.settings().maxY()
                && canStand(species, world, x, y, z, false);
    }

    static boolean canStand(MobSpecies species, World world, float x, float feetY, float z, boolean baby) {
        float width = baby ? species.width() * 0.5F : species.width();
        float height = baby ? species.height() * 0.5F : species.height();
        return MobNavigation.canStand(world, new Point(x, feetY, z), width, height);
    }

    static int chunkAt(double coordinate) {
        return Math.floorDiv((int) Math.floor(coordinate), 16);
    }
}
