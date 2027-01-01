package com.jaiden.steorra.core.network.bedrock;

import java.util.concurrent.TimeUnit;

final class GameplayMetrics {
    enum Event { HIT, COOLDOWN, IMMUNE, REACH, EXPIRED, CANCELLED, CORRECTION }

    private static final int SECONDS = 10;
    private final long[] seconds = new long[SECONDS];
    private final int[][] counts = new int[SECONDS][Event.values().length];
    private final long[] peakHit = new long[SECONDS];

    void record(Event event) {
        record(event, System.nanoTime(), 0);
    }

    synchronized void record(Event event, long now, long elapsed) {
        long second = TimeUnit.NANOSECONDS.toSeconds(now);
        int slot = Math.floorMod(second, SECONDS);
        if (seconds[slot] != second) {
            seconds[slot] = second;
            java.util.Arrays.fill(counts[slot], 0);
            peakHit[slot] = 0;
        }
        counts[slot][event.ordinal()]++;
        if (event == Event.HIT) peakHit[slot] = Math.max(peakHit[slot], elapsed);
    }

    synchronized String summary(long now) {
        long second = TimeUnit.NANOSECONDS.toSeconds(now);
        int[] totals = new int[Event.values().length];
        long peak = 0;
        for (int slot = 0; slot < SECONDS; slot++) {
            long age = second - seconds[slot];
            if (age < 0 || age >= SECONDS) continue;
            for (int i = 0; i < totals.length; i++) totals[i] += counts[slot][i];
            peak = Math.max(peak, peakHit[slot]);
        }
        return "PvP 10s | Hits " + totals[Event.HIT.ordinal()]
                + (totals[Event.HIT.ordinal()] == 0 ? "" : " | Processing peak " + TimeUnit.NANOSECONDS.toMillis(peak) + " ms")
                + " | Cooldown " + totals[Event.COOLDOWN.ordinal()] + " | Immune " + totals[Event.IMMUNE.ordinal()]
                + " | Reach/sight " + totals[Event.REACH.ordinal()] + " | Late " + totals[Event.EXPIRED.ordinal()]
                + " | Cancelled " + totals[Event.CANCELLED.ordinal()] + " | Corrections " + totals[Event.CORRECTION.ordinal()];
    }
}
