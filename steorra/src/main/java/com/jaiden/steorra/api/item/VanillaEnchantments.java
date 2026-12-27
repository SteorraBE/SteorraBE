package com.jaiden.steorra.api.item;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

public final class VanillaEnchantments {
    private static final List<String> NAMES = List.of("protection", "fire_protection", "feather_falling",
            "blast_protection", "projectile_protection", "thorns", "respiration", "depth_strider",
            "aqua_affinity", "sharpness", "smite", "bane_of_arthropods", "knockback",
            "fire_aspect", "looting", "efficiency", "silk_touch", "unbreaking", "fortune",
            "power", "punch", "flame", "infinity", "luck_of_the_sea", "lure", "frost_walker",
            "mending", "binding", "vanishing", "impaling", "riptide", "loyalty", "channeling",
            "multishot", "piercing", "quick_charge", "soul_speed", "swift_sneak");
    private static final Map<String, Integer> IDS = IntStream.range(0, NAMES.size()).boxed()
            .collect(java.util.stream.Collectors.toUnmodifiableMap(NAMES::get, i -> i));
    private VanillaEnchantments() {}
    public static int id(String name) {
        String key = name.startsWith("minecraft:") ? name.substring(10) : name;
        return IDS.getOrDefault(key, -1);
    }
}
