package com.jaiden.steorra.core.network.bedrock;

final class MovementBudget {
    private static final double HORIZONTAL_BURST = 10;
    private double horizontal = HORIZONTAL_BURST;
    private double ascent = 4;
    private long last;
    private boolean started;

    boolean allow(double dx, double dy, double dz, boolean survival, long now) {
        double elapsed = started ? Math.max(0, now - last) / 1_000_000_000.0 : 0;
        started = true;
        last = now;
        horizontal = Math.min(HORIZONTAL_BURST, horizontal + elapsed * (survival ? 13 : 32));
        ascent = Math.min(4, ascent + elapsed * (survival ? 11 : 32));
        double distance = Math.hypot(dx, dz);
        return distance <= horizontal && dy <= ascent;
    }

    void consume(double dx, double dy, double dz) {
        horizontal -= Math.hypot(dx, dz);
        ascent -= Math.max(0, dy);
    }

    void reset() {
        horizontal = HORIZONTAL_BURST;
        ascent = 4;
        started = false;
    }
}
