package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.core.gameplay.MobManager;
import com.jaiden.steorra.core.gameplay.CombatSettings;
import com.jaiden.steorra.core.player.PlayerCollision;
import com.jaiden.steorra.core.player.SteorraPlayer;

final class BedrockMelee {
    private static final double[] TARGET_HEIGHTS = {0.65, 0.9};

    private BedrockMelee() {}

    static int baseDamage(BedrockPlayerTracker.Snapshot attacker, int base, long now) {
        for (int level = 0; level < attacker.strength(); level++)
            base = (int) Math.floor(base * 1.3 + 1);
        for (int level = 0; level < attacker.weakness(); level++)
            base = Math.max(0, (int) Math.floor(base * 0.8 - 0.5));
        long age = now - attacker.descendingSince();
        if (attacker.descendingSince() == 0 || age < 0 || age > 250_000_000L
                || attacker.position().onGround() || attacker.metadata().swimming()
                || attacker.metadata().sprinting()) return base;
        var feet = attacker.spawnPoint();
        if (PlayerCollision.heatContact(attacker.world(), feet.x(), feet.feetY(), feet.z(),
                attacker.metadata().height()) != PlayerCollision.HeatContact.NONE) return base;
        return (int) Math.floor(base * CombatSettings.current().criticalMultiplier());
    }

    static boolean canHit(BedrockPlayerTracker.Snapshot attacker, BedrockPlayerTracker.Snapshot victim) {
        if (attacker == null || !attacker.alive() || !victim.alive() || attacker.world() != victim.world()
                || attacker.runtimeId() == victim.runtimeId() || !SteorraPlayer.isSurvivalOrAdventure(attacker.gameMode())
                || !SteorraPlayer.isSurvivalOrAdventure(victim.gameMode())) return false;
        return canReachPlayer(attacker, victim);
    }

    static boolean canReachPlayer(BedrockPlayerTracker.Snapshot attacker, BedrockPlayerTracker.Snapshot victim) {
        if (!attacker.alive() || !victim.alive() || attacker.world() != victim.world()
                || attacker.runtimeId() == victim.runtimeId() || victim.gameMode() == 6) return false;
        var to = victim.position();
        return inReach(attacker, to.x(), to.y() - BedrockProtocol.PLAYER_POSITION_OFFSET, to.z(),
                PlayerCollision.WIDTH, victim.metadata().height());
    }

    static boolean canHit(BedrockPlayerTracker.Snapshot attacker, MobManager.Mob cow) {
        return SteorraPlayer.isSurvivalOrAdventure(attacker.gameMode()) && canReachMob(attacker, cow);
    }

    static boolean canReachMob(BedrockPlayerTracker.Snapshot player, MobManager.Mob cow) {
        return player.alive() && player.world() == cow.world()
                && inReach(player, cow.x(), cow.feetY(), cow.z(), cow.width(), cow.height());
    }

    private static boolean inReach(BedrockPlayerTracker.Snapshot attacker, double targetX, double feet,
                                   double targetZ, double width, double targetHeight) {
        var from = attacker.position();
        double eyeY = from.y() - BedrockProtocol.PLAYER_POSITION_OFFSET
                + (attacker.metadata().swimming() ? 0.4 : attacker.metadata().crouching() ? 1.27 : 1.62);
        double radius = width / 2;
        double x = Math.clamp((double) from.x(), targetX - radius, targetX + radius);
        double z = Math.clamp((double) from.z(), targetZ - radius, targetZ + radius);
        double dx = x - from.x();
        double dz = z - from.z();
        double reach = CombatSettings.current().reach();
        double remaining = reach * reach - dx * dx - dz * dz;
        if (remaining < 0) return false;
        for (int i = -1; i < TARGET_HEIGHTS.length; i++) {
            double y = i < 0 ? Math.clamp(eyeY, feet + 0.01, feet + targetHeight - 0.01)
                    : feet + targetHeight * TARGET_HEIGHTS[i];
            double dy = y - eyeY;
            if (dy * dy <= remaining
                    && PlayerCollision.meleeLineClear(attacker.world(), from.x(), eyeY, from.z(), x, y, z)) return true;
        }
        return false;
    }
}
