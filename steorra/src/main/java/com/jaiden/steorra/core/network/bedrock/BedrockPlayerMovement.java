package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.network.bedrock.packet.PlayerActorDataPacket;
import com.jaiden.steorra.core.network.bedrock.packet.PlayerAuthInputPacket;
import com.jaiden.steorra.core.player.PlayerCollision;
import com.jaiden.steorra.core.player.SteorraPlayer;

final class BedrockPlayerMovement {
    private static final int WORLD_MARGIN = 64;
    private static final float CROUCHING_EYE_HEIGHT = 1.27F;
    private static final float SWIMMING_EYE_HEIGHT = 0.4F;

    private BedrockPlayerMovement() {}

    static boolean withinPlausibleRange(SteorraPlayer player, PlayerAuthInputPacket input, int ticks) {
        if (!PlayerCollision.insideHorizontalBounds(input.positionX(), input.positionZ())
                || !player.world().rules().containsPlayer(input.positionX(), input.positionZ())) return false;
        double x = input.positionX() - player.x();
        double y = input.positionY() - player.y();
        double z = input.positionZ() - player.z();
        double horizontalLimit = 1.25 * ticks + 1;
        return x * x + z * z <= horizontalLimit * horizontalLimit && Math.abs(y) <= 5.0 * ticks + 1;
    }

    static boolean aboveMovementLimit(World world, float y) {
        return y > world.settings().maxY() + WORLD_MARGIN;
    }

    static boolean belowVoidLimit(World world, float y) {
        return y < world.settings().minY() - WORLD_MARGIN;
    }

    static boolean blocked(SteorraPlayer player, PlayerAuthInputPacket input, Posture posture) {
        if (player.gameMode() == 6) return false;
        World world = player.world();
        double fromY = feetY(player.y());
        double toY = feetY(input.positionY());
        float height = posture.height();
        if (PlayerCollision.collides(world, input.positionX(), toY, input.positionZ(), height)) return true;
        double dx = input.positionX() - player.x();
        double dz = input.positionZ() - player.z();
        double dy = toY - fromY;
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (distance <= 0.2 || PlayerCollision.collides(world, player.x(), fromY, player.z(), height)) return false;
        int steps = (int) Math.ceil(distance / 0.2);
        for (int step = 1; step < steps; step++) {
            double fraction = (double) step / steps;
            if (!PlayerCollision.collides(world, player.x() + dx * fraction, fromY + dy * fraction,
                    player.z() + dz * fraction, height)) continue;

            if (dx != 0 && dz != 0 && dx * dx + dz * dz <= PlayerCollision.WIDTH * PlayerCollision.WIDTH
                    && Math.abs(dy) <= 0.6 && PlayerCollision.canSlideAroundCorner(world,
                    player.x(), fromY, player.z(), input.positionX(), toY, input.positionZ(), height)) return false;

            double maxRise = 0.6;
            if (Math.abs(dy) <= 0.025 || Math.abs(dy) > maxRise) return true;
            double upperY = Math.max(fromY, toY);
            for (int i = 0; i <= steps; i++) {
                double t = (double) i / steps;
                if (PlayerCollision.collides(world, player.x() + dx * t, upperY,
                        player.z() + dz * t, height)) return true;
            }
            return false;
        }
        return false;
    }

    static boolean grounded(SteorraPlayer player, PlayerAuthInputPacket input, Posture posture) {
        return player.gameMode() != 6 && posture != Posture.SWIMMING
                && (input.positionY() <= player.y() + 0.025F || input.reportsOnGround())
                && !input.hasInputFlag(PlayerAuthInputPacket.FLAG_IN_CLIENT_PREDICTED_IN_VEHICLE)
                && (PlayerCollision.grounded(player.world(), input.positionX(), feetY(input.positionY()), input.positionZ())
                || input.reportsOnGround() && PlayerCollision.hasUnmodeledSupport(
                        player.world(), input.positionX(), feetY(input.positionY()), input.positionZ()));
    }

    static Posture posture(World world, PlayerAuthInputPacket input, Posture previous) {
        double feet = feetY(input.positionY());
        double x = input.positionX(), z = input.positionZ();
        boolean sneak = input.hasInputFlag(PlayerAuthInputPacket.FLAG_SNEAKING);
        boolean wantsSwim = !input.hasInputFlag(PlayerAuthInputPacket.FLAG_STOP_SWIMMING)
                && (input.hasInputFlag(PlayerAuthInputPacket.FLAG_START_SWIMMING) || previous == Posture.SWIMMING);
        if ((wantsSwim || previous == Posture.SWIMMING) && PlayerCollision.inWater(world, x, feet + 0.2, z)) {
            if (wantsSwim || PlayerCollision.collides(world, x, feet, z, Posture.CROUCHING.height()))
                return Posture.SWIMMING;
        }
        if (sneak || previous != Posture.STANDING
                && PlayerCollision.collides(world, x, feet, z, Posture.STANDING.height())
                && !PlayerCollision.collides(world, x, feet, z, Posture.CROUCHING.height())) {
            return Posture.CROUCHING;
        }
        return Posture.STANDING;
    }

    static boolean breathing(SteorraPlayer player, Posture posture) {
        return !player.takesSurvivalDamage() || !PlayerCollision.submergedWithoutAir(player.world(),
                player.x(), feetY(player.y()) + posture.eyeHeight(), player.z());
    }

    static short remainingAir(short previous, boolean breathing, int ticks) {
        return breathing ? PlayerActorDataPacket.MAX_AIR : (short) Math.max(0, previous - ticks);
    }

    private static float feetY(float packetY) {
        return packetY - BedrockProtocol.PLAYER_POSITION_OFFSET;
    }

    enum Posture {
        STANDING(PlayerCollision.STANDING_HEIGHT, BedrockProtocol.PLAYER_POSITION_OFFSET),
        CROUCHING(PlayerCollision.CROUCHING_HEIGHT, CROUCHING_EYE_HEIGHT),
        SWIMMING(PlayerCollision.SWIMMING_HEIGHT, SWIMMING_EYE_HEIGHT);

        private final float height;
        private final float eyeHeight;

        Posture(float height, float eyeHeight) {
            this.height = height;
            this.eyeHeight = eyeHeight;
        }

        float height() { return height; }
        float eyeHeight() { return eyeHeight; }
    }
}
