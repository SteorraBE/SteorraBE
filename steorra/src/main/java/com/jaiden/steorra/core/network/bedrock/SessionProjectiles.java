package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.event.PlayerPvPDamageEvent;
import com.jaiden.steorra.api.event.PlayerThrowEvent;
import com.jaiden.steorra.api.item.EnchantmentRegistry.DamageKind;
import com.jaiden.steorra.api.item.EnchantmentRegistry;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.core.gameplay.SplashPotion;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockInventory;
import com.jaiden.steorra.core.network.bedrock.packet.LevelEventPacket;
import com.jaiden.steorra.core.player.BuildingHotbar;
import com.jaiden.steorra.core.player.BuildingInventory;
import com.jaiden.steorra.core.player.ItemRegistry;
import com.jaiden.steorra.core.player.PlayerCollision;
import com.jaiden.steorra.core.player.SteorraPlayer;

import java.util.concurrent.CompletableFuture;

final class SessionProjectiles {
    private final BedrockSession session;

    private static final BedrockInventory.ItemCooldown PEARL_COOLDOWN =
            new BedrockInventory.ItemCooldown("ender_pearl", 20);
    private int pearlTicks;
    private long lastThrowNanos;
    private long lastRodUse;
    private BowDraw drawingBow;

    void tickCooldowns() {
        if (pearlTicks > 0) pearlTicks--;
    }

    SessionProjectiles(BedrockSession session) {
        this.session = session;
    }

    boolean handleFishing(BedrockInventory.ItemUse use, float yaw, float pitch) {
        if (use.item().itemId() != ItemRegistry.FISHING_ROD_ID) return false;
        if (session.playerTracker == null || session.storage == null || !session.canUseInventory() || !session.player.alive()
                || session.movement.awaitingTeleport || session.inventory.hasOpenWindow()
                || use.hand() != BedrockInventory.ItemUse.MAIN_HAND || use.slot() != session.player.selectedSlot()) return true;
        var before = session.player.inventory();
        var held = before.held();
        var actual = BedrockBuilding.stack(session.currentWorld, held, session.blockRuntimeIds);
        if (actual.itemId() != use.item().itemId() || actual.metadata() != use.item().metadata()
                || use.item().count() != 1) {
            session.inventory.sendBuildingInventory(false);
            return true;
        }
        long now = System.nanoTime();
        if (lastRodUse != 0 && now - lastRodUse < 100_000_000L) return true;
        lastRodUse = now;
        session.publishPlayerState();
        var caught = session.playerTracker.useRod(session, yaw, pitch);
        if (caught == null) return true;
        int mode = session.player.gameMode();
        var contents = mode == 1 ? before.contents() : before.contents().withSlot(use.slot(), held.wear(1));
        var result = contents.insert(caught.loot());
        if (session.player.commitInventory(before, mode, result.inventory(), before.equipment())) {
            if (result.remainder().count() > 0)
                session.storage.drop(result.remainder(), session.player.x(), session.player.y() - BedrockProtocol.PLAYER_POSITION_OFFSET + 0.15F, session.player.z());
            if (session.player.takesSurvivalDamage()) session.tracking.dropExperienceAtPlayer(1);
            session.publishPlayerState();
        }
        session.inventory.sendBuildingInventory(false);
        return true;
    }

    boolean handleThrow(BedrockInventory.ItemUse use, float yaw, float pitch) {
        return handleThrow(use, yaw, pitch, System.nanoTime());
    }

    boolean handleThrow(BedrockInventory.ItemUse use, float yaw, float pitch, long now) {
        int id = use.item().itemId();
        if (id != ItemRegistry.ENDER_PEARL_ID && id != ItemRegistry.SPLASH_POTION_ID) return false;
        if (!session.buildingReady()) return true;
        if (id == ItemRegistry.ENDER_PEARL_ID && pearlTicks > 0) return true;
        if (session.playerTracker == null || !session.canUseInventory() || session.movement.awaitingTeleport || session.inventory.openContainer != null
                || session.inventory.playerInventoryOpen || use.hand() != BedrockInventory.ItemUse.MAIN_HAND
                || use.slot() != session.player.selectedSlot()) {
            session.inventory.sendBuildingInventory(false);
            return true;
        }
        var before = session.player.inventory();
        int mode = session.player.gameMode();
        var held = before.contents().slots().get(use.slot());
        var actual = BedrockBuilding.stack(session.currentWorld, held, session.blockRuntimeIds);
        if (actual.itemId() != id || actual.metadata() != use.item().metadata() || use.item().count() <= 0
                || lastThrowNanos != 0 && now - lastThrowNanos < 50_000_000L) {
            session.inventory.sendBuildingInventory(false);
            return true;
        }
        if (session.events() != null) {
            var attempt = new PlayerThrowEvent(session.player, id, false);
            session.events().call(attempt);
            if (attempt.isCancelled()) {
                session.inventory.sendBuildingInventory(false);
                return true;
            }
        }
        var next = mode == 1 ? before.contents()
                : before.contents().withSlot(use.slot(), held.withCount(held.count() - 1));
        var potion = id == ItemRegistry.SPLASH_POTION_ID ? SplashPotion.from(held.metadata()) : null;
        if (session.playerTracker.launch(session.currentWorld, session.player, potion, session.locationEpoch(), yaw, pitch,
                () -> session.player.commitInventory(before, mode, next, before.equipment()))) {
            lastThrowNanos = now;
            if (id == ItemRegistry.ENDER_PEARL_ID) {
                pearlTicks = PEARL_COOLDOWN.ticks();
                session.sendPacket(PEARL_COOLDOWN, true);
            }
            if (session.events() != null) session.events().call(new PlayerThrowEvent(session.player, id, true));
            session.publishPlayerState();
        }
        session.inventory.sendBuildingInventory(false);
        return true;
    }

    void landPearl(BedrockPlayerTracker.Projectile shot, float x, float y, float z) {
        session.transport.execute(() -> {
            if (!session.buildingReady() || session.disconnecting() || session.currentWorld != shot.world() || shot.epoch() != session.locationEpoch()
                    || session.player.entityRuntimeId() != shot.ownerId() || session.movement.awaitingTeleport) return;
            int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
            if (session.currentWorld.loadedChunk(bx >> 4, bz >> 4).isEmpty()) return;
            for (int offset = 0; offset <= 2; offset++) {
                var feet = new BlockPosition(bx, (int) Math.floor(y) - offset, bz);
                if (feet.y() <= session.currentWorld.settings().minY()
                        || PlayerCollision.collides(session.currentWorld, bx + 0.5, feet.y(), bz + 0.5, 0.9F)) return;
                if (!PlayerCollision.safeLanding(session.currentWorld, feet)) continue;
                var result = new CompletableFuture<Boolean>();
                result.thenAccept(moved -> {
                    if (moved && session.player.takesSurvivalDamage())
                        session.combat.damagePlayer(5, " died using an ender pearl.", session.player.inputTick(), DamageKind.FALL, null);
                });
                session.teleport(session.player, session.currentWorld, feet, () -> shot.epoch() == session.locationEpoch() && session.player.alive(), result);
                return;
            }
        });
    }

    void splash(BedrockPlayerTracker.Projectile shot, float x, float y, float z, boolean direct) {
        session.transport.execute(() -> {
            if (!session.buildingReady() || session.disconnecting() || session.currentWorld != shot.world()) return;
            var potion = shot.potion();
            session.sendPacket(new LevelEventPacket(LevelEventPacket.POTION_SPLASH, x, y, z, potion.color), true);
            if (!session.player.takesSurvivalDamage()) return;
            double dx = x - session.player.x(), dz = z - session.player.z();
            double feet = session.player.y() - BedrockProtocol.PLAYER_POSITION_OFFSET;
            double dy = Math.max(0, Math.max(feet - y, y - feet - session.movement.posture.height()));
            double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (distance >= 4 || dy > 2) return;
            double intensity = direct ? 1 : 1 - distance / 4;
            if (potion.hostile()) {
                boolean instant = potion.ticks == 0;
                int damage = instant ? (int) Math.round((6 << potion.amplifier) * intensity) : 0;
                int duration = (int) Math.round(potion.ticks * intensity);
                if (instant ? damage <= 0 : duration <= 20) return;
                SteorraPlayer attacker = null;
                if (shot.ownerId() != session.player.entityRuntimeId()) {
                    if (!SessionCombat.pvpEnabled() || session.playerTracker == null) return;
                    var owner = session.playerTracker.shooter(session.currentWorld, shot.ownerId());
                    if (owner == null) return;
                    attacker = owner.player;
                    if (attacker == null || attacker.closed() || !attacker.alive()) return;
                    if (session.events() != null) {
                        var event = new PlayerPvPDamageEvent(attacker, session.player, session.currentWorld, damage, true, potion);
                        session.events().call(event);
                        if (event.isCancelled()) return;
                        damage = event.damage();
                    }
                }
                if (instant) session.combat.damagePlayer(damage, " was killed by magic.", session.player.inputTick(), DamageKind.MAGIC, attacker);
                else session.survival.extendEffect(potion, duration);
                return;
            }
            if (potion.family() == SplashPotion.HEALING) {
                if (session.player.heal((int) Math.round((4 << potion.amplifier) * intensity)))
                    session.survival.sendVitals(session.player.inputTick(), false);
                return;
            }
            int ticks = (int) Math.round(potion.ticks * intensity);
            if (ticks > 20) session.survival.extendEffect(potion, ticks);
        });
    }

    void startBowUse(BedrockInventory.ItemUse use, long now) {
        if (!session.buildingReady() || session.playerTracker == null || !session.player.alive()
                || use.hand() != BedrockInventory.ItemUse.MAIN_HAND || !BuildingHotbar.validSlot(use.slot())
                || session.player.selectedSlot() != use.slot() || !session.canBuild()) return;
        var held = BedrockBuilding.stack(session.player, use.slot(), session.blockRuntimeIds);
        if (held.itemId() != ItemRegistry.BOW_ITEM_ID) return;
        if (session.player.gameMode() != 1 && arrowSlot() < 0) return;
        if (drawingBow == null || drawingBow.slot() != use.slot()) {
            setDrawingBow(new BowDraw(use.slot(), now, session.player.heldItem()));
        }
    }

    void releaseBow(BedrockInventory.ItemRelease release, long now) {
        var draw = drawingBow;
        if (draw == null || release.hand() != BedrockInventory.ItemUse.MAIN_HAND
                || release.slot() != draw.slot()) return;
        setDrawingBow(null);
        if (!session.buildingReady() || !session.player.alive() || !session.canBuild()
                || session.player.selectedSlot() != draw.slot() || !session.player.heldItem().equals(draw.item())
                || BedrockBuilding.stack(session.player, draw.slot(), session.blockRuntimeIds).itemId() != ItemRegistry.BOW_ITEM_ID) return;
        float ticks = Math.max(0, now - draw.started()) / 50_000_000.0F;
        float fraction = ticks / 20.0F;
        float force = Math.min(1.0F, (fraction * fraction + 2 * fraction) / 3.0F);
        if (force < 0.1F) return;
        int ammoSlot = session.player.gameMode() == 1 ? -1 : arrowSlot();
        if (session.player.gameMode() != 1 && ammoSlot < 0) return;
        float speed = 3.0F * force;
        double yaw = Math.toRadians(session.player.yaw());
        double pitch = Math.toRadians(session.player.pitch());
        float vx = (float) (-Math.sin(yaw) * Math.cos(pitch) * speed);
        float vy = (float) (-Math.sin(pitch) * speed);
        float vz = (float) (Math.cos(yaw) * Math.cos(pitch) * speed);
        var bow = session.player.activeInventory().slots().get(draw.slot());
        int power = EnchantmentRegistry.level(bow, "power");
        long arrowId = session.playerTracker.shootArrow(session.currentWorld, session.player.entityRuntimeId(), session.player.x(),
                session.player.y() - BedrockProtocol.PLAYER_POSITION_OFFSET + 1.5F, session.player.z(),
                vx, vy, vz, Math.max(1, Math.round(2 + 4 * force) + power),
                EnchantmentRegistry.level(bow, "punch"), EnchantmentRegistry.level(bow, "flame") > 0);
        if (arrowId == 0) return;
        if (ammoSlot >= 0) {
            var inventory = session.player.survivalInventory();
            var arrow = inventory.slots().get(ammoSlot);
            if (EnchantmentRegistry.level(bow, "infinity") == 0)
                session.player.setSurvivalInventory(inventory.withSlot(ammoSlot, arrow.withCount(arrow.count() - 1)));
            session.player.wearSelectedDurableItem();
        }
        session.inventory.sendBuildingInventory(false);
        session.movement.updatePlayerActorData(false, BedrockPlayerMovement.breathing(session.player, session.movement.posture));
        session.publishPlayerState();
    }

    private int arrowSlot() {
        int material = ItemRegistry.materialIndex("minecraft:arrow");
        var slots = session.player.survivalInventory().slots();
        for (int slot = 0; slot < slots.size(); slot++) {
            if (slots.get(slot).materialIndex() == material && slots.get(slot).count() > 0) return slot;
        }
        return -1;
    }

    void setDrawingBow(BowDraw next) {
        if (drawingBow == next) return;
        drawingBow = next;
        if (session.player != null && session.player.initialized()) {
            session.movement.updatePlayerActorData(false, BedrockPlayerMovement.breathing(session.player, session.movement.posture));
            session.publishPlayerState();
        }
    }

    private record BowDraw(int slot, long started, BuildingInventory.Stack item) {}

    boolean isDrawingBow() {
        return drawingBow != null;
    }

    boolean isDrawingBow(int slot) {
        return drawingBow != null && drawingBow.slot() == slot;
    }
}
