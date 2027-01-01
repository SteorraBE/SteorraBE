package com.jaiden.steorra.api.scheduler;

import com.jaiden.steorra.core.CallbackFailure;
import com.jaiden.steorra.core.TimingsProfiler;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public class Scheduler {
    private static final int HOUSEKEEPING_INTERVAL_TICKS = 20;
    private static final int MAX_SYNC_TASKS_PER_TICK = 10_000;

    private final ConcurrentLinkedQueue<SyncTask> syncTasks = new ConcurrentLinkedQueue<>();
    private final ScheduledThreadPoolExecutor asyncPool;
    private final ConcurrentLinkedQueue<Future<?>> pendingTasks = new ConcurrentLinkedQueue<>();
    private int housekeepingTicker;
    private long currentTick;
    private final java.util.PriorityQueue<Delayed> delayed = new java.util.PriorityQueue<>(
            java.util.Comparator.comparingLong(Delayed::tick));

    private record Delayed(long tick, FutureTask<Void> task) {}

    private static FutureTask<Void> tracked(Runnable task) {
        return new FutureTask<>(task, null) {
            @Override protected void done() {
                if (state() == Future.State.FAILED)
                    CallbackFailure.report("[Scheduler] " + task.getClass().getName(), exceptionNow());
            }
        };
    }

    public Future<?> submitDelayedTask(Runnable task, long ticks) {
        if (ticks < 1) throw new IllegalArgumentException("Expected positive tick delay");
        var future = tracked(task);
        synchronized (delayed) {
            delayed.add(new Delayed(Math.addExact(currentTick, ticks), future));
            pendingTasks.add(future);
        }
        return future;
    }

    private void advanceDelayed() {
        synchronized (delayed) {
            currentTick++;
            while (!delayed.isEmpty() && delayed.peek().tick() <= currentTick) {
                var future = delayed.remove().task();
                if (!future.isCancelled()) runSyncTask(new SyncTask() {
                    @Override public void run() { future.run(); }
                });
            }
        }
    }

    public Scheduler() {
        int cores = Math.max(2, Math.min(Runtime.getRuntime().availableProcessors(), 8));
        AtomicInteger threadCounter = new AtomicInteger(1);

        asyncPool = new ScheduledThreadPoolExecutor(cores, r -> {
            Thread t = new Thread(r);
            t.setName("AsyncScheduler-" + threadCounter.getAndIncrement());
            t.setDaemon(true);
            return t;
        });

        asyncPool.setRemoveOnCancelPolicy(true);
    }

    public void runSyncTask(SyncTask task) {
        syncTasks.add(Objects.requireNonNull(task, "task"));
    }

    public Future<?> submitSyncTask(Runnable task) {
        Objects.requireNonNull(task, "task");
        FutureTask<Void> future = tracked(task);
        runSyncTask(new SyncTask() {
            @Override public void run() { future.run(); }
        });
        pendingTasks.add(future);
        return future;
    }

    public void runAsyncTask(AsyncTask task) {
        submitAsyncTask(Objects.requireNonNull(task, "task")::run);
    }

    public Future<?> submitAsyncTask(Runnable task) {
        Objects.requireNonNull(task, "task");
        Future<?> future = asyncPool.submit(() -> {
            String section = "Async > " + task.getClass().getSimpleName();
            TimingsProfiler.startSection(section);
            try {
                task.run();
            } catch (Throwable e) {
                CallbackFailure.report("[Scheduler] Failed async task " + section, e);
            } finally {
                TimingsProfiler.endSection(section);
            }
        });
        pendingTasks.add(future);
        return future;
    }

    public void tick() {
        advanceDelayed();
        TimingsProfiler.startSection("SyncTasks");
        try {
            SyncTask task;
            int executed = 0;
            while (executed++ < MAX_SYNC_TASKS_PER_TICK && (task = syncTasks.poll()) != null) {
                String section = task.getClass().getSimpleName();
                TimingsProfiler.startSection(section);
                try {
                    task.run();
                } catch (Throwable e) {
                    CallbackFailure.report("[Scheduler] Failed sync task " + section, e);
                } finally {
                    TimingsProfiler.endSection(section);
                }
            }
        } finally {
            TimingsProfiler.endSection("SyncTasks");
        }

        if (++housekeepingTicker >= HOUSEKEEPING_INTERVAL_TICKS) {
            housekeepingTicker = 0;
            TimingsProfiler.startSection("Housekeeping");
            try {
                pendingTasks.removeIf(Future::isDone);
                synchronized (delayed) { delayed.removeIf(d -> d.task().isCancelled()); }
            } finally {
                TimingsProfiler.endSection("Housekeeping");
            }
        }
    }

    public void scheduleRepeatingTask(Runnable task, long ticks) {
        scheduleAsyncRepeatingTask(task, ticks);
    }

    public ScheduledFuture<?> scheduleAsyncRepeatingTask(Runnable task, long ticks) {
        Objects.requireNonNull(task, "task");
        if (ticks <= 0 || ticks > Long.MAX_VALUE / 50L) {
            throw new IllegalArgumentException("ticks must produce a positive delay");
        }
        long delay = ticks * 50L;
        ScheduledFuture<?> future = asyncPool.scheduleAtFixedRate(() -> {
            String section = "Repeating > " + task.getClass().getSimpleName();
            TimingsProfiler.startSection(section);
            try {
                task.run();
            } catch (Throwable e) {
                CallbackFailure.report("[Scheduler] Failed repeating task " + section, e);
            } finally {
                TimingsProfiler.endSection(section);
            }
        }, delay, delay, TimeUnit.MILLISECONDS);
        pendingTasks.add(future);
        return future;
    }

    public int getPendingTasksCount() {
        pendingTasks.removeIf(Future::isDone);
        return pendingTasks.size();
    }

    public List<Future<?>> getPendingTasks() {
        pendingTasks.removeIf(Future::isDone);
        return List.copyOf(pendingTasks);
    }

    public void shutdown() {
        pendingTasks.forEach(task -> task.cancel(true));
        asyncPool.shutdownNow();
        synchronized (delayed) { delayed.clear(); }
        syncTasks.clear();
        pendingTasks.clear();
    }
}
