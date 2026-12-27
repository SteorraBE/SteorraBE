package com.jaiden.steorra.core;

import java.lang.management.BufferPoolMXBean;
import java.lang.management.ManagementFactory;
import java.util.Locale;

final class TimingsResources {
    private static final long SECOND = 1_000_000_000L;
    private static final double MIB = 1024.0 * 1024;
    private static final Runtime JVM = Runtime.getRuntime();
    private static final com.sun.management.OperatingSystemMXBean OS =
            ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean bean
                    ? bean : null;
    private static final BufferPoolMXBean DIRECT = ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class)
            .stream().filter(pool -> pool.getName().equals("direct")).findFirst().orElse(null);
    private static final java.util.List<java.lang.management.GarbageCollectorMXBean> COLLECTORS =
            ManagementFactory.getGarbageCollectorMXBeans();

    record Sample(long time, long cpu, long heap, long collections, long gcMillis) {
        static Sample read() {
            long count = 0, millis = 0;
            boolean counted = false, timed = false;
            for (var gc : COLLECTORS) {
                long n = gc.getCollectionCount(), ms = gc.getCollectionTime();
                if (n >= 0) { count += n; counted = true; }
                if (ms >= 0) { millis += ms; timed = true; }
            }
            return new Sample(System.nanoTime(), OS == null ? -1 : OS.getProcessCpuTime(),
                    JVM.totalMemory() - JVM.freeMemory(), counted ? count : -1, timed ? millis : -1);
        }
    }

    private final int processors = JVM.availableProcessors();
    private Sample start, last;
    private long elapsed, cpu, heapChange, peakHeap, collections, gcMillis;
    private double recent = -1, peak = -1;
    private String pausedReport;

    TimingsResources() {
        reset(Sample.read(), true);
    }

    void reset(Sample sample, boolean running) {
        elapsed = cpu = heapChange = collections = gcMillis = 0;
        recent = peak = -1;
        peakHeap = sample.heap;
        pausedReport = null;
        resume(sample);
        if (!running) pause(sample);
    }

    void resume(Sample sample) {
        if (pausedReport != null) {
            elapsed += last.time - start.time;
            heapChange += last.heap - start.heap;
            cpu = addDelta(cpu, start.cpu, last.cpu);
            collections = addDelta(collections, start.collections, last.collections);
            gcMillis = addDelta(gcMillis, start.gcMillis, last.gcMillis);
        }
        start = last = sample;
        pausedReport = null;
    }

    void pause(Sample sample) {
        pausedReport = report(sample);
        last = sample;
    }

    boolean due(long now) {
        return pausedReport == null && now - last.time >= SECOND;
    }

    void sample(Sample current) {
        if (!due(current.time)) return;
        recent = cores(addDelta(0, last.cpu, current.cpu), current.time - last.time);
        peak = Math.max(recent, peak);
        peakHeap = Math.max(peakHeap, current.heap);
        last = current;
    }

    private static long addDelta(long total, long before, long after) {
        return total < 0 || before < 0 || after < before ? -1 : total + after - before;
    }

    private static double cores(long cpu, long elapsed) {
        return cpu < 0 || elapsed <= 0 ? -1 : (double) cpu / elapsed;
    }

    private String percent(double cores) {
        return cores < 0 ? "n/a" : String.format(Locale.ROOT, "%.2f%%", Math.min(100, cores * 100 / processors));
    }

    private static String memory(long bytes) {
        return bytes < 0 ? "n/a" : String.format(Locale.ROOT, "%.1f MiB", bytes / MIB);
    }

    long duration(long now) {
        return elapsed + (pausedReport == null ? now : last.time) - start.time;
    }

    String summary(Sample current) {
        if (pausedReport != null) current = last;
        double average = cores(addDelta(cpu, start.cpu, current.cpu), duration(current.time));
        return "Average CPU " + percent(average) + "  |  Java heap " + memory(current.heap)
                + " of " + memory(JVM.maxMemory());
    }

    String report(Sample current) {
        if (pausedReport != null) return pausedReport;
        sample(current);
        long window = duration(current.time);
        double average = cores(addDelta(cpu, start.cpu, current.cpu), window);
        long count = addDelta(collections, start.collections, current.collections);
        long time = addDelta(gcMillis, start.gcMillis, current.gcMillis);
        peakHeap = Math.max(peakHeap, current.heap);
        var nonHeap = ManagementFactory.getMemoryMXBean().getNonHeapMemoryUsage();
        return String.format(Locale.ROOT,
                "§6JVM resources §7(%d logical processors)%n"
                + "§7Process CPU (avg / latest / peak): §f%s / %s / %s §7(%s cores avg)%n"
                + "§7Heap (used / peak / committed / max): §f%s / %s / %s / %s%n"
                + "§7Heap change: §f%+.1f MiB  §7Non-heap: §f%s  §7Direct buffers: §f%s%n"
                + "§7GC: §f%s collections, %s ms §7(%s of window)%n",
                processors, percent(average), percent(recent), percent(peak),
                average < 0 ? "n/a" : String.format(Locale.ROOT, "%.2f", average),
                memory(current.heap), memory(peakHeap), memory(JVM.totalMemory()), memory(JVM.maxMemory()),
                (heapChange + current.heap - start.heap) / MIB, memory(nonHeap.getUsed()), memory(DIRECT == null ? -1 : DIRECT.getMemoryUsed()),
                count < 0 ? "n/a" : count, time < 0 ? "n/a" : time,
                time < 0 || window <= 0 ? "n/a" : String.format(Locale.ROOT, "%.2f%%", time * 1e8 / window));
    }
}
