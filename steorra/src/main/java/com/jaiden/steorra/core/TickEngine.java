package com.jaiden.steorra.core;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;

record TickEngine(AtomicBoolean running, AtomicLong tickCount, Runnable pulse,
                  TickPhases phases, Metrics metrics, Consumer<String> warn) implements Runnable {
    static final int TICKS_PER_SECOND = 20;
    static final long TICK_INTERVAL_NS = 1_000_000_000L / TICKS_PER_SECOND;
    private static final double MAX_LAG_RATIO = 2.0;

    interface Metrics {
        void accept(long start, long duration);
    }

    static long windowsSleepMillis(long nanos) {
        long millis = Math.ceilDiv(nanos, 1_000_000L);
        return millis % 10 == 0 ? millis - 1 : millis;
    }

    private static void sleepWindowsTick(long remaining) {
        try {
            Thread.sleep(windowsSleepMillis(remaining));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    @Override public void run() {
        java.util.function.LongConsumer pause = System.getProperty("os.name", "").startsWith("Windows")
                ? TickEngine::sleepWindowsTick : LockSupport::parkNanos;
        long nextTickTime = System.nanoTime();
        int consecutiveFailures = 0;

        while (running.get()) {
            pulse.run();
            long tickStart = System.nanoTime();

            try {
                long tick = tickCount.incrementAndGet();
                TimingsProfiler.startSection("Tick");
                phases.run(tick);
                consecutiveFailures = 0;
            } catch (RuntimeException | LinkageError | AssertionError failure) {
                if (++consecutiveFailures >= 3) throw failure;
                System.err.println("[Server] Tick " + tickCount.get() + " failed");
                failure.printStackTrace(System.err);
            } finally {
                TimingsProfiler.endSection("Tick");
            }

            long tickDuration = System.nanoTime() - tickStart;
            metrics.accept(tickStart, tickDuration);
            TimingsProfiler.recordTick(tickDuration);

            nextTickTime += TICK_INTERVAL_NS;
            long sleepNs = nextTickTime - System.nanoTime();

            if (sleepNs > 0) {
                waitForTick(nextTickTime, System::nanoTime, pause);
            } else {
                double lagRatio = -sleepNs / (double) TICK_INTERVAL_NS;
                if (lagRatio > MAX_LAG_RATIO) {
                    warn.accept(String.format("Server overloaded! Lag ratio: %.2fx", lagRatio));
                    nextTickTime = System.nanoTime();
                }
            }

        }
    }

    static void waitForTick(long deadline, java.util.function.LongSupplier clock,
                            java.util.function.LongConsumer park) {
        boolean interrupted = false;
        long remaining;
        while ((remaining = deadline - clock.getAsLong()) > 0) {
            park.accept(remaining);
            interrupted |= Thread.interrupted();
        }
        if (interrupted) Thread.currentThread().interrupt();
    }
}
