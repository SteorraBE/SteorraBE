package com.jaiden.steorra.api.item;

import com.jaiden.steorra.core.player.BuildingInventory.Stack;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public final class EnchantmentRegistry {
    private static final EnchantmentRegistry GLOBAL = new EnchantmentRegistry();
    private final ConcurrentMap<String, Effect> effects = new ConcurrentHashMap<>();
    public static EnchantmentRegistry global() { return GLOBAL; }
    public AutoCloseable register(String identifier, Effect effect) {
        Objects.requireNonNull(identifier, "identifier");
        Objects.requireNonNull(effect, "effect");
        if (VanillaEnchantments.id(identifier) >= 0 || !identifier.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"))
            throw new IllegalArgumentException("Use a namespaced custom enchantment ID");
        if (effects.putIfAbsent(identifier, effect) != null)
            throw new IllegalArgumentException("Enchantment already registered: " + identifier);
        return () -> effects.remove(identifier, effect);
    }
    public int attackDamage(Stack weapon, String target, int base) {
        int damage = base;
        int sharpness = level(weapon, "sharpness");
        if (sharpness > 0) damage += 1 + sharpness / 2;
        if (target != null) {
            int bonus = switch (target) {
                case "minecraft:zombie", "minecraft:zombie_villager", "minecraft:zombie_villager_v2",
                        "minecraft:zombie_pigman", "minecraft:husk", "minecraft:drowned", "minecraft:skeleton",
                        "minecraft:stray", "minecraft:bogged", "minecraft:wither_skeleton", "minecraft:wither",
                        "minecraft:phantom", "minecraft:skeleton_horse", "minecraft:zombie_horse" -> level(weapon, "smite");
                case "minecraft:spider", "minecraft:cave_spider", "minecraft:silverfish", "minecraft:endermite",
                        "minecraft:bee" -> level(weapon, "bane_of_arthropods");
                default -> 0;
            };
            damage += 5 * Math.min(5, bonus) / 2;
        }
        for (var entry : weapon.metadata().enchantments().entrySet()) {
            Effect effect = effects.get(entry.getKey());
            if (effect != null) damage = Math.max(0, effect.attackDamage(weapon, entry.getValue(), target, damage));
        }
        return damage;
    }
    public double miningSpeed(Stack tool, double base) {
        int efficiency = level(tool, "efficiency");
        double speed = efficiency == 0 ? base : base * (1 + efficiency * efficiency);
        for (var entry : tool.metadata().enchantments().entrySet()) {
            Effect effect = effects.get(entry.getKey());
            if (effect != null) speed = Math.max(0, effect.miningSpeed(tool, entry.getValue(), speed));
        }
        return speed;
    }
    public enum DamageKind {
        MELEE, PROJECTILE, EXPLOSION, CONTACT, FIRE, BURN, MAGIC, POISON, THORNS, FALL, VOID, STARVATION, OTHER;

        public boolean usesArmor() {
            return switch (this) {
                case MELEE, PROJECTILE, EXPLOSION, CONTACT, FIRE, THORNS -> true;
                default -> false;
            };
        }
    }

    public int damageTaken(List<Stack> armor, String cause, int base) {
        var kind = switch (cause.trim()) {
            case "tried to swim in lava.", "went up in flames.", "burned to death.", "fire", "lava" -> DamageKind.FIRE;
            case "was blown up.", "explosion" -> DamageKind.EXPLOSION;
            case "was shot.", "projectile" -> DamageKind.PROJECTILE;
            case "hit the ground too hard.", "died using an ender pearl.", "fall" -> DamageKind.FALL;
            case "fell out of the world." -> DamageKind.VOID;
            case "starved." -> DamageKind.STARVATION;
            default -> DamageKind.OTHER;
        };
        return damageTaken(armor, cause, base, kind);
    }

    public int damageTaken(List<Stack> armor, String cause, int base, DamageKind kind) {
        int reduction = 0;
        for (var piece : armor) {
            if (kind == DamageKind.VOID || kind == DamageKind.STARVATION) break;
            reduction += level(piece, "protection");
            reduction += switch (kind) {
                case FIRE, BURN -> 2 * level(piece, "fire_protection");
                case EXPLOSION -> 2 * level(piece, "blast_protection");
                case PROJECTILE -> 2 * level(piece, "projectile_protection");
                case FALL -> com.jaiden.steorra.core.player.SurvivalSlots.armorSlot(piece) == 3
                        ? 3 * level(piece, "feather_falling") : 0;
                default -> 0;
            };
        }
        if (base <= 0) return 0;
        int damage = Math.max(1, (int) ((long) base * (25 - Math.min(20, reduction)) / 25));
        for (var piece : armor) for (var entry : piece.metadata().enchantments().entrySet()) {
            Effect effect = effects.get(entry.getKey());
            if (effect != null) damage = Math.max(0, effect.damageTaken(piece, entry.getValue(), cause, damage));
        }
        return damage;
    }
    public boolean wear(Stack item) {
        int level = level(item, "unbreaking");
        var random = java.util.concurrent.ThreadLocalRandom.current();
        boolean wear = level == 0 || random.nextInt(level + 1) == 0
                || com.jaiden.steorra.core.player.SurvivalSlots.armorSlot(item) >= 0 && random.nextFloat() < 0.6F;
        for (var entry : item.metadata().enchantments().entrySet()) {
            Effect effect = effects.get(entry.getKey());
            if (effect != null) wear = effect.wear(item, entry.getValue(), wear);
        }
        return wear;
    }
    public static int level(Stack item, String name) {
        return item.metadata().enchantments().getOrDefault("minecraft:" + name,
                item.metadata().enchantments().getOrDefault(name, 0));
    }
    public interface Effect {
        default int attackDamage(Stack item, int level, String target, int damage) { return damage; }
        default double miningSpeed(Stack item, int level, double speed) { return speed; }
        default int damageTaken(Stack item, int level, String cause, int damage) { return damage; }
        default boolean wear(Stack item, int level, boolean wear) { return wear; }
    }
}
