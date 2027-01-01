package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.event.PlayerDamageEvent;
import com.jaiden.steorra.api.event.PlayerInteractEntityEvent;
import com.jaiden.steorra.api.event.PlayerInteractEntityEvent.Action;
import com.jaiden.steorra.api.event.PlayerDeathEvent;
import com.jaiden.steorra.api.event.PlayerPvPDamageEvent;
import com.jaiden.steorra.api.event.PlayerPvPHitEvent;
import com.jaiden.steorra.api.item.EnchantmentRegistry.DamageKind;
import com.jaiden.steorra.api.item.EnchantmentRegistry;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.Server;
import com.jaiden.steorra.core.gameplay.CombatSettings;
import com.jaiden.steorra.core.gameplay.MobManager;
import com.jaiden.steorra.core.gameplay.MobSpecies;
import com.jaiden.steorra.core.gameplay.SplashPotion;
import com.jaiden.steorra.core.network.bedrock.BedrockPlayerMovement.Posture;
import com.jaiden.steorra.core.network.bedrock.packet.ActorEventPacket;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockInventory;
import com.jaiden.steorra.core.network.bedrock.packet.DeathInfoPacket;
import com.jaiden.steorra.core.network.bedrock.packet.MobEffectPacket;
import com.jaiden.steorra.core.network.bedrock.packet.PlayerAuthInputPacket;
import com.jaiden.steorra.core.player.ItemRegistry;
import com.jaiden.steorra.core.player.PlayerCollision.HeatContact;
import com.jaiden.steorra.core.player.PlayerCollision;
import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.core.player.SurvivalSlots;

import java.util.concurrent.TimeUnit;

final class SessionCombat {
    private final BedrockSession session;

    private static final long INTERACTION_INTERVAL = TimeUnit.MILLISECONDS.toNanos(200);
    final BedrockFallTracker fallTracker = new BedrockFallTracker();
    private final java.util.Random combatRandom = new java.util.Random();
    private final SwingCooldown swings = new SwingCooldown();

    static final class SwingCooldown {
        private static final long RETRY_INTERVAL = TimeUnit.MILLISECONDS.toNanos(50);
        private long lastSwing;
        private long lastCheck;
        private boolean applying;

        synchronized boolean begin(long now, long interval) {
            if (!ready(now, interval)) return false;
            if (lastCheck != 0 && now - lastCheck < Math.min(interval, RETRY_INTERVAL)) return false;
            lastCheck = now;
            return true;
        }

        private boolean ready(long now, long interval) {
            return !applying && (lastSwing == 0 || now - lastSwing >= interval);
        }

        synchronized boolean reserve(long sent, long interval) {
            if (!ready(sent, interval)) return false;
            applying = true;
            return true;
        }

        synchronized void finish(long sent, boolean landed) {
            if (landed) lastSwing = sent;
            applying = false;
        }

        synchronized void reset() { lastSwing = lastCheck = 0; }
    }

    private long lastInteractionNanos;
    private long lastHostileHitNanos;
    private long lastMeleeHitNanos;
    private long lastArrowHitNanos;
    long descendingSince;
    boolean sprintBonusSpent;

    SessionCombat(BedrockSession session) {
        this.session = session;
    }

    boolean handleFall(float previousY, boolean grounded, PlayerAuthInputPacket input) {
        double feet = session.player.y() - BedrockProtocol.PLAYER_POSITION_OFFSET;
        if (!session.currentWorld.rules().fallDamage() || !session.player.takesSurvivalDamage() || session.movement.posture == Posture.SWIMMING
                || (fallTracker.tracking() || !grounded || previousY > session.player.y())
                && PlayerCollision.inWater(session.currentWorld, session.player.x(), feet + 0.01, session.player.z())) {
            fallTracker.reset();
            return false;
        }
        int damage = fallTracker.accept(previousY, session.player.y(), grounded);
        if (damage == 0) return false;
        int below = (int) Math.floor(feet - 0.05);
        if (below >= session.currentWorld.settings().minY() && below <= session.currentWorld.settings().maxY()
                && session.currentWorld.blockState((int) Math.floor(session.player.x()), below, (int) Math.floor(session.player.z()))
                .identifier().equals("minecraft:hay_block")) damage = (damage + 4) / 5;
        return damagePlayer(damage, " hit the ground too hard.", input.inputTick(), DamageKind.FALL, null);
    }

    void openNpc(long target) {
        int slot = session.player.selectedSlot();
        int item = BedrockBuilding.stack(session.player, slot, session.blockRuntimeIds).itemId();
        interact(new BedrockInventory.ActorUse(target, slot, BedrockInventory.ItemUse.MAIN_HAND, item), Action.NPC_OPEN);
    }

    void interact(BedrockInventory.ActorUse use) {
        interact(use, use.action() == 2 ? Action.ITEM_INTERACT : Action.INTERACT);
    }

    private void interact(BedrockInventory.ActorUse use, Action action) {
        if (use.hand() != BedrockInventory.ItemUse.MAIN_HAND || !session.buildingReady()
                || session.playerTracker == null || !session.canUseInventory() || session.inventory.hasOpenWindow()
                || session.movement.awaitingTeleport || use.slot() != session.player.selectedSlot()) return;
        long now = System.nanoTime();
        if (lastInteractionNanos != 0 && now - lastInteractionNanos < INTERACTION_INTERVAL) return;
        var actor = session.playerSnapshot();
        if (actor.equipment().item().itemId() != use.itemId()) return;
        long target = use.targetRuntimeId();
        String type;
        boolean mob = session.tracking.mobView.sees(target);
        if (mob) {
            var entity = session.playerTracker.mobs().stream().filter(m -> m.runtimeId() == target).findFirst().orElse(null);
            if (entity == null || entity.health() <= 0 || !BedrockMelee.canReachMob(actor, entity)
                    || action == Action.NPC_OPEN && !entity.custom()) return;
            type = entity.identifier();
        } else {
            if (action == Action.NPC_OPEN || !session.tracking.playerView.sees(target)) return;
            var player = session.playerTracker.snapshot().stream().filter(p -> p.runtimeId() == target).findFirst().orElse(null);
            if (player == null || !BedrockMelee.canReachPlayer(actor, player)) return;
            type = "minecraft:player";
        }
        lastInteractionNanos = now;
        var before = session.player.inventory();
        if (session.events() != null) {
            var event = new PlayerInteractEntityEvent(session.player, target, type, action, use.slot(), use.itemId());
            session.events().call(event);
            if (event.isCancelled()) {
                session.inventory.correctStackRequest();
                return;
            }
        }
        if (!mob || action == Action.NPC_OPEN || !MobSpecies.isFeedItem(use.itemId())
                || !session.buildingReady() || session.currentWorld != actor.world() || !session.canUseInventory()
                || !before.equals(session.player.inventory()) || session.inventory.hasOpenWindow()) return;
        if (session.playerTracker.feedMob(session.playerSnapshot(), use.targetRuntimeId(), use.itemId(),
                () -> session.player.useHeldItem(use.slot(), use.itemId()))) {
            session.survival.setEating(null);
            session.sendPacket(new BedrockInventory.HotbarItem(use.slot(),
                    BedrockBuilding.stack(session.player, use.slot(), session.blockRuntimeIds)), true);
            session.publishPlayerState();
        }
    }

    void handleMeleeAttack(BedrockInventory.Attack attack) {
        if (!session.buildingReady() || session.movement.awaitingTeleport || session.playerTracker == null || !session.player.takesSurvivalDamage()
                || session.inventory.hasOpenWindow() || attack.hand() != BedrockInventory.ItemUse.MAIN_HAND
                || attack.slot() != session.player.selectedSlot() || attack.targetRuntimeId() == session.player.entityRuntimeId()) return;
        boolean mob = session.tracking.mobView.sees(attack.targetRuntimeId());
        if (!mob && !(pvpEnabled() && session.tracking.playerView.sees(attack.targetRuntimeId()))) return;
        long now = System.nanoTime();
        long interval = CombatSettings.current().swingNanos();
        if (!swings.begin(now, interval)) {
            if (!mob) session.gameplayMetrics.record(GameplayMetrics.Event.COOLDOWN);
            return;
        }
        session.survival.setEating(null);
        if (mob) {
            var attacker = session.playerSnapshot();
            if (!swings.reserve(now, interval)) return;
            boolean landed = false;
            try {
                landed = session.playerTracker.attackMob(attacker, attack.targetRuntimeId(), now, session.storage,
                        session.player.heldItem()).isPresent();
            } finally {
                swings.finish(now, landed);
            }
            if (landed) onMeleeHit(attacker.equipment());
        } else {
            session.playerTracker.attack(session, session.currentWorld, attack.targetRuntimeId());
        }
    }

    void onMeleeHit(BedrockInventory.Equipment used) {
        if (!session.buildingReady() || !session.player.takesSurvivalDamage() || !session.player.alive()) return;
        session.survival.exertAndSync(0.1F);
        if (session.movement.sprinting()) sprintBonusSpent = true;
        if (session.player.selectedSlot() != used.hotbarSlot()) return;
        var old = session.player.survivalInventory().slots().get(used.hotbarSlot());
        if (old.count() == 0 || !BedrockBuilding.stack(session.currentWorld, old, session.blockRuntimeIds).equals(used.item())) return;
        session.player.wearSelectedTool(true);
        if (!old.equals(session.player.survivalInventory().slots().get(used.hotbarSlot()))) {
            session.sendPacket(new BedrockInventory.HotbarItem(used.hotbarSlot(),
                    BedrockBuilding.stack(session.player, used.hotbarSlot(), session.blockRuntimeIds)), true);
            session.publishPlayerState();
        }
    }

    void receiveMelee(BedrockSession source, World world) {
        if (session.playerTracker == null || !source.buildingReady() || source.movement.awaitingTeleport || source.currentWorld != world) return;
        long sent = System.nanoTime();
        long sourceEpoch = source.locationEpoch();
        long victimEpoch = session.locationEpoch();
        var attacker = source.playerSnapshot();
        var target = session.playerTracker.snapshotOf(session);
        var metrics = source.gameplayMetrics;
        boolean sprintBonus = attacker.metadata().sprinting() && !source.combat.sprintBonusSpent;
        if (target == null || !BedrockMelee.canHit(attacker, target)) {
            metrics.record(GameplayMetrics.Event.REACH);
            return;
        }
        var attackingPlayer = source.player;
        var weapon = attackingPlayer.heldItem();
        Runnable resolveHit = () -> {
            if (session.transport.isClosed() || !session.buildingReady() || session.currentWorld != world || !pvpEnabled()) return;
            long now = System.nanoTime();
            var settings = CombatSettings.current();
            if (!settings.timely(sent, now)) {
                metrics.record(GameplayMetrics.Event.EXPIRED);
                return;
            }
            if (sourceEpoch != source.locationEpoch() || victimEpoch != session.locationEpoch()
                    || attackingPlayer.closed() || !attackingPlayer.alive() || !attackingPlayer.takesSurvivalDamage()
                    || attackingPlayer.world() != world || source.transport.isClosed()) return;
            if (lastMeleeHitNanos != 0 && now - lastMeleeHitNanos < settings.hurtNanos()) {
                metrics.record(GameplayMetrics.Event.IMMUNE);
                return;
            }
            var current = session.playerTracker.snapshotOf(source);
            var victim = session.playerSnapshot();
            if (!BedrockMelee.canHit(current, victim)) {
                metrics.record(GameplayMetrics.Event.REACH);
                return;
            }
            if (attackingPlayer.selectedSlot() != attacker.equipment().hotbarSlot()
                    || !weapon.equals(attackingPlayer.heldItem())) return;
            int damage = ItemRegistry.meleeDamage(attacker.equipment().item().itemId());
            damage = BedrockMelee.baseDamage(attacker, damage, sent);
            if (weapon.count() > 0)
                damage = EnchantmentRegistry.global().attackDamage(weapon, "minecraft:player", damage);
            damage = allowedPvPDamage(attackingPlayer, settings.pvpDamage(damage, false), false);
            String cause = " was slain by " + attacker.entry().username() + ".";
            if (damage != 0) damage = allowedDamage(damage, cause);
            if (damage == 0) {
                metrics.record(GameplayMetrics.Event.CANCELLED);
                return;
            }
            if (!settings.timely(sent, System.nanoTime())) {
                metrics.record(GameplayMetrics.Event.EXPIRED);
                return;
            }
            if (sourceEpoch != source.locationEpoch() || victimEpoch != session.locationEpoch()
                    || !session.buildingReady() || session.movement.awaitingTeleport || source.transport.isClosed()
                    || attackingPlayer.closed() || attackingPlayer.selectedSlot() != attacker.equipment().hotbarSlot()
                    || !weapon.equals(attackingPlayer.heldItem())) return;
            if (!BedrockMelee.canHit(session.playerTracker.snapshotOf(source), session.playerSnapshot())) {
                metrics.record(GameplayMetrics.Event.REACH);
                return;
            }
            long tick = session.player.inputTick();
            var cooldown = source.combat.swings;
            var defender = session.player;
            long before = defender.damageSequence();
            if (!cooldown.reserve(sent, settings.swingNanos())) {
                metrics.record(GameplayMetrics.Event.COOLDOWN);
                return;
            }
            boolean killed;
            try {
                killed = damagePlayer(damage, cause, tick, DamageKind.MELEE, attackingPlayer);
            } finally {
                cooldown.finish(sent, defender.damageSequence() != before);
            }
            if (killed || session.player != null && session.player.damageSequence() != before) {
                long finished = System.nanoTime();
                metrics.record(GameplayMetrics.Event.HIT, finished, finished - sent);
                lastMeleeHitNanos = now;
                source.transport.execute(() -> {
                    if (source.locationEpoch() == sourceEpoch && source.player == attackingPlayer)
                        source.combat.onMeleeHit(attacker.equipment());
                });
                if (killed) return;
                session.survival.setEating(null);
                igniteOnHit(80 * Math.clamp(EnchantmentRegistry.level(weapon, "fire_aspect"), 0, 2));
                double push = CombatSettings.current().meleePush(sprintBonus,
                        EnchantmentRegistry.level(weapon, "knockback"));
                knockback(session.player.x() - current.position().x(), session.player.z() - current.position().z(), push);
            }
        };
        session.transport.executePromptly(() -> {
            long delay = hitDelay(lastMeleeHitNanos, System.nanoTime(), CombatSettings.current().hurtNanos());
            if (delay > 0 && session.transport.scheduleNanos(resolveHit, delay)) return;
            resolveHit.run();
        });
    }

    static long hitDelay(long lastHit, long now, long immunity) {
        if (lastHit == 0) return 0;
        long remaining = immunity - (now - lastHit);
        return remaining > 0 && remaining <= TimeUnit.MILLISECONDS.toNanos(25) ? remaining : 0;
    }

    private void igniteOnHit(int duration) {
        if (duration <= 0 || session.survival.effectLevel(SplashPotion.FIRE_RESISTANCE) > 0
                || PlayerCollision.heatContact(session.currentWorld, session.player.x(), session.player.y() - BedrockProtocol.PLAYER_POSITION_OFFSET,
                session.player.z(), session.movement.posture.height()) == HeatContact.WATER) return;
        if (session.hazards.burnTicks == 0) session.hazards.heatCooldown = SessionHazards.BURN_DAMAGE_INTERVAL;
        session.hazards.burnTicks = Math.max(session.hazards.burnTicks, session.hazards.protectedBurnDuration(duration));
        if (session.movement.updatePlayerActorData(session.movement.sprinting(),
                BedrockPlayerMovement.breathing(session.player, session.movement.posture))) session.publishPlayerState();
    }

    private void knockback(float dx, float dz, double push) {
        var settings = CombatSettings.current();
        double length = Math.hypot(dx, dz);
        double scale = length > 0 ? push / length : 0;
        float lift = session.player.onGround() ? settings.groundLift() : settings.airLift();
        if (lift == 0 && scale == 0) return;
        session.movement.sendKnockback((float) (dx * scale), lift, (float) (dz * scale));
    }

    void receiveMobStrike(long runtimeId) {
        session.transport.execute(() -> {
            if (session.transport.isClosed() || !session.buildingReady() || !session.player.takesSurvivalDamage()
                    || !session.tracking.mobView.sees(runtimeId)) return;
            long now = System.nanoTime();
            if (lastHostileHitNanos != 0 && now - lastHostileHitNanos < CombatSettings.current().hurtNanos()) return;
            var target = session.playerSnapshot().hostileTarget();
            var attacker = session.playerTracker.mobs().stream().filter(mob -> mob.runtimeId() == runtimeId
                    && MobManager.canStrike(mob, target)).findFirst().orElse(null);
            if (attacker == null) return;
            boolean dragon = attacker.species() == MobSpecies.ENDER_DRAGON;
            String cause = dragon ? " was slain by the Ender Dragon." : " was slain by a zombie.";
            int damage = allowedDamage(dragon ? 8 : 3, cause);
            if (damage == 0) return;
            long before = session.player.damageSequence();
            if (damagePlayer(damage, cause, session.player.inputTick(), DamageKind.MELEE, null, runtimeId)) return;
            if (session.player != null && session.player.damageSequence() != before) {
                lastHostileHitNanos = now;
                session.survival.setEating(null);
            }
        });
    }

    void receiveExplosion(World world, float x, float y, float z, float power) {
        session.transport.execute(() -> {
            if (session.transport.isClosed() || !session.buildingReady() || session.currentWorld != world
                    || !session.player.takesSurvivalDamage() || !session.player.alive()) return;
            double dx = session.player.x() - x;
            double dy = session.player.y() - BedrockProtocol.PLAYER_POSITION_OFFSET + 0.9 - y;
            double dz = session.player.z() - z;
            double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (distance >= power * 2 || !PlayerCollision.unobstructed(world, x, y, z,
                    session.player.x(), session.player.y() - BedrockProtocol.PLAYER_POSITION_OFFSET + 0.9, session.player.z())) return;
            int damage = Math.max(1, (int) Math.ceil((1 - distance / (power * 2)) * power * 5));
            if (damagePlayer(damage, " was blown up.", session.player.inputTick(), DamageKind.EXPLOSION, null)) return;
            double scale = distance > 0 ? (1 - distance / (power * 2)) / distance : 0;
            session.movement.sendMotion((float) (dx * scale), (float) Math.max(0.2, dy * scale), (float) (dz * scale));
        });
    }

    void receiveProjectileHit(World world, long shooterId, int damage) {
        receiveProjectileHit(world, shooterId, damage, 0, 0, 0, false);
    }

    void receiveProjectileHit(World world, long shooterId, int damage, float vx, float vz, int punch, boolean flame) {
        long sent = System.nanoTime();
        long victimEpoch = session.locationEpoch();
        session.transport.execute(() -> {
            if (session.transport.isClosed() || !session.buildingReady() || session.currentWorld != world || !session.player.alive()
                    || session.player.entityRuntimeId() == shooterId || !pvpEnabled()) return;
            var source = session.playerTracker == null ? null : session.playerTracker.shooter(world, shooterId);
            var shooter = source == null ? null : source.player;
            if (shooter == null || !shooter.alive() || shooter.closed() || !session.player.takesSurvivalDamage()) return;
            long now = System.nanoTime();
            var settings = CombatSettings.current();
            if (!settings.timely(sent, now) || victimEpoch != session.locationEpoch()) return;
            if (lastArrowHitNanos != 0 && now - lastArrowHitNanos < settings.arrowHurtNanos()) return;
            int allowed = allowedPvPDamage(shooter, settings.pvpDamage(damage, true), true);
            if (allowed <= 0) return;
            long before = session.player.damageSequence();
            if (damagePlayer(allowed, " was shot.", session.player.inputTick(), DamageKind.PROJECTILE, shooter)) return;
            if (session.player == null || session.player.damageSequence() == before) return;
            lastArrowHitNanos = now;
            session.survival.setEating(null);
            if (flame) igniteOnHit(100);
            double push = settings.arrowPush() + settings.enchantBonus() * Math.clamp(punch, 0, 2);
            if (push > 0) knockback(vx, vz, push);
        });
    }

    private int allowedPvPDamage(SteorraPlayer attacker, int damage, boolean projectile) {
        return allowedPvPDamage(attacker, damage, projectile, false);
    }

    private int allowedPvPDamage(SteorraPlayer attacker, int damage, boolean projectile, boolean reflected) {
        if (session.events() == null || damage <= 0) return damage;
        var event = new PlayerPvPDamageEvent(attacker, session.player, session.currentWorld, damage, projectile, null, reflected);
        session.events().call(event);
        return event.isCancelled() ? 0 : event.damage();
    }

    static boolean pvpEnabled() {
        Server server = Server.getInstance();
        return server == null || server.isPvpEnabled();
    }

    private int triggeredThorns(SurvivalSlots equipped) {
        int selected = -1;
        int count = 0;
        for (int slot = 0; slot < equipped.armor().size(); slot++) {
            int level = Math.clamp(EnchantmentRegistry.level(equipped.armor().get(slot), "thorns"), 0, 3);
            if (level > 0 && combatRandom.nextFloat() < 0.15F * level && combatRandom.nextInt(++count) == 0)
                selected = slot;
        }
        return selected;
    }

    void receiveThorns(SteorraPlayer expected, SteorraPlayer defender, World world, int amount) {
        session.transport.execute(() -> {
            if (session.transport.isClosed() || !session.buildingReady() || session.player != expected || session.currentWorld != world
                    || !session.player.alive() || !session.player.takesSurvivalDamage() || !pvpEnabled()
                    || defender.closed() || defender.world() != world) return;
            int allowed = allowedPvPDamage(defender, amount, false, true);
            damagePlayer(allowed, " was killed by thorns.", session.player.inputTick(), DamageKind.THORNS, defender);
        });
    }

    boolean damagePlayer(int amount, String cause, long tick) {
        return damagePlayer(amount, cause, tick, DamageKind.OTHER, null);
    }

    private int allowedDamage(int amount, String cause) {
        if (amount <= 0 || session.events() == null) return amount;
        var damage = new PlayerDamageEvent(session.player, amount, cause);
        session.events().call(damage);
        return damage.isCancelled() ? 0 : damage.damage();
    }

    boolean damagePlayer(int amount, String cause, long tick, DamageKind kind, SteorraPlayer attacker) {
        return damagePlayer(amount, cause, tick, kind, attacker, 0);
    }

    boolean damagePlayer(int amount, String cause, long tick, DamageKind kind, SteorraPlayer attacker, long mobId) {
        var transaction = new SessionTransaction(session);
        var victim = transaction.player;
        if (amount <= 0 || victim == null || !victim.alive() || !victim.takesSurvivalDamage()) return false;

        if (kind != DamageKind.MELEE) amount = allowedDamage(amount, cause);
        if (amount <= 0) return false;
        var equipped = victim.survivalSlots();
        int protection = kind.usesArmor() ? equipped.protection() : 0;
        int reduced = Math.max(1, (int) ((long) amount * (25 - protection) / 25));
        int damage = EnchantmentRegistry.global().damageTaken(equipped.armor(), cause, reduced, kind);
        int resistance = victim.temporaryEffects().level(com.jaiden.steorra.api.player.TemporaryEffects.Type.RESISTANCE);
        if (damage > 0 && resistance > 0 && kind != DamageKind.VOID && kind != DamageKind.STARVATION)
            damage = Math.max(1, Math.round(damage * (1 - 0.2f * resistance)));
        if (damage <= 0) return false;
        int thorns = (attacker != null || mobId != 0) && (kind == DamageKind.MELEE || kind == DamageKind.PROJECTILE)
                ? triggeredThorns(equipped) : -1;
        var worn = protection == 0 ? equipped : equipped.wearArmor(Math.max(1, amount / 4), thorns);
        if (!transaction.applyDamage(damage, kind, equipped, worn)) return false;
        if (worn != equipped) {
            session.inventory.sendArmorInventory();
            session.sendPacket(session.inventory.armorEquipment(), true);
            session.publishPlayerState();
        }
        session.player.exert(0.1F);
        if (attacker != null && session.events() != null)
            session.events().call(new PlayerPvPHitEvent(attacker, session.player, kind == DamageKind.PROJECTILE || kind == DamageKind.MAGIC, kind == DamageKind.PROJECTILE));
        if (thorns >= 0 && session.playerTracker != null) {
            int reflected = 1 + combatRandom.nextInt(4);
            if (mobId != 0) {
                session.playerTracker.reflectThorns(session.playerSnapshot(), mobId, reflected, session.storage);
            } else {
                var target = session.playerTracker.shooter(session.currentWorld, attacker.entityRuntimeId());
                if (target != null) target.combat.receiveThorns(attacker, session.player, session.currentWorld, reflected);
            }
        }
        boolean dead = !session.player.alive();
        session.survival.sendVitals(tick, false);
        var event = new ActorEventPacket(session.player.entityRuntimeId(),
                dead ? ActorEventPacket.Type.DEATH : ActorEventPacket.Type.HURT);
        session.sendPacket(event, true);
        if (session.playerTracker != null) session.playerTracker.relayVitalEvent(session.currentWorld, session, event);
        if (dead) {
            if (session.playerTracker != null) session.playerTracker.clearHook(session);
            session.advanceLocationEpoch();
            for (var effect : session.survival.effects.values()) {
                var potion = effect.visible();
                session.sendPacket(new MobEffectPacket(session.player.entityRuntimeId(), MobEffectPacket.REMOVE, potion.effect,
                        potion.amplifier, 0, tick), true);
            }
            session.survival.clearEffects();
            var server = Server.getInstance();
            var death = new PlayerDeathEvent(session.player, cause, server == null || server.isKeepInventoryEnabled());
            if (session.events() != null) session.events().call(death);
            if (death.shouldDropInventory()) dropDeathLoot();
            session.hazards.clearFire();
            session.survival.setEating(null);
            session.projectiles.setDrawingBow(null);
            session.movement.updatePlayerActorData(false, BedrockPlayerMovement.breathing(session.player, session.movement.posture));
            session.inventory.closeActiveInventory();
            session.building.blockBreakProcessor.reset(session.currentWorld);
            fallTracker.reset();
            session.movement.awaitingTeleport = false;
            if (death.disconnectMessage() != null) {
                session.disconnect(death.disconnectMessage());
                return true;
            }
            session.beginRespawn();
            session.sendPacket(new DeathInfoPacket(session.player.username() + cause), true);
            session.publishPlayerState();
        }
        return dead;
    }

    void dropDeathLoot() {
        if (session.storage == null || !session.storage.dropDeathLoot(session.player, session.player.y() - BedrockProtocol.PLAYER_POSITION_OFFSET)) return;
        var server = Server.getInstance();
        if (server != null && server.getPlayerManager() != null) server.getPlayerManager().savePlayer(session.player);
    }

    void resetAttackState() {
        descendingSince = 0;
        sprintBonusSpent = false;
    }

    void resetAfterRespawn() {
        lastMeleeHitNanos = lastArrowHitNanos = lastHostileHitNanos = System.nanoTime();
        swings.reset();
    }
}
