package com.jaiden.steorra.core.player;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.zip.CRC32;

public final class PlayerDataStore implements AutoCloseable {
    private static final int MAGIC = 0x53545044;
    public static final int VERSION = 14;
    private static final int MAX_FILE_BYTES = 2 * 1024 * 1024;

    private final Path directory;
    private final ExecutorService writer;
    private final Object submissionLock = new Object();
    private final ConcurrentMap<UUID, CompletableFuture<Void>> pendingWrites = new ConcurrentHashMap<>();
    private final ConcurrentMap<UUID, byte[]> failedWrites = new ConcurrentHashMap<>();
    private volatile boolean closed;

    public PlayerDataStore(Path directory) {
        this.directory = Objects.requireNonNull(directory, "directory").toAbsolutePath().normalize();
        try {
            Files.createDirectories(this.directory);
        } catch (IOException exception) {
            throw new IllegalStateException("Failed to create player data directory " + this.directory, exception);
        }
        writer = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "Steorra-Player-Writer");
            thread.setDaemon(true);
            return thread;
        });
    }

    public Optional<PlayerData> load(UUID uniqueId) {
        ensureOpen();
        Objects.requireNonNull(uniqueId, "uniqueId");
        awaitPending(uniqueId);
        if (failedWrites.containsKey(uniqueId)) {
            CompletableFuture<Void> retry;
            synchronized (submissionLock) {
                ensureOpen();
                retry = CompletableFuture.runAsync(() -> retryFailed(uniqueId), writer);
            }
            await(retry);
        }
        Path path = dataPath(uniqueId);
        if (!Files.isRegularFile(path)) return Optional.empty();
        try {
            if (Files.size(path) > MAX_FILE_BYTES) throw new IllegalStateException("Player data file exceeds size limit");
            byte[] file = Files.readAllBytes(path);
            PlayerData data = decode(file);
            if (!data.uniqueId().equals(uniqueId)) {
                throw new IllegalStateException("Player data identity does not match filename");
            }
            return Optional.of(data);
        } catch (IOException exception) {
            throw new IllegalStateException("Failed to read player data for " + uniqueId, exception);
        }
    }

    public void save(PlayerData data) {
        ensureOpen();
        Objects.requireNonNull(data, "data");
        byte[] encoded = encode(data);
        CompletableFuture<Void> future;
        synchronized (submissionLock) {
            ensureOpen();
            future = CompletableFuture.runAsync(() -> {
                try {
                    write(data.uniqueId(), encoded);
                    failedWrites.remove(data.uniqueId());
                } catch (RuntimeException failure) {
                    failedWrites.put(data.uniqueId(), encoded);
                    throw failure;
                }
            }, writer);
            pendingWrites.put(data.uniqueId(), future);
        }
        future.whenComplete((ignored, failure) -> {
            pendingWrites.remove(data.uniqueId(), future);
            if (failure != null) unwrap(failure).printStackTrace(System.err);
        });
    }

    public void flush() {
        ensureOpen();
        CompletableFuture<Void> barrier;
        synchronized (submissionLock) {
            barrier = CompletableFuture.runAsync(this::retryAll, writer);
        }
        await(barrier);
    }

    @Override
    public void close() {
        if (closed) return;
        RuntimeException flushFailure = null;
        try {
            flush();
        } catch (RuntimeException exception) {
            flushFailure = exception;
        }
        closed = true;
        writer.shutdown();
        try {
            if (!writer.awaitTermination(10, TimeUnit.SECONDS)) {
                writer.shutdownNow();
                if (!writer.awaitTermination(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Player data writer did not stop");
                }
            }
        } catch (InterruptedException exception) {
            writer.shutdownNow();
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while stopping player data writer", exception);
        }
        if (flushFailure != null) throw flushFailure;
    }

    Path dataPath(UUID uniqueId) {
        return directory.resolve(uniqueId + ".dat");
    }

    public static void prepare(Path directory, boolean recover, boolean migrate) {
        if (!recover && !migrate) return;
        try (var store = new PlayerDataStore(directory)) {
            if (recover) {
                try (var files = Files.list(directory)) {
                    var candidates = files.filter(p -> p.getFileName().toString().matches("[0-9a-f-]{36}[.]dat[.][0-9a-f-]{36}[.]tmp"))
                            .sorted(java.util.Comparator.comparingLong((Path p) -> p.toFile().lastModified()).reversed()).toList();
                    for (var temp : candidates) {
                        if (!Files.isRegularFile(temp, java.nio.file.LinkOption.NOFOLLOW_LINKS)
                                || Files.size(temp) > MAX_FILE_BYTES) continue;
                        PlayerData data;
                        try { data = decode(Files.readAllBytes(temp)); }
                        catch (RuntimeException invalid) { continue; }
                        Path path = store.dataPath(data.uniqueId());
                        if (!temp.getFileName().toString().startsWith(path.getFileName() + ".") || !Files.notExists(path)) continue;
                        Files.move(temp, path);
                        System.out.println("[Recovery] Recovered " + path.getFileName());
                    }
                }
            }
            if (migrate) {
                int count = 0;
                try (var files = Files.newDirectoryStream(directory, "*.dat")) {
                    for (var file : files) {
                        String name = file.getFileName().toString();
                        if (!name.matches("[0-9a-f-]{36}[.]dat") || !Files.isRegularFile(file, java.nio.file.LinkOption.NOFOLLOW_LINKS)) continue;
                        try {
                            UUID id = UUID.fromString(name.substring(0, 36));
                            PlayerData data = store.load(id).orElseThrow();
                            try (var in = new DataInputStream(Files.newInputStream(file))) {
                                in.readInt();
                                if (in.readInt() == VERSION) continue;
                            }
                            store.write(id, encode(data));
                            count++;
                        } catch (RuntimeException failure) {
                            System.err.println("[Migration] Preserved " + name + " " + failure);
                        }
                    }
                }
                System.out.println("[Migration] Migrated " + count + " player files to v" + VERSION);
            }
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private void backupBeforeMigration(Path source) throws IOException {
        if (Files.notExists(source)) return;
        int version;
        try (var in = new DataInputStream(Files.newInputStream(source))) {
            if (in.readInt() != MAGIC) throw new IOException("Invalid player data header");
            version = in.readInt();
            if (version == VERSION) return;
            if (version < 1 || version > VERSION) throw new IOException("Unexpected player data version");
        }
        Path backups = Files.createDirectories(directory.resolve(version == 13 ? "before-inventory-receipts" : version == 12 ? "before-timed-effects" : version == 11 ? "before-ender-chest" : "before-shared-inventory"));
        Path backup = backups.resolve(source.getFileName());
        if (Files.exists(backup)) {
            if (Files.mismatch(source, backup) == -1) return;
            backup = backups.resolve(source.getFileName() + "." + UUID.randomUUID());
        }
        Files.copy(source, backup);
    }

    void commit(PlayerData data) {
        byte[] encoded = encode(data);
        if (encoded.length > MAX_FILE_BYTES) throw new IllegalStateException("Player data exceeds size limit");
        CompletableFuture<Void> result;
        synchronized (submissionLock) {
            ensureOpen();
            result = CompletableFuture.runAsync(() -> {
                write(data.uniqueId(), encoded, true);
                failedWrites.remove(data.uniqueId());
            }, writer);
            pendingWrites.put(data.uniqueId(), result);
        }
        try { await(result); }
        finally { pendingWrites.remove(data.uniqueId(), result); }
    }

    private void write(UUID uniqueId, byte[] encoded) {
        write(uniqueId, encoded, false);
    }

    private void write(UUID uniqueId, byte[] encoded, boolean atomic) {
        Path destination = dataPath(uniqueId);
        Path temporary = destination.resolveSibling(destination.getFileName() + "." + UUID.randomUUID() + (atomic ? ".txn" : ".tmp"));
        try {
            if (atomic) {
                Files.write(temporary, encoded, java.nio.file.StandardOpenOption.CREATE_NEW,
                        java.nio.file.StandardOpenOption.WRITE, java.nio.file.StandardOpenOption.SYNC);
            } else Files.write(temporary, encoded);
            backupBeforeMigration(destination);
            try {
                Files.move(temporary, destination,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                if (atomic) throw exception;
                Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException exception) {
            throw new CompletionException(new IllegalStateException("Failed to write player data for " + uniqueId, exception));
        } finally {
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException ignored) {
            }
        }
    }

    private static byte[] encode(PlayerData data) {
        try {
            ByteArrayOutputStream payloadBytes = new ByteArrayOutputStream();
            try (DataOutputStream payload = new DataOutputStream(payloadBytes)) {
                payload.writeLong(data.uniqueId().getMostSignificantBits());
                payload.writeLong(data.uniqueId().getLeastSignificantBits());
                payload.writeUTF(data.username());
                payload.writeUTF(data.xuid());
                payload.writeLong(data.worldId().getMostSignificantBits());
                payload.writeLong(data.worldId().getLeastSignificantBits());
                payload.writeUTF(data.worldName());
                payload.writeFloat(data.x());
                payload.writeFloat(data.y());
                payload.writeFloat(data.z());
                payload.writeFloat(data.pitch());
                payload.writeFloat(data.yaw());
                payload.writeFloat(data.headYaw());
                payload.writeBoolean(data.onGround());
                payload.writeInt(data.gameMode());
                payload.writeLong(data.savedAtMillis());
                payload.writeByte(data.inventory().selectedSlot());
                for (var stack : data.inventory().contents().slots()) BuildingStackCodec.write(payload, stack);
                BuildingStackCodec.write(payload, data.inventory().contents().cursor());
                payload.writeByte(data.health());
                payload.writeByte(data.hunger().food());
                payload.writeFloat(data.hunger().saturation());
                payload.writeFloat(data.hunger().exhaustion());
                for (var slots : java.util.List.of(data.survivalSlots().armor(), data.survivalSlots().handGrid(),
                        data.survivalSlots().tableGrid())) {
                    for (var stack : slots) BuildingStackCodec.write(payload, stack);
                }
                payload.writeLong(data.experience().points());
                for (var stack : data.enderChest()) BuildingStackCodec.write(payload, stack);
                payload.writeByte(data.effects().size());
                for (var entry : data.effects().entrySet()) {
                    payload.writeUTF(entry.getKey());
                    payload.writeInt(entry.getValue());
                }
                payload.writeBoolean(data.inventoryReceipt() != null);
                if (data.inventoryReceipt() != null) {
                    payload.writeLong(data.inventoryReceipt().getMostSignificantBits());
                    payload.writeLong(data.inventoryReceipt().getLeastSignificantBits());
                }
            }
            byte[] payload = payloadBytes.toByteArray();
            CRC32 checksum = new CRC32();
            checksum.update(payload);
            ByteArrayOutputStream fileBytes = new ByteArrayOutputStream(payload.length + 16);
            try (DataOutputStream output = new DataOutputStream(fileBytes)) {
                output.writeInt(MAGIC);
                output.writeInt(VERSION);
                output.writeInt(payload.length);
                output.writeInt((int) checksum.getValue());
                output.write(payload);
            }
            return fileBytes.toByteArray();
        } catch (IOException exception) {
            throw new IllegalStateException("Failed to encode player data", exception);
        }
    }

    private static PlayerData decode(byte[] file) {
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(file))) {
            if (input.readInt() != MAGIC) throw new IllegalStateException("Invalid player data magic");
            int version = input.readInt();
            if (version < 1 || version > VERSION) {
                throw new IllegalStateException("Unsupported player data version " + version);
            }
            int payloadLength = input.readInt();
            int expectedChecksum = input.readInt();
            if (payloadLength <= 0 || payloadLength != input.available()) {
                throw new IllegalStateException("Player data length does not match its header");
            }
            byte[] payload = input.readNBytes(payloadLength);
            CRC32 checksum = new CRC32();
            checksum.update(payload);
            if ((int) checksum.getValue() != expectedChecksum) {
                throw new IllegalStateException("Player data checksum mismatch");
            }
            try (DataInputStream data = new DataInputStream(new ByteArrayInputStream(payload))) {
                UUID uniqueId = new UUID(data.readLong(), data.readLong());
                String username = data.readUTF();
                String xuid = data.readUTF();
                UUID worldId = new UUID(data.readLong(), data.readLong());
                String worldName = data.readUTF();
                float x = data.readFloat();
                float y = data.readFloat();
                float z = data.readFloat();
                float pitch = data.readFloat();
                float yaw = data.readFloat();
                float headYaw = data.readFloat();
                boolean onGround = data.readBoolean();
                int gameMode = data.readInt();
                long savedAt = data.readLong();
                int selection = version >= 2 ? data.readUnsignedByte() : 0;
                BuildingHotbar hotbar = BuildingHotbar.starter();
                if (version >= 2 && version <= 10) {
                    var counts = new java.util.ArrayList<Integer>(BuildingHotbar.SIZE);
                    for (int slot = 0; slot < BuildingHotbar.SIZE; slot++) counts.add(data.readUnsignedByte());
                    hotbar = new BuildingHotbar(selection, counts);
                }
                var creative = version >= 3 && version <= 10 ? readInventorySlots(data, version) : null;
                BuildingInventory contents;
                if (version >= 4) {
                    var slots = readInventorySlots(data, version);
                    var cursor = BuildingStackCodec.read(data, version >= 7, version >= 10);
                    contents = new BuildingInventory(gameMode == 1 && creative != null ? creative : slots, cursor);
                } else if (gameMode == 1 && creative != null) {
                    contents = new BuildingInventory(creative, BuildingInventory.Stack.EMPTY);
                } else {
                    contents = BuildingInventory.survivalFromHotbar(hotbar);
                }
                int health = version >= 5 ? data.readUnsignedByte() : SteorraPlayer.MAX_HEALTH;
                PlayerHunger hunger = version >= 6
                        ? new PlayerHunger(data.readUnsignedByte(), data.readFloat(), data.readFloat())
                        : PlayerHunger.FULL;
                if (version < 6 && (gameMode != 1 || creative == null)) contents = contents.withStarterFood();
                SurvivalSlots survivalSlots = version >= 8
                        ? new SurvivalSlots(readStacks(data, 4, version >= 10),
                                readStacks(data, 4, version >= 10), readStacks(data, 9, version >= 10))
                        : SurvivalSlots.EMPTY;
                PlayerExperience experience = version >= 9
                        ? new PlayerExperience(data.readLong()) : PlayerExperience.EMPTY;
                var enderChest = version >= 12 ? readStacks(data, PlayerData.ENDER_SIZE, true) : PlayerData.EMPTY_ENDER_CHEST;
                var effects = new java.util.HashMap<String, Integer>();
                int count = version >= 13 ? data.readUnsignedByte() : 0;
                if (count > 64) throw new IOException("Too many timed effects");
                for (int i = 0; i < count; i++) {
                    if (effects.put(data.readUTF(), data.readInt()) != null) throw new IOException("Duplicate timed effect");
                }
                UUID receipt = version >= 14 && data.readBoolean() ? new UUID(data.readLong(), data.readLong()) : null;
                if (data.available() != 0) throw new IllegalStateException("Trailing data in player record");
                return new PlayerData(uniqueId, username, xuid, worldId, worldName, x, y, z, pitch, yaw,
                        headYaw, onGround, gameMode, savedAt, new PlayerInventory(selection, contents, survivalSlots),
                        health, hunger, experience, enderChest, effects, receipt);
            }
        } catch (EOFException exception) {
            throw new IllegalStateException("Truncated player data", exception);
        } catch (IOException exception) {
            throw new IllegalStateException("Failed to decode player data", exception);
        }
    }

    private static java.util.List<BuildingInventory.Stack> readInventorySlots(DataInputStream input, int version)
            throws IOException {
        var slots = new java.util.ArrayList<BuildingInventory.Stack>(BuildingInventory.SIZE);
        for (int slot = 0; slot < BuildingInventory.SIZE; slot++) {
            slots.add(BuildingStackCodec.read(input, version >= 7, version >= 10));
        }
        return slots;
    }

    private static java.util.List<BuildingInventory.Stack> readStacks(DataInputStream input, int count,
                                                                      boolean hasMetadata) throws IOException {
        var stacks = new java.util.ArrayList<BuildingInventory.Stack>(count);
        for (int i = 0; i < count; i++) stacks.add(BuildingStackCodec.read(input, true, hasMetadata));
        return stacks;
    }

    private void awaitPending(UUID uniqueId) {
        CompletableFuture<Void> future = pendingWrites.get(uniqueId);
        if (future != null) await(future);
    }

    private static void await(CompletableFuture<Void> future) {
        try {
            future.join();
        } catch (CompletionException exception) {
            Throwable cause = unwrap(exception);
            if (cause instanceof RuntimeException runtimeException) throw runtimeException;
            throw new IllegalStateException("Asynchronous player data write failed", cause);
        }
    }

    private void retryFailed(UUID id) {
        byte[] encoded = failedWrites.get(id);
        if (encoded == null) return;
        write(id, encoded);
        failedWrites.remove(id, encoded);
    }

    private void retryAll() {
        RuntimeException failure = null;
        for (UUID id : failedWrites.keySet()) {
            try {
                retryFailed(id);
            } catch (RuntimeException exception) {
                if (failure == null) failure = exception;
                else failure.addSuppressed(exception);
            }
        }
        if (failure != null) throw failure;
    }

    private void ensureOpen() {
        if (closed) throw new IllegalStateException("Player data store is closed");
    }

    private static Throwable unwrap(Throwable failure) {
        Throwable current = failure;
        while (current instanceof CompletionException && current.getCause() != null) current = current.getCause();
        return current;
    }
}
