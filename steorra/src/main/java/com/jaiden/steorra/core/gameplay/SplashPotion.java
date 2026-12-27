package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.api.item.ItemBuilder;
import com.jaiden.steorra.api.item.ItemMetadata;
import com.jaiden.steorra.api.nbt.CompoundTag;
import com.jaiden.steorra.api.nbt.IntTag;
import com.jaiden.steorra.core.player.BuildingInventory.Stack;

public enum SplashPotion {
    SLOWNESS(17, 2, 0, 1350, 0x5A6C81),
    LONG_SLOWNESS(18, 2, 0, 3600, 0x5A6C81),
    POISON(25, 19, 0, 675, 0x4E9331),
    LONG_POISON(26, 19, 0, 1800, 0x4E9331),
    POISON_II(27, 19, 1, 330, 0x4E9331),
    WEAKNESS(34, 18, 0, 1350, 0x484D48),
    LONG_WEAKNESS(35, 18, 0, 3600, 0x484D48),
    HEALING(21, 6, 0, 0, 0xF82423),
    HEALING_II(22, 6, 1, 0, 0xF82423),
    HARMING(23, 7, 0, 0, 0x430A09),
    HARMING_II(24, 7, 1, 0, 0x430A09),
    STRENGTH(31, 5, 0, 2700, 0x932423),
    LONG_STRENGTH(32, 5, 0, 7200, 0x932423),
    STRENGTH_II(33, 5, 1, 1350, 0x932423),
    LONG_REGENERATION(29, 10, 0, 1800, 0xCD5CAB),
    REGENERATION_II(30, 10, 1, 330, 0xCD5CAB),
    LONG_SWIFTNESS(15, 1, 0, 7200, 0x7CAFC6),
    SWIFTNESS_II(16, 1, 1, 1350, 0x7CAFC6),
    LONG_FIRE_RESISTANCE(13, 12, 0, 7200, 0xE49A3A),
    REGENERATION(28, 10, 0, 675, 0xCD5CAB),
    SWIFTNESS(14, 1, 0, 2700, 0x7CAFC6),
    FIRE_RESISTANCE(12, 12, 0, 2700, 0xE49A3A);

    static final String KEY = "steorra:potion";
    public final int variant, effect, amplifier, ticks, color;

    SplashPotion(int variant, int effect, int amplifier, int ticks, int color) {
        this.variant = variant;
        this.effect = effect;
        this.amplifier = amplifier;
        this.ticks = ticks;
        this.color = color;
    }

    public SplashPotion family() {
        return switch (this) {
            case LONG_SLOWNESS -> SLOWNESS;
            case LONG_POISON, POISON_II -> POISON;
            case LONG_WEAKNESS -> WEAKNESS;
            case LONG_STRENGTH, STRENGTH_II -> STRENGTH;
            case LONG_REGENERATION, REGENERATION_II -> REGENERATION;
            case LONG_SWIFTNESS, SWIFTNESS_II -> SWIFTNESS;
            case LONG_FIRE_RESISTANCE -> FIRE_RESISTANCE;
            case HARMING_II -> HARMING;
            case HEALING_II -> HEALING;
            default -> this;
        };
    }

    public boolean hostile() {
        return switch (family()) {
            case HARMING, POISON, SLOWNESS, WEAKNESS -> true;
            default -> false;
        };
    }

    public Stack stack() {
        var builder = ItemBuilder.of("minecraft:splash_potion");
        if (this != HEALING_II) builder.persistentData(CompoundTag.builder().putInt(KEY, variant).build());
        return builder.build();
    }

    public static SplashPotion byVariant(int id) {
        for (var type : values()) if (type.variant == id) return type;
        return null;
    }

    public static SplashPotion from(ItemMetadata metadata) {
        var value = metadata.persistentData().value().get(KEY);
        if (value == null) return HEALING_II;
        return value instanceof IntTag id ? byVariant(id.value()) : null;
    }
}
