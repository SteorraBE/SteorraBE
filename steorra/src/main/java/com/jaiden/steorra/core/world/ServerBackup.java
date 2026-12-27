package com.jaiden.steorra.core.world;

import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.*;

public final class ServerBackup implements AutoCloseable {
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("uuuuMMdd-HHmmss-SSS").withZone(ZoneOffset.UTC);
    private final ExecutorService worker = Executors.newSingleThreadExecutor(Thread.ofPlatform().name("Steorra-Backup").factory());
    private final AtomicBoolean busy = new AtomicBoolean();
    private final Path root;
    private final int keep;
    private final long interval;
    private volatile long next;
    private volatile String status = "No backups this session";

    public ServerBackup(Path root, int keep, int minutes) {
        this.root = root;
        this.keep = keep;
        interval = TimeUnit.MINUTES.toNanos(minutes);
        next = System.nanoTime() + interval;
    }

    public boolean busy() { return busy.get(); }
    public String status() { return busy.get() ? "Backup running" : status; }
    public boolean due() { return interval > 0 && System.nanoTime() - next >= 0; }

    public boolean start(Runnable checkpoint) {
        if (!busy.compareAndSet(false, true)) return false;
        next = System.nanoTime() + interval;
        try {
            checkpoint.run();
            worker.execute(() -> {
                try {
                    status = "Backup saved " + archive();
                } catch (Exception e) {
                    status = "Backup failed " + e;
                } finally {
                    busy.set(false);
                    System.out.println("[Backup] " + status);
                }
            });
            return true;
        } catch (RuntimeException e) {
            status = "Backup checkpoint failed " + e;
            busy.set(false);
            System.err.println(status);
            return false;
        }
    }

    Path archive() throws IOException {
        Path dir = Files.createDirectories(root.resolve("backups"));
        Path file = dir.resolve("steorra-" + STAMP.format(Instant.now()) + ".zip");
        Path temp = Files.createTempFile(dir, ".partial-", ".tmp");
        try {
            try (var zip = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(temp)))) {
                zip.setLevel(Deflater.BEST_SPEED);
                for (String name : List.of("steorra.yml", "worlds", "playerdata", "data", "plugins")) {
                    Path base = root.resolve(name);
                    if (Files.notExists(base)) continue;
                    try (var files = Files.walk(base)) {
                        var paths = files.iterator();
                        while (paths.hasNext()) {
                            Path p = paths.next();
                            if (!Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS) || p.toString().endsWith(".tmp")) continue;
                            String entry = root.relativize(p).toString().replace('\\', '/');
                            zip.putNextEntry(new ZipEntry(entry));
                            if (entry.endsWith(".str")) {
                                synchronized (RegionFileStore.fileLock(p)) { Files.copy(p, zip); }
                            } else Files.copy(p, zip);
                            zip.closeEntry();
                        }
                    }
                }
            }
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temp);
        }
        try (var files = Files.list(dir)) {
            for (var expired : files.filter(p -> p.getFileName().toString().matches("steorra-\\d{8}-\\d{6}-\\d{3}\\.zip"))
                    .sorted(Comparator.reverseOrder()).skip(keep).toList()) Files.delete(expired);
        }
        return file;
    }

    @Override public void close() { worker.close(); }
}
