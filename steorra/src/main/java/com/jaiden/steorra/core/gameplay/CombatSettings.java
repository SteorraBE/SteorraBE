package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.core.Server;

import java.util.Map;
import java.util.concurrent.TimeUnit;

public record CombatSettings(double reach, long swingNanos, long hurtNanos, long arrowHurtNanos,
                             double horizontal, float groundLift, float airLift, double sprintBonus,
                             double enchantBonus, double arrowPush, double criticalMultiplier,
                             double meleeDamageScale, double arrowDamageScale, long maxHitDelayNanos) {
    private static final CombatSettings DEFAULT = read(Map.of());

    public static CombatSettings current() {
        var server = Server.getInstance();
        return server == null ? DEFAULT : server.combatSettings();
    }

    public static CombatSettings read(Map<?, ?> config) {
        return new CombatSettings(number(config, "reach", 3.25, 1, 6),
                interval(config, "swing-ms", 350), interval(config, "hurt-ms", 500),
                interval(config, "arrow-hurt-ms", 500),
                number(config, "horizontal", 0.30, 0, 2),
                (float) number(config, "ground-lift", 0.28, 0, 1),
                (float) number(config, "air-lift", 0.12, 0, 1),
                number(config, "sprint-bonus", 0.15, 0, 1),
                number(config, "knockback-per-level", 0.12, 0, 1),
                number(config, "arrow-push", 0.25, 0, 2),
                number(config, "critical-multiplier", 1.5, 1, 3),
                number(config, "melee-damage-scale", 1, 0, 3),
                number(config, "arrow-damage-scale", 1, 0, 3),
                TimeUnit.MILLISECONDS.toNanos(Math.round(number(config, "max-hit-delay-ms", 250, 1, 2000))));
    }

    private static long interval(Map<?, ?> config, String key, int fallback) {
        return TimeUnit.MILLISECONDS.toNanos(Math.round(number(config, key, fallback, 0, 5000)));
    }

    private static double number(Map<?, ?> config, String key, double fallback, double min, double max) {
        Object raw = config.get(key);
        if (raw == null) return fallback;
        if (!(raw instanceof Number n) || !Double.isFinite(n.doubleValue()) || n.doubleValue() < min || n.doubleValue() > max)
            throw new IllegalArgumentException("combat." + key + " must be between " + min + " and " + max);
        return n.doubleValue();
    }

    public int pvpDamage(int base, boolean arrow) {
        double scale = arrow ? arrowDamageScale : meleeDamageScale;
        if (base <= 0 || scale == 0) return 0;
        return (int) Math.clamp(Math.round(base * scale), 1L, Integer.MAX_VALUE);
    }

    public boolean timely(long sent, long now) {
        long delay = now - sent;
        return delay >= 0 && delay <= maxHitDelayNanos;
    }

    public double meleePush(boolean sprinting, int knockback) {
        return horizontal + (sprinting ? sprintBonus : 0) + enchantBonus * Math.clamp(knockback, 0, 2);
    }
}
