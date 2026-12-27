package com.jaiden.steorra.api.world;

public record WorldRules(int borderRadius, boolean daylightCycle, boolean weatherCycle, boolean fireTick,
                         boolean fallDamage, boolean naturalRegeneration) {
    public static final WorldRules DEFAULT = new WorldRules(0, true, true, true, true, true);

    public WorldRules {
        if (borderRadius < 0 || borderRadius > 30_000_000) throw new IllegalArgumentException("Invalid border radius");
    }

    public boolean contains(double x, double z) {
        return borderRadius == 0 || x >= -borderRadius && x < borderRadius && z >= -borderRadius && z < borderRadius;
    }

    public boolean containsPlayer(double x, double z) {
        return borderRadius == 0 || x >= -borderRadius + 0.3 && x <= borderRadius - 0.3
                && z >= -borderRadius + 0.3 && z <= borderRadius - 0.3;
    }
}
