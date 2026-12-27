package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.network.bedrock.BedrockProtocol;
import com.jaiden.steorra.core.player.PlayerCollision;
import com.jaiden.steorra.core.player.SteorraPlayer;

import java.util.List;

public record ExperienceOrb(long id, int points, float x, float y, float z, float velocityY, int age) {
    static final int LIFETIME = 6000;
    static final int PICKUP_DELAY = 10;

    public ExperienceOrb {
        if (points < 1 || !Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)
                || !Float.isFinite(velocityY) || age < 0 || age >= LIFETIME)
            throw new IllegalArgumentException("Invalid experience orb");
    }

    boolean loaded(World world) {
        return world.loadedChunk((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4).isPresent();
    }

    private static float targetY(SteorraPlayer player) {
        return player.y() - BedrockProtocol.PLAYER_POSITION_OFFSET + 0.75F;
    }

    private float distanceSquared(SteorraPlayer player) {
        float dx = player.x() - x, dy = targetY(player) - y, dz = player.z() - z;
        return dx * dx + dy * dy + dz * dz;
    }

    private static boolean eligible(World world, SteorraPlayer player) {
        return player.world() == world && !player.closed() && player.initialized()
                && player.alive() && player.takesSurvivalDamage();
    }

    SteorraPlayer nearest(World world, List<SteorraPlayer> players) {
        if (age < PICKUP_DELAY) return null;
        float best = 64;
        SteorraPlayer nearest = null;
        for (var player : players) {
            if (!eligible(world, player)) continue;
            float distance = distanceSquared(player);
            if (distance < best || distance == best && nearest != null && player.entityRuntimeId() < nearest.entityRuntimeId()) {
                nearest = player;
                best = distance;
            }
        }
        return nearest;
    }

    boolean collectible(World world, SteorraPlayer player) {
        return age >= PICKUP_DELAY && eligible(world, player) && distanceSquared(player) <= 1.44F
                && clear(world, player.x(), targetY(player), player.z());
    }

    private boolean clear(World world, float tx, float ty, float tz) {
        for (int cx = (int) Math.floor(Math.min(x, tx) - 0.02) >> 4; cx <= (int) Math.floor(Math.max(x, tx) + 0.02) >> 4; cx++)
            for (int cz = (int) Math.floor(Math.min(z, tz) - 0.02) >> 4; cz <= (int) Math.floor(Math.max(z, tz) + 0.02) >> 4; cz++)
                if (world.loadedChunk(cx, cz).isEmpty()) return false;
        return PlayerCollision.unobstructed(world, x, y, z, tx, ty, tz);
    }

    ExperienceOrb advance(World world, SteorraPlayer target) {
        if (age + 1 >= LIFETIME || y < world.settings().minY() - 64) return null;
        if (target != null) {
            float scale = Math.min(1, 0.35F / Math.max(0.01F, (float) Math.sqrt(distanceSquared(target))));
            float tx = x + (target.x() - x) * scale;
            float ty = y + (targetY(target) - y) * scale;
            float tz = z + (target.z() - z) * scale;
            if (clear(world, tx, ty, tz)) return new ExperienceOrb(id, points, tx, ty, tz, 0, age + 1);
            if (ty > y && clear(world, x, ty, z)) return new ExperienceOrb(id, points, x, ty, z, 0, age + 1);
        }
        float velocity = Math.max(-1F, velocityY - 0.03F);
        float nextY = velocity > 0 ? (clear(world, x, y + velocity, z) ? y + velocity : y)
                : PlayerCollision.dropFloor(world, x, y, z, y + velocity);
        return new ExperienceOrb(id, points, x, nextY, z, nextY == y ? 0 : velocity * 0.98F, age + 1);
    }
}
