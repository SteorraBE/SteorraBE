package com.jaiden.steorra.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

public final class TimingsProfiler {
    private static final int MAX_TICK_HISTORY = 1200;
    private static final String PATH_SEPARATOR = " > ";

    private static final AtomicBoolean ENABLED = new AtomicBoolean(true);
    private static final TimingsResources RESOURCES = new TimingsResources();
    private static final AtomicLong GENERATION = new AtomicLong();

    private static final Map<String, Section> SECTIONS = new ConcurrentHashMap<>();
    private static final ThreadLocal<Deque<Frame>> STACK = ThreadLocal.withInitial(ArrayDeque::new);

    private static final Object TICK_LOCK = new Object();
    private static final long[] TICK_HISTORY = new long[MAX_TICK_HISTORY];
    private static int tickHistoryIndex;
    private static int tickHistorySize;
    private static long tickSamples;

    private static final Map<String, AtomicLong> FAILED_TRANSFERS = new ConcurrentHashMap<>();

    public static void transferFailed(String name) {
        if (isEnabled()) FAILED_TRANSFERS.computeIfAbsent(name, ignored -> new AtomicLong()).incrementAndGet();
    }

    private static void appendWorlds(StringBuilder out) {
        var server = Server.getInstance();
        if (server == null || server.getWorldManager() == null) return;
        out.append("\nWorld activity\n");
        for (var world : server.getWorldManager().worlds()) {
            var failed = FAILED_TRANSFERS.get(world.name());
            int writes = world.provider() instanceof com.jaiden.steorra.core.world.DiskWorldProvider disk
                    ? disk.pendingSaves() : 0;
            out.append("World ").append(world.name()).append(" loaded=").append(world.loadedChunkCount())
                    .append(" retained=").append(world.retainedChunkCount()).append(" pendingSaves=").append(writes)
                    .append(" failedTransfers=").append(failed == null ? 0 : failed.get()).append('\n');
        }
        var chunks = server.getChunkPreparation();
        if (chunks != null) out.append("Chunk tasks queued=").append(chunks.queued()).append(" active=")
                .append(chunks.active()).append(" ").append(server.worldQueueStatus()).append('\n');
        long heap = 0;
        boolean available = false;
        for (var pool : java.lang.management.ManagementFactory.getMemoryPoolMXBeans()) {
            if (pool.getType() != java.lang.management.MemoryType.HEAP) continue;
            var usage = pool.getCollectionUsage();
            if (usage == null) continue;
            available = true;
            heap += usage.getUsed();
        }
        if (available) out.append("Post-GC heap (last collection per pool) ").append(heap >> 20).append(" MiB\n");
    }

    private TimingsProfiler() {
    }

    public static void setEnabled(boolean enabled) {
        synchronized (TICK_LOCK) {
            if (ENABLED.getAndSet(enabled) == enabled) return;
            if (enabled) RESOURCES.resume(TimingsResources.Sample.read());
            else {
                GENERATION.incrementAndGet();
                RESOURCES.pause(TimingsResources.Sample.read());
            }
        }
    }

    public static boolean isEnabled() {
        return ENABLED.get();
    }

    public static void startSampling() {
        synchronized (TICK_LOCK) {
            ENABLED.set(true);
            reset();
        }
    }

    public static void reset() {
        GENERATION.incrementAndGet();
        SECTIONS.clear();
        FAILED_TRANSFERS.clear();
        STACK.remove();
        synchronized (TICK_LOCK) {
            tickHistoryIndex = 0;
            tickHistorySize = 0;
            tickSamples = 0;
            RESOURCES.reset(TimingsResources.Sample.read(), ENABLED.get());
        }
    }

    public static void startSection(String name) {
        String sectionName = normalizeName(name);
        Deque<Frame> stack = STACK.get();
        long generation = GENERATION.get();
        boolean active = ENABLED.get();
        Frame parent = stack.peek();
        if (parent != null && (parent.generation != generation || (active && !parent.active))) {
            parent = null;
        }
        String path = parent == null ? sectionName : parent.path + PATH_SEPARATOR + sectionName;
        stack.push(new Frame(sectionName, path, active ? System.nanoTime() : 0L, generation, active));
    }

    public static void endSection(String name) {
        Deque<Frame> stack = STACK.get();
        Frame frame = stack.poll();
        if (frame == null) {
            return;
        }
        if (stack.isEmpty()) {
            STACK.remove();
        }

        if (!frame.name.equals(normalizeName(name))) {
            return;
        }
        if (!frame.active || !ENABLED.get() || frame.generation != GENERATION.get()) {
            return;
        }

        long durationNs = Math.max(0L, System.nanoTime() - frame.startNs);
        SECTIONS.computeIfAbsent(frame.path, ignored -> new Section()).record(durationNs);
    }

    public static void time(String name, Runnable action) {
        startSection(name);
        try {
            action.run();
        } finally {
            endSection(name);
        }
    }

    public static <E extends Exception> void timeThrowing(String name, ThrowingRunnable<E> action) throws E {
        startSection(name);
        try {
            action.run();
        } finally {
            endSection(name);
        }
    }

    @FunctionalInterface
    public interface ThrowingRunnable<E extends Exception> {
        void run() throws E;
    }

    public static void recordTick(long durationNs) {
        if (!ENABLED.get()) {
            return;
        }
        synchronized (TICK_LOCK) {
            if (!ENABLED.get()) return;
            if (RESOURCES.due(System.nanoTime())) RESOURCES.sample(TimingsResources.Sample.read());
            TICK_HISTORY[tickHistoryIndex] = Math.max(0L, durationNs);
            tickHistoryIndex = (tickHistoryIndex + 1) % MAX_TICK_HISTORY;
            if (tickHistorySize < MAX_TICK_HISTORY) {
                tickHistorySize++;
            }
            tickSamples++;
        }
    }

    public static long getTickSamples() {
        synchronized (TICK_LOCK) {
            return tickSamples;
        }
    }

    public static void printSummary() {
        if (!SECTIONS.isEmpty()) {
            System.out.println(buildReport());
        }
    }

    public static String buildOverview() {
        TickStats stats;
        String resources;
        String duration;
        synchronized (TICK_LOCK) {
            stats = computeTickStats();
            if (stats == null) return "§eNo ticks recorded. §7Run §f/timings on §7and play for a minute.";
            var sample = TimingsResources.Sample.read();
            resources = RESOURCES.summary(sample);
            duration = formatDurationNanos(RESOURCES.duration(sample.time()));
        }
        String status = stats.size < 100 ? "§eShort sample" : stats.avgMs > 50 ? "§cServer falling behind"
                : stats.slow > 0 ? "§eSlow ticks detected" : "§aKeeping up";
        var out = new StringBuilder("§bSteorra timings  §7|  ").append(status);
        out.append(String.format(Locale.ROOT,
                "%n§7Last %d ticks  §f%.1f ms average §7(target 50 ms or less)%n"
                + "§7Estimated speed  §f%.1f / 20 TPS  §7|  §f%d §7slow ticks  |  Worst §f%.1f ms%n",
                stats.size, stats.avgMs, stats.tps, stats.slow, stats.maxMs));
        out.append("§7Recording ").append(duration).append("  |  ").append(resources);
        var sections = snapshotSections();
        var root = sections.get("Tick");
        if (root != null && root.totalNs > 0) {
            String prefix = "Tick" + PATH_SEPARATOR;
            sections.entrySet().stream().filter(e -> e.getKey().startsWith(prefix)
                    && e.getKey().indexOf(PATH_SEPARATOR, prefix.length()) < 0)
                    .min(descendingByTotal()).ifPresent(e -> out.append(String.format(Locale.ROOT,
                            "%n§7Largest share of recorded tick time  §f%s (%.1f%%)",
                            e.getKey().substring(prefix.length()), 100.0 * e.getValue().totalNs / root.totalNs)));
        }
        if (stats.size < 100) out.append("\n§7Record a minute of normal play before drawing conclusions.");
        else if (stats.slow > 0) out.append("\n§7Repeat the action that felt slow and compare a fresh recording.");
        return out.append("\n§b/timings paste §7for a shareable chart  |  §b/timings full §7for local details").toString();
    }

    public static String buildReport() {
        Map<String, SectionSnapshot> snapshot = snapshotSections();
        StringBuilder sb = new StringBuilder();
        String resources;
        TickStats stats;
        synchronized (TICK_LOCK) {
            var sample = TimingsResources.Sample.read();
            resources = RESOURCES.report(sample);
            sb.append("§6§l=== Steorra Timings Report ===§r\n");
            sb.append(String.format(Locale.ROOT, "§7Sampling window: §f%s §7(%d tick samples, profiler %s)%n",
                    formatDurationNanos(RESOURCES.duration(sample.time())), tickSamples,
                    ENABLED.get() ? "§arunning§r" : "§cpaused§r"));
            stats = computeTickStats();
        }
        if (stats != null) {
            sb.append(String.format(Locale.ROOT,
                    "§7TPS: §f%.2f  §7MSPT (avg/min/max): §f%.2f / %.2f / %.2f ms%n",
                    stats.tps, stats.avgMs, stats.minMs, stats.maxMs));
            sb.append(String.format(Locale.ROOT,
                    "§7Last %d ticks: §fp95 %.2f ms / p99 %.2f ms §7| Over 50 ms: §f%d%n",
                    stats.size, stats.p95, stats.p99, stats.slow));
            sb.append("Tick peaks (ms):");
            for (long peak : stats.peaks) sb.append(' ').append(Math.round(peak / 10_000.0) / 100.0);
            sb.append('\n');
        } else {
            sb.append("§7No tick samples recorded yet.\n");
        }

        sb.append(resources);
        appendWorlds(sb);
        if (snapshot.isEmpty()) {
            sb.append("§7No section data recorded yet. Run §f/timings on§7 and let the server tick for a while.\n");
            return sb.toString();
        }

        SectionSnapshot tickRoot = snapshot.get("Tick");
        double tickTotalMs = tickRoot != null ? nanosToMillis(tickRoot.totalNs)
                : (stats != null ? stats.totalMs : 0.0);

        List<Map.Entry<String, SectionSnapshot>> tickRows = new ArrayList<>();
        Map<String, List<Map.Entry<String, SectionSnapshot>>> otherByRoot = new LinkedHashMap<>();

        for (Map.Entry<String, SectionSnapshot> entry : snapshot.entrySet()) {
            String root = rootOf(entry.getKey());
            if (root.equals("Tick")) {
                tickRows.add(entry);
            } else {
                otherByRoot.computeIfAbsent(root, ignored -> new ArrayList<>()).add(entry);
            }
        }

        tickRows.sort(descendingByTotal());

        sb.append(String.format(Locale.ROOT, "%n§eTick breakdown §7(main tick thread)%n"));
        appendHeader(sb, "% Tick");
        appendRows(sb, tickRows, tickTotalMs);

        if (!otherByRoot.isEmpty()) {
            sb.append(String.format(Locale.ROOT,
                    "%n§eOff-tick activity §7(network I/O, commands, plugin lifecycle, async tasks)%n"));

            List<String> roots = new ArrayList<>(otherByRoot.keySet());
            roots.sort(Comparator.comparingDouble((String root) ->
                    groupTotalMillis(root, otherByRoot.get(root), snapshot)).reversed());

            for (String root : roots) {
                List<Map.Entry<String, SectionSnapshot>> rows = otherByRoot.get(root);
                rows.sort(descendingByTotal());
                double groupTotalMs = groupTotalMillis(root, rows, snapshot);

                sb.append(String.format(Locale.ROOT, "%n§f%s §7(total %.2f ms)%n", root, groupTotalMs));
                appendHeader(sb, "% Group");

                List<Map.Entry<String, SectionSnapshot>> relabeled = new ArrayList<>(rows.size());
                for (Map.Entry<String, SectionSnapshot> entry : rows) {
                    String path = entry.getKey();
                    String label = path.equals(root) ? "(total)" : path.substring(root.length() + PATH_SEPARATOR.length());
                    relabeled.add(Map.entry(label, entry.getValue()));
                }
                appendRows(sb, relabeled, groupTotalMs);
            }
        }

        sb.append("\n§7Tip: run §f/timings paste§7 to upload this report and get a shareable link.");
        return sb.toString();
    }

    private static Map<String, SectionSnapshot> snapshotSections() {
        Map<String, SectionSnapshot> snapshot = new LinkedHashMap<>();
        for (Map.Entry<String, Section> entry : SECTIONS.entrySet()) {
            Section section = entry.getValue();
            long count = section.count.get();
            if (count == 0) {
                continue;
            }
            snapshot.put(entry.getKey(), new SectionSnapshot(
                    section.totalNs.get(),
                    count,
                    section.minNs.get(),
                    section.maxNs.get()
            ));
        }
        return snapshot;
    }

    private static Comparator<Map.Entry<String, SectionSnapshot>> descendingByTotal() {
        return Comparator.comparingLong((Map.Entry<String, SectionSnapshot> entry) -> entry.getValue().totalNs)
                .reversed();
    }

    private static String normalizeName(String name) {
        return name == null || name.isBlank() ? "(anonymous)" : name;
    }

    private static String rootOf(String path) {
        int separator = path.indexOf(PATH_SEPARATOR);
        return separator == -1 ? path : path.substring(0, separator);
    }

    private static double groupTotalMillis(String root,
                                           List<Map.Entry<String, SectionSnapshot>> rows,
                                           Map<String, SectionSnapshot> snapshot) {
        SectionSnapshot explicitRoot = snapshot.get(root);
        if (explicitRoot != null) {
            return nanosToMillis(explicitRoot.totalNs);
        }

        long totalNs = 0L;
        String prefix = root + PATH_SEPARATOR;
        for (Map.Entry<String, SectionSnapshot> entry : rows) {
            String remainder = entry.getKey().substring(prefix.length());
            if (!remainder.contains(PATH_SEPARATOR)) {
                totalNs += entry.getValue().totalNs;
            }
        }
        return nanosToMillis(totalNs);
    }

    private static void appendHeader(StringBuilder sb, String percentageLabel) {
        sb.append(String.format(Locale.ROOT, "%-40s %8s %10s %9s %9s %9s %7s%n",
                "Section", "Calls", "Total ms", "Avg ms", "Min ms", "Max ms", percentageLabel));
        sb.append("-".repeat(104)).append('\n');
    }

    private static void appendRows(StringBuilder sb,
                                   List<Map.Entry<String, SectionSnapshot>> rows,
                                   double totalMs) {
        for (Map.Entry<String, SectionSnapshot> entry : rows) {
            SectionSnapshot section = entry.getValue();
            double entryTotalMs = nanosToMillis(section.totalNs);
            double avgMs = entryTotalMs / section.count;
            double minMs = nanosToMillis(section.minNs);
            double maxMs = nanosToMillis(section.maxNs);
            double pct = totalMs > 0.0 ? (entryTotalMs / totalMs) * 100.0 : 0.0;

            sb.append(String.format(Locale.ROOT, "%-40s %8d %10.2f %9.3f %9.3f %9.3f %6.1f%%%n",
                    entry.getKey(), section.count, entryTotalMs, avgMs, minMs, maxMs, pct));
        }
    }

    public static String buildPlainReport() {
        return buildReport().replaceAll("§[0-9a-fk-or]", "");
    }

    private static TickStats computeTickStats() {
        long[] snapshot;
        int size;
        synchronized (TICK_LOCK) {
            if (tickHistorySize == 0) {
                return null;
            }
            size = tickHistorySize;
            snapshot = new long[size];
            for (int i = 0; i < size; i++) {
                int index = (tickHistoryIndex - size + i + MAX_TICK_HISTORY) % MAX_TICK_HISTORY;
                snapshot[i] = TICK_HISTORY[index];
            }
        }

        long total = 0L;
        long min = Long.MAX_VALUE;
        long max = Long.MIN_VALUE;
        int slow = 0;
        for (long value : snapshot) {
            if (value > 50_000_000L) slow++;
            total += value;
            min = Math.min(min, value);
            max = Math.max(max, value);
        }

        double avgMs = nanosToMillis(total) / size;
        double tps = Math.min(20.0, 1000.0 / Math.max(avgMs, 1.0e-6));
        long[] peaks = new long[Math.min(60, size)];
        for (int i = 0; i < size; i++) {
            int bucket = i * peaks.length / size;
            peaks[bucket] = Math.max(peaks[bucket], snapshot[i]);
        }
        Arrays.sort(snapshot);
        return new TickStats(avgMs, nanosToMillis(min), nanosToMillis(max), tps, nanosToMillis(total), size,
                nanosToMillis(snapshot[Math.ceilDiv(size * 95, 100) - 1]),
                nanosToMillis(snapshot[Math.ceilDiv(size * 99, 100) - 1]), slow, peaks);
    }

    private static double nanosToMillis(long nanos) {
        return nanos / 1_000_000.0;
    }

    private static String formatDurationNanos(long nanos) {
        long totalSeconds = Math.max(0L, nanos / 1_000_000_000L);
        long h = totalSeconds / 3600;
        long m = (totalSeconds % 3600) / 60;
        long s = totalSeconds % 60;
        if (h > 0) {
            return String.format(Locale.ROOT, "%dh %dm %ds", h, m, s);
        }
        if (m > 0) {
            return String.format(Locale.ROOT, "%dm %ds", m, s);
        }
        return String.format(Locale.ROOT, "%ds", s);
    }

    private record Frame(String name, String path, long startNs, long generation, boolean active) {
    }

    private static final class Section {
        private final AtomicLong totalNs = new AtomicLong();
        private final AtomicLong count = new AtomicLong();
        private final AtomicLong minNs = new AtomicLong(Long.MAX_VALUE);
        private final AtomicLong maxNs = new AtomicLong(Long.MIN_VALUE);

        private void record(long durationNs) {
            totalNs.addAndGet(durationNs);
            count.incrementAndGet();
            minNs.accumulateAndGet(durationNs, Math::min);
            maxNs.accumulateAndGet(durationNs, Math::max);
        }
    }

    private record SectionSnapshot(long totalNs, long count, long minNs, long maxNs) {
    }

    private record TickStats(double avgMs, double minMs, double maxMs, double tps, double totalMs,
                             int size, double p95, double p99, int slow, long[] peaks) {
    }
}
