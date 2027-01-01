package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.core.network.bedrock.BedrockPlayerTracker.Projectile;
import com.jaiden.steorra.core.player.PlayerCollision;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class ProjectileTrace {
    record Hit(double time, BlockPosition position, long target, boolean mob) {}

    private final Projectile shot;
    private final PlayerCollision.Segment path;
    private final List<Hit> hits = new ArrayList<>();
    private double water = Double.POSITIVE_INFINITY;
    private double boundary = Double.POSITIVE_INFINITY;

    ProjectileTrace(Projectile shot) {
        this.shot = shot;
        path = new PlayerCollision.Segment(shot.x(), shot.y(), shot.z(),
                shot.velocityX(), shot.velocityY(), shot.velocityZ());
        terrain();
    }

    float x(double t) { return (float) (shot.x() + shot.velocityX() * t); }
    float y(double t) { return (float) (shot.y() + shot.velocityY() * t); }
    float z(double t) { return (float) (shot.z() + shot.velocityZ() * t); }
    double waterEntry() { return water; }
    boolean wet(double t) { return water <= t; }
    boolean outside(double t) { return boundary <= t; }

    private void terrain() {
        var world = shot.world();
        int x0 = floor(shot.x()), y0 = floor(shot.y()), z0 = floor(shot.z());
        int x1 = floor((double) shot.x() + shot.velocityX());
        int y1 = floor((double) shot.y() + shot.velocityY());
        int z1 = floor((double) shot.z() + shot.velocityZ());
        for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++) {
            for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++) {
                boolean loaded = world.loadedChunk(x >> 4, z >> 4).isPresent();
                for (int y = Math.min(y0, y1) - 1; y <= Math.max(y0, y1); y++) {
                    if (!loaded || y < world.settings().minY() || y > world.settings().maxY()) {
                        boundary = Math.min(boundary, path.entry(x, y, z, x + 1, y + 1, z + 1));
                        continue;
                    }

                    if (path.entry(x, y, z, x + 1, y + 1.5, z + 1) > 1) continue;
                    var state = world.blockState(x, y, z);
                    water = Math.min(water, path.waterEntry(world, state, x, y, z));
                    double time = path.blockEntry(world, state, x, y, z);
                    if (time <= 1) hits.add(new Hit(time, new BlockPosition(x, y, z), 0, false));
                }
            }
        }
    }

    void target(long id, boolean mob, double x, double y, double z, double width, double height) {
        double radius = width / 2 + 0.125;
        double time = path.entry(x - radius, y - 0.125, z - radius, x + radius, y + height + 0.125, z + radius);
        if (time <= 1) hits.add(new Hit(time, new BlockPosition(floor(x(time)), floor(y(time)), floor(z(time))), id, mob));
    }

    List<Hit> orderedHits() {
        if (hits.size() > 1) hits.sort(Comparator.comparingDouble(Hit::time));
        return hits;
    }

    private static int floor(double n) { return (int) Math.floor(n); }
}
