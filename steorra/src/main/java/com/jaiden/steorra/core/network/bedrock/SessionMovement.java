package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.event.BlockBreakCompleteEvent;
import com.jaiden.steorra.api.event.PlayerLocation;
import com.jaiden.steorra.api.event.PlayerMoveEvent;
import com.jaiden.steorra.api.item.EnchantmentRegistry.DamageKind;
import com.jaiden.steorra.api.item.EnchantmentRegistry;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.core.gameplay.PlayerBlockBreakProcessor;
import com.jaiden.steorra.core.network.NetworkPolicy;
import com.jaiden.steorra.core.player.PlayerCollision;
import com.jaiden.steorra.core.gameplay.block.MiningTool;
import com.jaiden.steorra.core.network.bedrock.BedrockPlayerMovement.Posture;
import com.jaiden.steorra.core.network.bedrock.packet.AnimatePacket;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockInventory;
import com.jaiden.steorra.core.network.bedrock.packet.CorrectPlayerMovePredictionPacket;
import com.jaiden.steorra.core.network.bedrock.packet.MovePlayerPacket;
import com.jaiden.steorra.core.network.bedrock.packet.SetActorMotionPacket;
import com.jaiden.steorra.core.network.bedrock.packet.PlayerActionPacket;
import com.jaiden.steorra.core.network.bedrock.packet.PlayerActionType;
import com.jaiden.steorra.core.network.bedrock.packet.PlayerActorDataPacket;
import com.jaiden.steorra.core.network.bedrock.packet.ClientMovementPredictionSyncPacket;
import com.jaiden.steorra.core.network.bedrock.packet.PlayerAuthInputPacket;
import com.jaiden.steorra.core.player.ItemRegistry;
import com.jaiden.steorra.core.player.SteorraPlayer;

import java.util.concurrent.TimeUnit;

final class SessionMovement {
    private final BedrockSession session;

    private static final long CORRECTION_INTERVAL = TimeUnit.MILLISECONDS.toNanos(125);
    private static final long TELEPORT_RETRY_INTERVAL = TimeUnit.SECONDS.toNanos(1);
    private final NetworkPolicy.Bucket predictionResyncs = new NetworkPolicy.Bucket(1, 1);
    private final MovementBudget movementBudget = new MovementBudget();
    PlayerAuthInputPacket lastPlayerAuthInput;
    long lastPlayerInputTick;
    private boolean playerAuthInputSeen;
    Posture posture = Posture.STANDING;
    PlayerActorDataPacket lastActorData;
    private long lastCorrectionNanos;
    boolean awaitingTeleport;
    private long lastTeleportNanos;
    private long lastSwingNanos;
    private float strafeX, strafeZ;
    private long lastStepNanos;

    SessionMovement(BedrockSession session) {
        this.session = session;
    }

    void sendKnockback(float x, float lift, float z) {
        double push = Math.hypot(x, z);
        if (push > 0 && lastStepNanos != 0 && System.nanoTime() - lastStepNanos < TimeUnit.MILLISECONDS.toNanos(150)) {
            double side = Math.clamp((strafeZ * x - strafeX * z) / push * 0.25, -push * 0.2, push * 0.2);
            double forward = Math.sqrt(push * push - side * side);
            sendMotion((float) ((x * forward - z * side) / push), lift, (float) ((z * forward + x * side) / push));
        } else {
            sendMotion(x, lift, z);
        }
    }

    void sendMotion(float x, float y, float z) {
        lastStepNanos = 0;
        var motion = new SetActorMotionPacket(session.player.entityRuntimeId(), x, y, z, session.player.inputTick());
        session.sendPacket(motion, true);
        if (session.playerTracker != null) session.playerTracker.relayVisible(session, motion);
    }

    void handleAnimate(AnimatePacket packet) {
        if (session.state() != BedrockSession.State.PLAY) return;
        if (session.player == null || packet.actorRuntimeId() != session.player.entityRuntimeId()) {
            throw new IllegalArgumentException("Unexpected Animate runtime ID " + packet.actorRuntimeId());
        }
        if (session.playerTracker == null || !session.player.initialized() || !session.player.alive() || packet.action() != AnimatePacket.SWING) return;
        long now = System.nanoTime();
        if (lastSwingNanos != 0 && now - lastSwingNanos < TimeUnit.MILLISECONDS.toNanos(50)) return;
        lastSwingNanos = now;
        session.playerTracker.swing(session, new AnimatePacket(AnimatePacket.SWING, session.player.entityRuntimeId(),
                0, null, packet.hand()));
    }

    void handlePlayerAction(PlayerActionPacket packet) {
        if (session.state() == BedrockSession.State.AWAITING_START_GAME) return;
        if (session.state() != BedrockSession.State.PLAY) {
            throw new IllegalArgumentException("PlayerAction received in state " + session.state());
        }
        if (session.player == null || packet.playerRuntimeId() != session.player.entityRuntimeId()) {
            throw new IllegalArgumentException("Unexpected PlayerAction runtime ID " + packet.playerRuntimeId());
        }

        PlayerActionType actionType = PlayerActionType.fromWireValue(packet.action());
        if (actionType == PlayerActionType.LEGACY_SET_ENCHANTMENT_SEED) return;
        if (actionType == PlayerActionType.CHANGE_DIMENSION_ACK) return;
        if (session.pendingWorldChange != null) return;
        if (!session.player.alive()) {
            if (actionType == PlayerActionType.RESPAWN && session.currentWorld != null) session.moveToWorldSpawn(lastPlayerInputTick, true);
            return;
        }
        if (actionType == PlayerActionType.START_FLYING || actionType == PlayerActionType.STOP_FLYING) {
            session.client.flight(actionType == PlayerActionType.START_FLYING);
            return;
        }
        if (actionType != PlayerActionType.CREATIVE_DESTROY_BLOCK || session.currentWorld == null || session.player.gameMode() != 1) {
            return;
        }

        var removed = session.building.blockBreakProcessor.handleCreativeDestroy(session.player, packet.blockPosition());
        if (removed.isEmpty()) {
            var position = new BlockPosition(packet.blockPosition().x(), packet.blockPosition().y(),
                    packet.blockPosition().z());
            if (BedrockBuilding.inReach(session.player, position)) session.chunks.sendAuthoritativeBlock(position);
        } else if (session.events() != null) {
            var change = removed.orElseThrow();
            session.events().call(new BlockBreakCompleteEvent(session.player, session.currentWorld, change.position(), change.oldState()));
        }
    }

    void handlePredictionSync(ClientMovementPredictionSyncPacket packet) {
        var player = session.player;
        if (player == null || !player.initialized() || !player.alive() || session.pendingWorldChange != null
                || awaitingTeleport || packet.entityUniqueId() != player.entityUniqueId()) return;
        boolean flightMismatch = packet.flying() != session.client.flying();
        boolean boxMismatch = lastActorData != null && (Math.abs(packet.width() - PlayerCollision.WIDTH) > 0.001F
                || Math.abs(packet.height() - lastActorData.height()) > 0.001F);
        if ((!flightMismatch && !boxMismatch) || !predictionResyncs.take(1, System.nanoTime())) return;
        if (flightMismatch) session.sendAbilities();
        if (boxMismatch) session.sendPacket(lastActorData, true);
    }

    void handlePlayerAuthInput(PlayerAuthInputPacket packet) {
        if (session.state() != BedrockSession.State.PLAY) {
            throw new IllegalArgumentException("PlayerAuthInput received in state " + session.state());
        }
        if (!packet.hasFiniteMovement()) {
            throw new IllegalArgumentException("PlayerAuthInput contains non-finite movement data");
        }

        if (playerAuthInputSeen && Long.compareUnsigned(packet.inputTick(), lastPlayerInputTick) <= 0) {
            return;
        }

        if (session.player == null || session.currentWorld == null) {
            throw new IllegalStateException("PlayerAuthInput arrived before player creation");
        }
        if (session.pendingWorldChange != null || !session.player.alive()) {
            rejectActions(packet);
            return;
        }
        int ticks = playerAuthInputSeen ? ticksBetween(packet.inputTick(), lastPlayerInputTick) : 1;
        lastPlayerInputTick = packet.inputTick();
        if (!playerAuthInputSeen) {
            playerAuthInputSeen = true;
            System.out.println("[Bedrock] PlayerAuthInput active for " + session.player.username()
                    + " (inputMode=" + packet.inputMode() + ", playMode=" + packet.playMode() + ")");
        }

        if (awaitingTeleport && !acknowledgesTeleport(packet)) {
            rejectActions(packet);
            return;
        }
        session.client.latencyMonitor.input(System.nanoTime());
        if (packet.hasInputFlag(PlayerAuthInputPacket.FLAG_STOP_FLYING)) session.client.flight(false);
        else if (packet.hasInputFlag(PlayerAuthInputPacket.FLAG_START_FLYING)) session.client.flight(true);
        if (!BedrockPlayerMovement.withinPlausibleRange(session.player, packet, ticks)) {
            sendMovementCorrection(packet);
            return;
        }
        if (BedrockPlayerMovement.aboveMovementLimit(session.currentWorld, packet.positionY())) {
            sendMovementCorrection(packet);
            return;
        }
        if (BedrockPlayerMovement.belowVoidLimit(session.currentWorld, packet.positionY())) {
            rejectActions(packet);
            if (session.player.takesSurvivalDamage()) {
                session.combat.damagePlayer(SteorraPlayer.MAX_HEALTH, " fell out of the world.",
                        packet.inputTick(), DamageKind.VOID, null);
            }
            else session.moveToWorldSpawn(packet.inputTick(), false);
            return;
        }

        if (!movementBudget.allow(packet.positionX() - session.player.x(), packet.positionY() - session.player.y(),
                packet.positionZ() - session.player.z(), session.player.takesSurvivalDamage(), System.nanoTime())) {
            sendMovementCorrection(packet);
            return;
        }

        if (session.canBuild()) {
            int heldSlot = session.player.selectedSlot();
            var held = session.player.activeInventory().slots().get(heldSlot);
            session.building.blockBreakProcessor.setMiningTool(session.currentWorld, held.count() == 0 ? MiningTool.HAND
                    : ItemRegistry.MATERIALS.get(held.materialIndex()).miningTool(), held);
            PlayerBlockBreakProcessor.HandleResult breakResult = session.building.blockBreakProcessor.handle(session.player, packet);
            for (BlockPosition correction : breakResult.corrections()) session.chunks.sendAuthoritativeBlock(correction);
            if (session.player.takesSurvivalDamage()) {
                if (!breakResult.broken().isEmpty()) session.survival.exertAndSync(0.005F * breakResult.broken().size());
                for (var mined : breakResult.broken()) {
                    if (!mined.harvested()) continue;
                    if (session.storage != null) session.storage.dropMinedBlock(mined.change(), held);
                    if (EnchantmentRegistry.level(held, "silk_touch") > 0) continue;
                    int experience = switch (mined.change().oldState().identifier()) {
                        case "minecraft:coal_ore", "minecraft:deepslate_coal_ore" -> 1;
                        case "minecraft:diamond_ore", "minecraft:deepslate_diamond_ore",
                                "minecraft:emerald_ore", "minecraft:deepslate_emerald_ore" -> 5;
                        case "minecraft:lapis_ore", "minecraft:deepslate_lapis_ore",
                                "minecraft:redstone_ore", "minecraft:deepslate_redstone_ore",
                                "minecraft:lit_redstone_ore", "minecraft:lit_deepslate_redstone_ore" -> 3;
                        default -> 0;
                    };
                    var pos = mined.change().position();
                    if (session.storage != null && experience > 0)
                        session.storage.dropExperience(experience, pos.x() + 0.5F, pos.y() + 0.75F, pos.z() + 0.5F);
                }
            }
            if (session.events() != null) for (var mined : breakResult.broken()) {
                var change = mined.change();
                session.events().call(new BlockBreakCompleteEvent(session.player, session.currentWorld, change.position(), change.oldState()));
            }
            if (!held.equals(session.player.activeInventory().slots().get(heldSlot))) {
                session.sendPacket(new BedrockInventory.HotbarItem(heldSlot, BedrockBuilding.stack(session.player, heldSlot, session.blockRuntimeIds)), true);
                if (session.player.initialized()) session.publishPlayerState();
            }
        }

        Posture nextPosture = BedrockPlayerMovement.posture(session.currentWorld, packet, posture);
        if (BedrockPlayerMovement.blocked(session.player, packet, nextPosture)) {
            sendMovementCorrection(packet);
            return;
        }
        int previousChunkX = session.player.chunkX();
        int previousChunkZ = session.player.chunkZ();
        float previousY = session.player.y();
        float dx = packet.positionX() - session.player.x();
        float dz = packet.positionZ() - session.player.z();
        strafeX = dx / ticks;
        strafeZ = dz / ticks;
        lastStepNanos = System.nanoTime();
        boolean jumped = session.player.onGround() && packet.positionY() > previousY + 0.025F
                && packet.hasInputFlag(PlayerAuthInputPacket.FLAG_START_JUMPING);
        if (session.events() != null && (session.player.x() != packet.positionX() || session.player.y() != packet.positionY()
                || session.player.z() != packet.positionZ() || session.player.yaw() != packet.yaw()
                || session.player.pitch() != packet.pitch())) {
            var move = new PlayerMoveEvent(session.player, new PlayerLocation(session.currentWorld, session.player.x(), session.player.y(), session.player.z(),
                    session.player.yaw(), session.player.pitch()), new PlayerLocation(session.currentWorld,
                    packet.positionX(), packet.positionY(), packet.positionZ(), packet.yaw(), packet.pitch()));
            session.events().call(move);
            if (move.isCancelled()) {
                sendMovementCorrection(packet);
                return;
            }
        }
        if (packet.stackRequest() != null) session.stacks.handle(java.util.List.of(packet.stackRequest()));
        session.building.handleItemUse(packet.itemUse(), packet.yaw(), packet.pitch(), nextPosture == Posture.CROUCHING);

        movementBudget.consume(packet.positionX() - session.player.x(), packet.positionY() - session.player.y(),
                packet.positionZ() - session.player.z());
        lastPlayerAuthInput = packet;
        boolean onGround = BedrockPlayerMovement.grounded(session.player, packet, nextPosture);
        boolean stepped = onGround && (!session.player.onGround()
                || Math.floor(packet.positionX()) != Math.floor(session.player.x())
                || Math.floor(packet.positionZ()) != Math.floor(session.player.z()));
        posture = nextPosture;
        session.player.updateInput(
                packet.positionX(),
                packet.positionY(),
                packet.positionZ(),
                packet.pitch(),
                packet.yaw(),
                packet.headYaw(),
                onGround,
                packet.inputTick()
        );
        if (session.combat.handleFall(previousY, onGround, packet)) return;
        if (stepped && session.storage != null && session.canBuild() && session.player.initialized()) {
            var boots = session.player.survivalSlots().armor().get(3);
            int frost = EnchantmentRegistry.level(boots, "frost_walker");
            if (frost > 0) session.storage.frostWalk(session.player, frost);
        }
        session.combat.descendingSince = !onGround && packet.positionY() < previousY - 0.025F
                && !packet.hasInputFlag(PlayerAuthInputPacket.FLAG_IN_CLIENT_PREDICTED_IN_VEHICLE)
                && !packet.hasInputFlag(PlayerAuthInputPacket.FLAG_HANDLED_TELEPORT) ? System.nanoTime() : 0;
        boolean sprintInput = packet.hasInputFlag(PlayerAuthInputPacket.FLAG_SPRINTING);
        if (!sprintInput) session.combat.sprintBonusSpent = false;
        boolean sprinting = sprintInput && posture != Posture.CROUCHING
                && (!session.player.takesSurvivalDamage() || session.player.hunger().food() > 6);
        float travelCost = posture == Posture.SWIMMING ? 0.01F : sprinting ? 0.1F : 0;
        float distance = travelCost == 0 ? 0 : (float) Math.hypot(dx, dz);
        session.survival.updateHunger(distance * travelCost, jumped && posture != Posture.SWIMMING ? (sprinting ? 0.2F : 0.05F) : 0);
        if (session.buildingReady() && session.storage != null) {
            session.inventory.closeInvalidContainer();
            session.tracking.collectNearbyDrops();
        }
        updatePlayerActorData(sprinting, BedrockPlayerMovement.breathing(session.player, posture));

        if (previousChunkX != session.player.chunkX() || previousChunkZ != session.player.chunkZ()) {
            session.chunks.updateChunkView(dx, dz, 0);
        } else if (session.player.initialized()) {
            session.publishPlayerState();
        }
    }

    boolean updatePlayerActorData(boolean sprinting, boolean breathing) {
        if (breathing) {
            session.hazards.air = PlayerActorDataPacket.MAX_AIR;
            session.hazards.respirationTicks = 0;
            session.hazards.drowningTicks = 0;
        }
        return syncPlayerMetadata(sprinting, breathing);
    }

    boolean syncPlayerMetadata(boolean sprinting, boolean breathing) {
        PlayerActorDataPacket data = new PlayerActorDataPacket(
                session.player.entityRuntimeId(), breathing, session.hazards.air, session.player.gameMode() == 6, sprinting,
                posture == Posture.CROUCHING, posture == Posture.SWIMMING, posture.height(), session.player.inputTick(), false,
                session.survival.isEating() || session.projectiles.isDrawingBow(), session.hazards.burnTicks > 0, session.client.armorHidden());
        PlayerActorDataPacket previous = lastActorData;
        if (previous == null || previous.breathing() != data.breathing() || previous.swimming() != data.swimming()
                || previous.crouching() != data.crouching() || previous.sprinting() != data.sprinting()
                || previous.spectator() != data.spectator() || previous.usingItem() != data.usingItem()
                || previous.burning() != data.burning() || previous.hideArmor() != data.hideArmor()
                || Math.abs(previous.air() - session.hazards.air) >= 10
                || session.hazards.air == 0 && previous.air() != 0) {
            session.sendPacket(data, true);
            lastActorData = data;
            return true;
        }
        return false;
    }

    private static int ticksBetween(long current, long previous) {
        long gap = current - previous;
        return Long.compareUnsigned(gap, 20) > 0 ? 20 : (int) gap;
    }

    private void rejectActions(PlayerAuthInputPacket input) {
        if (input.stackRequest() == null && input.itemUse() == null) return;
        if (input.stackRequest() != null) session.stacks.reject(input.stackRequest());
        if (input.itemUse() != null && session.buildingReady()) session.building.correctItemUse(input.itemUse());
        session.inventory.correctStackRequest();
    }

    private void sendMovementCorrection(PlayerAuthInputPacket input) {
        rejectActions(input);
        long now = System.nanoTime();
        if (lastCorrectionNanos != 0 && now - lastCorrectionNanos < CORRECTION_INTERVAL) return;
        lastCorrectionNanos = now;
        session.gameplayMetrics.record(GameplayMetrics.Event.CORRECTION);
        session.sendPacket(new CorrectPlayerMovePredictionPacket(session.player.x(), session.player.y(), session.player.z(),
                input.pitch(), input.yaw(), session.player.onGround(), input.inputTick()), true);
    }

    private boolean acknowledgesTeleport(PlayerAuthInputPacket input) {
        double dx = input.positionX() - session.player.x();
        double dy = input.positionY() - session.player.y();
        double dz = input.positionZ() - session.player.z();
        double distanceSquared = dx * dx + dy * dy + dz * dz;
        if (distanceSquared <= 1 || distanceSquared <= 9
                && input.hasInputFlag(PlayerAuthInputPacket.FLAG_HANDLED_TELEPORT)) {
            awaitingTeleport = false;
            return true;
        }
        if (System.nanoTime() - lastTeleportNanos >= TELEPORT_RETRY_INTERVAL) sendTeleport(input.inputTick());
        return false;
    }

    void sendTeleport(long tick) {
        awaitingTeleport = true;
        lastTeleportNanos = System.nanoTime();
        session.sendPacket(new MovePlayerPacket(
                session.player.entityRuntimeId(),
                session.player.x(),
                session.player.y(),
                session.player.z(),
                session.player.pitch(),
                session.player.yaw(),
                session.player.headYaw(),
                MovePlayerPacket.PositionMode.TELEPORT,
                session.player.onGround(),
                0L,
                new MovePlayerPacket.TeleportData(0, 0),
                tick
        ), true);
    }

    void resetInput() {
        lastActorData = null;
        lastPlayerAuthInput = null;
        movementBudget.reset();
        session.client.latencyMonitor.reset();
        lastStepNanos = 0;
        lastCorrectionNanos = 0;
    }

    boolean sprinting() {
        return lastActorData != null && lastActorData.sprinting();
    }
}
