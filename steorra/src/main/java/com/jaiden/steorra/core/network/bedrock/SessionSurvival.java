package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.event.ItemConsumeEvent;
import com.jaiden.steorra.api.player.TemporaryEffects.Type;
import com.jaiden.steorra.api.event.ItemConsumedEvent;
import com.jaiden.steorra.api.event.PlayerHealEvent;
import com.jaiden.steorra.api.item.EnchantmentRegistry;
import com.jaiden.steorra.api.item.EnchantmentRegistry.DamageKind;
import com.jaiden.steorra.core.gameplay.ActivePotion;
import com.jaiden.steorra.core.gameplay.Brewing;
import com.jaiden.steorra.core.gameplay.SplashPotion;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockInventory;
import com.jaiden.steorra.core.network.bedrock.packet.MobEffectPacket;
import com.jaiden.steorra.core.network.bedrock.packet.PlayerAttributesPacket;
import com.jaiden.steorra.core.network.bedrock.packet.PlayerExperiencePacket;
import com.jaiden.steorra.core.player.BuildingHotbar;
import com.jaiden.steorra.core.player.BuildingInventory;
import com.jaiden.steorra.core.player.ItemRegistry;
import com.jaiden.steorra.core.player.PlayerCollision;
import com.jaiden.steorra.core.player.PlayerHunger;
import com.jaiden.steorra.core.player.SteorraPlayer;

import java.util.Map;
import java.util.concurrent.TimeUnit;

final class SessionSurvival {
    private final BedrockSession session;

    private static final long FOOD_USE_TIME = TimeUnit.MILLISECONDS.toNanos(1450);
    private static final long FOOD_USE_TIMEOUT = TimeUnit.SECONDS.toNanos(4);
    private static final long NUTRITION_INTERVAL = TimeUnit.SECONDS.toNanos(4);
    private Eating eating;
    private long nextNutritionNanos;
    private int regenerationTicks;
    private Map<Type, Integer> applied = Map.of();
    private int refreshTicks;
    private int poisonTicks;
    final Map<SplashPotion, ActivePotion> effects = new java.util.EnumMap<>(SplashPotion.class);

    SessionSurvival(BedrockSession session) {
        this.session = session;
    }

    void applyEffect(SteorraPlayer expected, SplashPotion potion, int ticks) {
        session.transport.execute(() -> {
            if (!session.transport.isClosed() && !session.disconnecting() && session.buildingReady() && session.player == expected
                    && session.player.takesSurvivalDamage()) extendEffect(potion, ticks);
        });
    }

    int effectLevel(SplashPotion family) {
        var active = effects.get(family);
        int level = active == null ? 0 : active.visible().amplifier + 1;
        var type = Type.of(family);
        return type == null || session.player == null ? level : Math.max(level, session.player.temporaryEffects().level(type));
    }

    void restoreEffects() {
        session.player.timedEffects().forEach((name, ticks) -> {
            var potion = SplashPotion.valueOf(name);
            effects.computeIfAbsent(potion.family(), ActivePotion::new).extend(potion, ticks);
        });
        syncEffects();
    }

    void syncEffects() {
        for (var active : effects.values()) sendEffect(active.visible(), MobEffectPacket.ADD, active.remaining());
        applied = Map.of();
        syncTemporary();
    }

    void clearEffects() {
        session.player.temporaryEffects().clear();
        effects.clear();
        syncTemporary();
        session.player.captureEffects(effects.values());
    }

    void extendEffect(SplashPotion potion, int ticks) {
        if (ticks <= 0 || potion.ticks == 0) return;
        var family = potion.family();
        var active = effects.computeIfAbsent(family, ActivePotion::new);
        boolean added = active.remaining() == 0;
        boolean changed = active.extend(potion, ticks);
        session.player.captureEffects(effects.values());
        if (!changed) return;
        if (family == SplashPotion.POISON && added) poisonTicks = 0;
        if (family == SplashPotion.REGENERATION && added) regenerationTicks = 0;
        if (family == SplashPotion.FIRE_RESISTANCE) session.hazards.burnTicks = 0;
        sendEffect(active.visible(), added ? MobEffectPacket.ADD : MobEffectPacket.UPDATE, ticks);
    }

    private void syncTemporary() {
        var next = session.player.temporaryEffects().levels();
        boolean refresh = ++refreshTicks >= 100;
        if (next == applied && (!refresh || next.isEmpty())) return;
        refreshTicks = 0;
        for (var type : Type.values()) {
            int old = applied.getOrDefault(type, 0);
            int level = next.getOrDefault(type, 0);
            if (level == old && (!refresh || level == 0)) continue;
            var normal = type.family == null ? null : effects.get(type.family);
            if (normal != null && normal.visible().amplifier + 1 >= level) {
                sendEffect(normal.visible(), MobEffectPacket.UPDATE, normal.remaining());
            } else {
                sendTemporary(type, level, level == 0 ? MobEffectPacket.REMOVE
                        : old == 0 && normal == null ? MobEffectPacket.ADD : MobEffectPacket.UPDATE);
            }
            if (level != old) {
                if (type == Type.SPEED) sendVitals(session.player.inputTick(), true);
                if (type == Type.FIRE_RESISTANCE && level > 0) session.hazards.burnTicks = 0;
                if (type == Type.STRENGTH) session.publishPlayerState();
            }
        }
        applied = next;
    }

    private void sendTemporary(Type type, int level, int operation) {
        session.sendPacket(new MobEffectPacket(session.player.entityRuntimeId(), operation, type.id,
                Math.max(0, level - 1), level == 0 ? 0 : 400, session.player.inputTick()), true);
    }

    void tickEffects() {
        syncTemporary();
        int regen = effectLevel(SplashPotion.REGENERATION);
        if (regen > 0 && ++regenerationTicks % (50 >> (regen - 1)) == 0 && session.player.heal(1))
            sendVitals(session.player.inputTick(), false);
        if (effects.isEmpty()) return;
        boolean poison = false;
        for (var it = effects.values().iterator(); it.hasNext();) {
            var active = it.next();
            var potion = active.visible();
            if (potion.family() == SplashPotion.POISON)
                poison = ++poisonTicks % (25 >> potion.amplifier) == 0;
            active.tick();
            if (active.remaining() == 0) {
                it.remove();
                sendEffect(potion, MobEffectPacket.REMOVE, 0);
            } else if (active.visible() != potion) {
                sendEffect(active.visible(), MobEffectPacket.UPDATE, active.remaining());
            }
        }
        session.player.captureEffects(effects.values());
        if (poison && session.player.health() > 1)
            session.combat.damagePlayer(1, " was poisoned.", session.player.inputTick(), DamageKind.POISON, null);
    }

    private void sendEffect(SplashPotion potion, int operation, int ticks) {
        var type = Type.of(potion.family());
        int level = type == null ? 0 : session.player.temporaryEffects().level(type);
        if (level > 0 && (operation == MobEffectPacket.REMOVE || level > potion.amplifier + 1)) {
            sendTemporary(type, level, operation == MobEffectPacket.ADD && !applied.containsKey(type)
                    ? MobEffectPacket.ADD : MobEffectPacket.UPDATE);
            return;
        }
        if (operation == MobEffectPacket.ADD && type != null && applied.containsKey(type)) operation = MobEffectPacket.UPDATE;
        session.sendPacket(new MobEffectPacket(session.player.entityRuntimeId(), operation, potion.effect,
                potion.amplifier, ticks, session.player.inputTick()), true);
        if (potion.family() == SplashPotion.SWIFTNESS || potion.family() == SplashPotion.SLOWNESS)
            sendVitals(session.player.inputTick(), true);
    }

    void handleFoodUse(BedrockInventory.ItemUse use, long now) {
        int slot = use.slot();
        if (!session.buildingReady() || !session.player.takesSurvivalDamage() || session.inventory.hasOpenWindow()
                || use.hand() != BedrockInventory.ItemUse.MAIN_HAND || !BuildingHotbar.validSlot(slot)
                || slot != session.player.selectedSlot()) return;
        var held = session.player.survivalInventory().slots().get(slot);
        if (held.count() == 0) return;
        var material = ItemRegistry.MATERIALS.get(held.materialIndex());
        boolean drink = material.itemId() == ItemRegistry.POTION_ID;
        if (use.item().itemId() != material.itemId()) return;
        if (drink) {
            int id = Brewing.variant(held.metadata());
            if (id < 0 || id != use.item().metadata() || !held.equals(Brewing.drink(id))) return;
        } else if (!material.edible() || (!material.alwaysEdible() && session.player.hunger().food() == PlayerHunger.MAX_FOOD)) return;
        if (eating == null || eating.slot() != slot || !eating.stack().sameKind(held)
                || now - eating.started() > FOOD_USE_TIMEOUT) {
            setEating(new Eating(slot, held, now));
            return;
        }
        long duration = material.identifier().equals("minecraft:dried_kelp") ? TimeUnit.MILLISECONDS.toNanos(700) : FOOD_USE_TIME;
        if (now - eating.started() < duration) return;
        setEating(null);
        if (session.events() != null) {
            var consume = new ItemConsumeEvent(session.player, held.withCount(1));
            session.events().call(consume);
            if (consume.isCancelled() || session.player.selectedSlot() != slot || !held.equals(session.player.heldItem())) {
                session.inventory.sendBuildingInventory(false);
                sendVitals(session.player.inputTick(), false);
                return;
            }
        }
        if (drink) {
            var inventory = session.player.inventory();
            var bottle = new BuildingInventory.Stack(ItemRegistry.materialIndex(Brewing.BOTTLE), 1);
            if (inventory.selectedSlot() != slot || !held.equals(inventory.held())
                    || !session.player.commitWorkstation(inventory, inventory.contents().withSlot(slot, bottle), 0)) return;
            if (session.events() != null) session.events().call(new ItemConsumedEvent(session.player, held.withCount(1)));
            session.sendPacket(new BedrockInventory.FinishedEating(material.itemId()), true);
            session.inventory.sendBuildingInventory(false);
            session.publishPlayerState();
            var effect = SplashPotion.byVariant(Brewing.variant(held.metadata()));
            if (effect == null) return;
            if (effect.family() == SplashPotion.HEALING) {
                if (session.player.heal(4 << effect.amplifier)) sendVitals(session.player.inputTick(), false);
            } else if (effect.family() == SplashPotion.HARMING) {
                session.combat.damagePlayer(6 << effect.amplifier, " was killed by magic.", session.player.inputTick(), DamageKind.MAGIC, null);
            } else {
                extendEffect(effect, effect.ticks * 4 / 3);
            }
            return;
        }
        if (session.player.eatSelectedFood(slot, material.itemId())) {
            if (session.events() != null) session.events().call(new ItemConsumedEvent(session.player, held.withCount(1)));
            if (material.alwaysEdible()) {
                boolean enchanted = material.identifier().equals("minecraft:enchanted_golden_apple");
                extendEffect(SplashPotion.REGENERATION_II, enchanted ? 400 : 100);
                if (enchanted) extendEffect(SplashPotion.FIRE_RESISTANCE, 6000);
            }
            session.sendPacket(new BedrockInventory.FinishedEating(material.itemId()), true);
            session.inventory.sendBuildingInventory(false);
            sendVitals(session.player.inputTick(), false);
            session.publishPlayerState();
        }
    }

    void setEating(Eating next) {
        if (eating == next) return;
        eating = next;
        if (session.player != null && session.player.initialized()) {
            session.movement.updatePlayerActorData(session.movement.sprinting(),
                    BedrockPlayerMovement.breathing(session.player, session.movement.posture));
            session.publishPlayerState();
        }
    }

    void exertAndSync(float cost) {
        var before = session.player.hunger();
        session.player.exert(cost);
        var after = session.player.hunger();
        if (before.food() != after.food() || before.saturation() != after.saturation()) {
            sendVitals(session.player.inputTick(), false);
        }
    }

    void updateHunger(float runningCost, float jumpCost) {
        if (!session.player.takesSurvivalDamage()) return;
        long now = System.nanoTime();
        if (eating != null && now - eating.started() > FOOD_USE_TIMEOUT) setEating(null);
        var before = session.player.hunger();
        session.player.exert(runningCost + jumpCost);
        var after = session.player.hunger();
        int health = session.player.health();
        boolean regenerate = session.currentWorld.rules().naturalRegeneration() && after.food() >= 18 && health < SteorraPlayer.MAX_HEALTH;
        boolean starving = after.food() == 0 && health > 1;
        if (!regenerate && !starving) nextNutritionNanos = 0;
        else if (nextNutritionNanos == 0) nextNutritionNanos = now + NUTRITION_INTERVAL;
        else if (now - nextNutritionNanos >= 0) {
            nextNutritionNanos = now + NUTRITION_INTERVAL;
            if (starving) {
                session.combat.damagePlayer(1, " starved.", session.player.inputTick(), DamageKind.STARVATION, null);
                return;
            }
            var heal = new PlayerHealEvent(session.player, 1, "food");
            if (session.events() != null) session.events().call(heal);
            if (!heal.isCancelled()) session.player.regenerateFromFood();
        }
        if (before.food() != after.food() || before.saturation() != after.saturation() || health != session.player.health()) {
            sendVitals(session.player.inputTick(), false);
        }
    }

    private float equipmentSpeed = 1F;

    void updateEquipmentSpeed() {
        float factor = movementMultiplier(session.player, session.movement.posture);
        if (factor == equipmentSpeed) return;
        equipmentSpeed = factor;
        sendVitals(session.player.inputTick(), true);
    }

    static float movementMultiplier(SteorraPlayer player, BedrockPlayerMovement.Posture posture) {
        if (player.gameMode() == 6) return 1F;
        var armor = player.survivalSlots().armor();
        float factor = 1F;
        var boots = armor.get(3);
        var leggings = armor.get(2);
        if (boots.count() != 0 && !boots.metadata().enchantments().isEmpty()) {
            int depth = Math.min(3, EnchantmentRegistry.level(boots, "depth_strider"));
            int soul = Math.min(3, EnchantmentRegistry.level(boots, "soul_speed"));
            float feet = player.y() - BedrockProtocol.PLAYER_POSITION_OFFSET;
            if (depth > 0 && PlayerCollision.inWater(
                    player.world(), player.x(), feet + 0.1, player.z())) factor += depth * (player.onGround() ? 0.2F : 0.1F);
            int floor = (int) Math.floor(feet - 0.01);
            if (soul > 0 && player.onGround() && floor >= player.world().settings().minY()
                    && floor <= player.world().settings().maxY()) {
                String block = player.world().blockState((int) Math.floor(player.x()), floor,
                        (int) Math.floor(player.z())).identifier();
                if (block.equals("minecraft:soul_sand") || block.equals("minecraft:soul_soil"))
                    factor += 0.3F + soul * 0.105F;
            }
        }
        if (posture == BedrockPlayerMovement.Posture.CROUCHING)
            factor *= 1F + 0.5F * Math.min(3, EnchantmentRegistry.level(leggings, "swift_sneak"));
        return factor;
    }

    void sendVitals(long tick, boolean includeMovement) {
        session.sendPacket(new PlayerAttributesPacket(session.player.entityRuntimeId(), tick, session.player.health(), session.player.hunger(), includeMovement,
                equipmentSpeed * (0.1F + 0.02F * effectLevel(SplashPotion.SWIFTNESS))
                        * (1F - 0.15F * effectLevel(SplashPotion.SLOWNESS))),
                true);
        if (includeMovement) sendExperience(tick);
    }

    void sendExperience(long tick) {
        var xp = session.player.experience();
        session.sendPacket(new PlayerExperiencePacket(session.player.entityRuntimeId(), tick, xp.level(), xp.progress(),
                com.jaiden.steorra.core.player.PlayerExperience.MAX_LEVEL), true);
    }

    private record Eating(int slot, BuildingInventory.Stack stack, long started) {}

    boolean isEating() {
        return eating != null;
    }

    boolean usingHeldConsumable() {
        return eating != null && eating.slot() == session.player.selectedSlot()
                && eating.stack().sameKind(session.player.heldItem())
                && System.nanoTime() - eating.started() <= FOOD_USE_TIMEOUT;
    }

    boolean isEating(int slot) {
        return eating != null && eating.slot() == slot;
    }

    void resetNutritionTimer() {
        nextNutritionNanos = 0;
    }
}
