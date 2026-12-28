package com.jaiden.steorra.api.player;

import com.jaiden.steorra.core.gameplay.SplashPotion;
import java.util.*;

public final class TemporaryEffects {
    public enum Type {
        SPEED(1, SplashPotion.SWIFTNESS), HASTE(3, null), STRENGTH(5, SplashPotion.STRENGTH),
        JUMP(8, null), REGENERATION(10, SplashPotion.REGENERATION), RESISTANCE(11, null),
        FIRE_RESISTANCE(12, SplashPotion.FIRE_RESISTANCE), NIGHT_VISION(16, null);

        public final int id;
        public final SplashPotion family;

        Type(int id, SplashPotion family) {
            this.id = id;
            this.family = family;
        }

        public static Type of(SplashPotion family) {
            return switch (family) {
                case SWIFTNESS -> SPEED;
                case STRENGTH -> STRENGTH;
                case REGENERATION -> REGENERATION;
                case FIRE_RESISTANCE -> FIRE_RESISTANCE;
                default -> null;
            };
        }
    }

    private final Map<String, Map<Type, Integer>> sources = new HashMap<>();
    private volatile Map<Type, Integer> levels = Map.of();

    public synchronized void replace(String source, Map<Type, Integer> values) {
        if (source == null || source.isBlank()) throw new IllegalArgumentException("Missing effect source");
        if (values.equals(sources.getOrDefault(source, Map.of()))) return;
        if (values.values().stream().anyMatch(level -> level < 1 || level > 4))
            throw new IllegalArgumentException("Effect level must be 1 to 4");
        if (values.isEmpty()) sources.remove(source);
        else sources.put(source, Map.copyOf(values));
        var merged = new EnumMap<Type, Integer>(Type.class);
        for (var effects : sources.values()) effects.forEach((key, value) -> merged.merge(key, value, Math::max));
        levels = Map.copyOf(merged);
    }

    public int level(Type type) { return levels.getOrDefault(type, 0); }
    public Map<Type, Integer> levels() { return levels; }
    public synchronized void clear() {
        sources.clear();
        levels = Map.of();
    }
}
