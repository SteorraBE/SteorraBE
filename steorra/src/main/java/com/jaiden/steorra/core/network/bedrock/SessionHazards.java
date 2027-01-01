package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.item.EnchantmentRegistry.DamageKind;
import com.jaiden.steorra.api.item.EnchantmentRegistry;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.WorldManager;
import com.jaiden.steorra.core.Server;
import com.jaiden.steorra.core.gameplay.SplashPotion;
import com.jaiden.steorra.core.network.bedrock.BedrockPlayerMovement.Posture;
import com.jaiden.steorra.core.network.bedrock.packet.PlayerActorDataPacket;
import com.jaiden.steorra.core.player.PlayerCollision.ContactHazard;
import com.jaiden.steorra.core.player.PlayerCollision.HeatContact;
import com.jaiden.steorra.core.player.PlayerCollision;
import com.jaiden.steorra.core.world.PortalLink;
import com.jaiden.steorra.core.world.Portals;

import java.util.concurrent.atomic.AtomicBoolean;

final class SessionHazards {
    private final BedrockSession session;

    private static final int DROWNING_DAMAGE_INTERVAL = 20;
    private static final int LAVA_DAMAGE_INTERVAL = 10;
    static final int BURN_DAMAGE_INTERVAL = 20;
    private static final int FIRE_BURN_DURATION = 160;
    private static final int LAVA_BURN_DURATION = 300;
    short air = PlayerActorDataPacket.MAX_AIR;
    int drowningTicks;
    int respirationTicks;
    private int contactCooldown;
    int heatCooldown;
    int burnTicks;
    private volatile long peakWaitNanos;
    private long windowStart;
    private long previousPeak;
    private long currentPeak;

    long peakWaitMillis() { return peakWaitNanos / 1_000_000L; }

    void recordWait(long queued, long now) {
        long elapsed = now - windowStart;
        if (windowStart == 0 || elapsed >= 5_000_000_000L) {
            previousPeak = elapsed >= 10_000_000_000L ? 0 : currentPeak;
            windowStart = now;
            currentPeak = 0;
        }
        currentPeak = Math.max(currentPeak, now - queued);
        peakWaitNanos = Math.max(previousPeak, currentPeak);
    }

    private final AtomicBoolean hazardTickQueued = new AtomicBoolean();

    private int portalTicks;
    private int portalDelay;
    private World portalTarget;
    private PortalLink.ReturnTrip returnTrip;
    private boolean mustExitPortal;

    SessionHazards(BedrockSession session) {
        this.session = session;
    }

    void scheduleHazardTick() {
        if (!hazardTickQueued.compareAndSet(false, true)) return;
        long queued = System.nanoTime();
        session.transport.execute(() -> {
            try {
                recordWait(queued, System.nanoTime());
                session.projectiles.tickCooldowns();
                session.travel.tick();
                if (!session.transport.isClosed() && session.state() == BedrockSession.State.PLAY && session.player != null && session.player.initialized()
                        && session.player.alive()) tickHazards();
            } finally {
                hazardTickQueued.set(false);
            }
        });
    }

    private void tickPortal() {
        if (session.travel.busy()) return;
        if (portalDelay > 0) {
            portalDelay--;
            return;
        }
        Server server = Server.getInstance();
        if (server == null || server.getWorldManager() == null || session.movement.awaitingTeleport) return;
        checkPortal(server.getWorldManager());
    }

    void checkPortal(WorldManager worlds) {
        int x = (int) Math.floor(session.player.x()), z = (int) Math.floor(session.player.z());
        int y = (int) Math.floor(session.player.y() - BedrockProtocol.PLAYER_POSITION_OFFSET + 0.01);
        if (y < session.currentWorld.settings().minY() || y > session.currentWorld.settings().maxY()) return;
        var block = session.currentWorld.blockState(x, y, z).identifier();
        World target = Portals.destination(worlds, session.currentWorld, block);
        if (target == null) mustExitPortal = false;
        if (mustExitPortal) return;
        if (portalTarget != target) {
            portalTicks = 0;
            portalTarget = target;
        }
        if (target == null || ++portalTicks < (session.player.gameMode() == 1 || block.equals("minecraft:end_portal") ? 1 : 40)) return;
        portalTicks = 0;
        portalDelay = 80;
        if (!block.equals("minecraft:portal")) {
            session.transferToWorld(session.player, target, accepted -> { });
            return;
        }
        session.travel.request(session.player, target, new BlockPosition(x, y, z), returnTrip, accepted -> {});
    }

    void rememberPortal(PortalLink.ReturnTrip trip) {
        returnTrip = trip;
    }

    private void tickHazards() {
        if (session.pendingWorldChange != null) return;
        session.inventory.flushInventoryCorrection();
        session.survival.updateEquipmentSpeed();
        if (session.inventory.containerKind == SessionInventory.ContainerKind.PLUGIN) session.tracking.refreshStorage();
        tickPortal();
        boolean breathing = BedrockPlayerMovement.breathing(session.player, session.movement.posture);
        if (!breathing) {
            if (air == 0) drowningTicks++;
            else if (++respirationTicks > Math.clamp(EnchantmentRegistry.level(
                    session.player.survivalSlots().armor().getFirst(), "respiration"), 0, 3)) {
                respirationTicks = 0;
                air = BedrockPlayerMovement.remainingAir(air, false, 1);
            }
        }
        long tick = session.player.inputTick();
        if (drowningTicks >= DROWNING_DAMAGE_INTERVAL) {
            drowningTicks = 0;
            session.survival.setEating(null);
            if (session.combat.damagePlayer(2, " drowned.", tick)) return;
        }
        session.survival.tickEffects();
        if (tickHeat(tick) || tickContact(tick)) return;
        if (session.movement.updatePlayerActorData(session.movement.sprinting(), breathing)) session.publishPlayerState();
    }

    private boolean tickContact(long tick) {
        if (contactCooldown > 0) contactCooldown--;
        if (contactCooldown > 0 || !session.player.takesSurvivalDamage()) return false;
        var hazard = PlayerCollision.contactHazard(session.currentWorld, session.player.x(),
                session.player.y() - BedrockProtocol.PLAYER_POSITION_OFFSET, session.player.z(), session.movement.posture.height());
        if (hazard == ContactHazard.NONE) return false;
        boolean magma = hazard == ContactHazard.MAGMA;
        if (magma && (session.movement.posture == Posture.CROUCHING || session.survival.effectLevel(SplashPotion.FIRE_RESISTANCE) > 0
                || EnchantmentRegistry.level(session.player.survivalSlots().armor().get(3), "frost_walker") > 0)) return false;
        contactCooldown = 10;
        session.survival.setEating(null);
        return session.combat.damagePlayer(1, magma ? " discovered the floor was lava." : " was pricked to death.",
                tick, magma ? DamageKind.FIRE : DamageKind.CONTACT, null);
    }

    int protectedBurnDuration(int duration) {
        int best = 0;
        for (var piece : session.player.survivalSlots().armor())
            best = Math.max(best, EnchantmentRegistry.level(piece, "fire_protection"));
        return duration - duration * Math.min(4, best) * 15 / 100;
    }

    private boolean tickHeat(long tick) {
        if (!session.player.takesSurvivalDamage() || session.survival.effectLevel(SplashPotion.FIRE_RESISTANCE) > 0) {
            burnTicks = 0;
            heatCooldown = 0;
            return false;
        }
        if (heatCooldown > 0) heatCooldown--;
        var contact = PlayerCollision.heatContact(session.currentWorld, session.player.x(),
                session.player.y() - BedrockProtocol.PLAYER_POSITION_OFFSET, session.player.z(), session.movement.posture.height());
        burnTicks = switch (contact) {
            case WATER -> 0;
            case LAVA -> protectedBurnDuration(LAVA_BURN_DURATION);
            case FIRE -> Math.max(burnTicks, protectedBurnDuration(FIRE_BURN_DURATION));
            case NONE -> Math.max(0, burnTicks - 1);
        };
        if (burnTicks == 0 || heatCooldown > 0) return false;
        boolean lava = contact == HeatContact.LAVA;
        heatCooldown = lava ? LAVA_DAMAGE_INTERVAL : BURN_DAMAGE_INTERVAL;
        session.survival.setEating(null);
        return session.combat.damagePlayer(lava ? 4 : 1, lava ? " tried to swim in lava."
                : contact == HeatContact.FIRE ? " went up in flames." : " burned to death.", tick,
                lava || contact == HeatContact.FIRE ? DamageKind.FIRE : DamageKind.BURN, null);
    }

    void resetAirAndContact() {
        air = PlayerActorDataPacket.MAX_AIR;
        respirationTicks = 0;
        drowningTicks = 0;
        contactCooldown = 0;
    }

    void clearFire() {
        burnTicks = 0;
        heatCooldown = 0;
    }

    void finishTransfer() {
        mustExitPortal = true;
        portalTarget = null;
        portalTicks = 0;
    }
}
