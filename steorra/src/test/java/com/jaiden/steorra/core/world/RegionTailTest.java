package com.jaiden.steorra.core.world;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RegionTailTest {
    @TempDir Path directory;

    private void write(int x, byte value) throws IOException {
        new RegionFileStore(directory).writeBatch(RegionFileStore.Region.of(x, 0),
                List.of(new RegionFileStore.ChunkWrite(x, 0, new byte[]{value})));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 12, 4096, 16384})
    void zeroTailRetainsEarlierRecordsAndAllowsNewWrites(int length) throws IOException {
        write(0, (byte) 1);
        write(1, (byte) 2);
        Files.write(directory.resolve("r.0.0.str"), new byte[length], StandardOpenOption.APPEND);
        assertArrayEquals(new byte[]{1}, new RegionFileStore(directory).read(0, 0));
        write(2, (byte) 3);
        var reopened = new RegionFileStore(directory);
        for (int i = 0; i < 3; i++) assertArrayEquals(new byte[]{(byte) (i + 1)}, reopened.read(i, 0));
    }

    @Test
    void backupRestoresRegionAndPlayerBytes() throws IOException {
        var worlds = Files.createDirectories(directory.resolve("worlds"));
        var players = Files.createDirectories(directory.resolve("playerdata"));
        new RegionFileStore(worlds).writeBatch(RegionFileStore.Region.of(0, 0),
                List.of(new RegionFileStore.ChunkWrite(0, 0, new byte[]{42})));
        Files.write(players.resolve("player.dat"), new byte[]{5, 6});
        Path restored = Files.createDirectory(directory.resolve("restored"));
        try (var backup = new ServerBackup(directory, 2, 0);
             var archive = new java.util.zip.ZipFile(backup.archive().toFile())) {
            for (String entry : List.of("worlds/r.0.0.str", "playerdata/player.dat")) {
                try (var input = archive.getInputStream(archive.getEntry(entry))) {
                    Files.copy(input, restored.resolve(Path.of(entry).getFileName()));
                }
            }
        }
        assertArrayEquals(new byte[]{42}, new RegionFileStore(restored).read(0, 0));
        assertArrayEquals(new byte[]{5, 6}, Files.readAllBytes(restored.resolve("player.dat")));
    }

    @Test
    void nonzeroDataBeyondBadHeaderIsNeverDiscarded() throws IOException {
        write(0, (byte) 1);
        var path = directory.resolve("r.0.0.str");
        byte[] tail = new byte[9000];
        tail[8999] = 1;
        Files.write(path, tail, StandardOpenOption.APPEND);
        byte[] before = Files.readAllBytes(path);
        assertThrows(ChunkStorageException.class, () -> write(2, (byte) 3));
        assertArrayEquals(before, Files.readAllBytes(path));
    }
}
