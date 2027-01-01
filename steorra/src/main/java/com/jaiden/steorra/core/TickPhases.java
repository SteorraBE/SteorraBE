package com.jaiden.steorra.core;

import java.util.function.LongConsumer;

record TickPhases(Runnable prepare, Runnable scheduler, Runnable signals, LongConsumer blocks,
                  Runnable hazards, Runnable projectiles, Runnable chunks, LongConsumer mobs,
                  Runnable extensions, LongConsumer maintenance, Runnable backup) {
    void run(long tick) {
        prepare.run();
        timed("Scheduler", scheduler);
        timed("EventBus", signals);
        timed("BlockUpdates", blocks, tick);
        hazards.run();
        projectiles.run();
        chunks.run();
        timed("Mobs", mobs, tick);
        timed("Plugins", extensions);
        timed("WorldMaintenance", maintenance, tick);
        backup.run();
    }

    private static void timed(String name, Runnable phase) {
        TimingsProfiler.startSection(name);
        try { phase.run(); }
        finally { TimingsProfiler.endSection(name); }
    }

    private static void timed(String name, LongConsumer phase, long tick) {
        TimingsProfiler.startSection(name);
        try { phase.accept(tick); }
        finally { TimingsProfiler.endSection(name); }
    }
}
