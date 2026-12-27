package com.jaiden.steorra.core.gameplay;

public final class ActivePotion {
    private final SplashPotion family;
    private SplashPotion stronger;
    private int normalTicks;
    private int strongTicks;

    public ActivePotion(SplashPotion potion) {
        if (potion.ticks == 0) throw new IllegalArgumentException("Expected a timed effect");
        family = potion.family();
    }

    public boolean extend(SplashPotion potion, int ticks) {
        if (potion.family() != family) throw new IllegalArgumentException("Mismatched potion family");
        if (potion.amplifier > 0) {
            if (ticks <= strongTicks) return false;
            stronger = potion;
            strongTicks = ticks;
            return true;
        }
        if (ticks <= normalTicks) return false;
        normalTicks = ticks;
        return strongTicks == 0;
    }

    public SplashPotion visible() {
        return strongTicks > 0 ? stronger : family;
    }

    public int remaining() {
        return strongTicks > 0 ? strongTicks : normalTicks;
    }

    public void snapshot(int[] durations) {
        durations[family.ordinal()] = normalTicks;
        if (stronger != null) durations[stronger.ordinal()] = strongTicks;
    }

    public void tick() {
        if (normalTicks > 0) normalTicks--;
        if (strongTicks > 0) strongTicks--;
    }
}
