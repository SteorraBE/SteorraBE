package com.jaiden.steorra.core.runtime;

import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.time.Instant;
import java.util.concurrent.*;

public final class RunGuard implements AutoCloseable {
    private final FileChannel lock;
    private final Path marker;
    private final ScheduledExecutorService monitor = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().daemon().name("Steorra-Watchdog").factory());
    private volatile long heartbeat;
    private long reported;
    private final boolean crashed;

    public RunGuard(Path root) throws IOException {
        marker = root.resolve(".steorra-running");
        lock = FileChannel.open(root.resolve(".steorra-lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        try {
            if (lock.tryLock() == null) throw new IOException("Another Steorra process owns this folder");
            crashed = Files.exists(marker);
            Files.writeString(marker, Instant.now() + " pid " + ProcessHandle.current().pid());
        } catch (Exception e) {
            lock.close();
            throw e;
        }
    }

    public boolean crashed() { return crashed; }
    public void pulse() { heartbeat = System.nanoTime(); }

    public void watch(Thread tick, int seconds) {
        if (seconds == 0) return;
        pulse();
        monitor.scheduleWithFixedDelay(() -> {
            long last = heartbeat;
            long stalled = System.nanoTime() - last;
            if (stalled < TimeUnit.SECONDS.toNanos(seconds) || last == reported) return;
            reported = last;
            var report = new StringBuilder("[Watchdog] No tick for ").append(TimeUnit.NANOSECONDS.toSeconds(stalled))
                    .append(" seconds. ").append(tick.getName()).append(" ").append(tick.getState());
            for (var line : tick.getStackTrace()) report.append("\n    at ").append(line);
            System.err.println(report);
        }, 1, 1, TimeUnit.SECONDS);
    }

    public void clean() throws IOException { Files.deleteIfExists(marker); }

    @Override public void close() throws IOException {
        monitor.shutdownNow();
        lock.close();
    }
}
