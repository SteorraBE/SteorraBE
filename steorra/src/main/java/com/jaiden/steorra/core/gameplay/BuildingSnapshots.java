package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.core.player.BuildingInventory;
import com.jaiden.steorra.core.player.BuildingStackCodec;
import com.jaiden.steorra.core.gameplay.BuildingStorage.Drop;
import com.jaiden.steorra.core.gameplay.BuildingStorage.PrimedTnt;
import com.jaiden.steorra.core.gameplay.BuildingStorage.SignText;
import com.jaiden.steorra.core.gameplay.BuildingStorage.SpawnerState;
import java.util.List;
import java.util.Map;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

record BuildingSnapshots(Path file, String worldName,
                         Map<BlockPosition, List<BuildingInventory.Stack>> chests,
                         Map<BlockPosition, SignText> signs,
                         Map<BlockPosition, List<BuildingInventory.Stack>> hoppers,
                         Map<BlockPosition, FurnaceState> furnaces,
                         Map<Long, Drop> drops, Map<Long, PrimedTnt> primedTnt,
                         Map<BlockPosition, SpawnerState> spawners, ScheduledBlockUpdates updates,
                         Map<Long, ExperienceOrb> orbs) {
    ByteArrayOutputStream encode(int dayTime) {
        var snapshot = new ByteArrayOutputStream();
        try (var output = new DataOutputStream(snapshot)) {
            output.writeInt(BuildingStorage.MAGIC);
            output.writeInt(chests.size());
            for (var chest : chests.entrySet()) {
                output.writeInt(chest.getKey().x());
                output.writeInt(chest.getKey().y());
                output.writeInt(chest.getKey().z());
                for (var stack : chest.getValue()) BuildingStackCodec.write(output, stack);
            }
            output.writeInt(drops.size());
            for (var drop : drops.values()) {
                BuildingStackCodec.write(output, drop.stack());
                output.writeFloat(drop.x());
                output.writeFloat(drop.y());
                output.writeFloat(drop.z());
                output.writeLong(drop.expiresAt());
            }
            output.writeInt(dayTime);
            output.writeInt(updates.size());
            for (var update : updates.pending()) {
                output.writeInt(update.position().x());
                output.writeInt(update.position().y());
                output.writeInt(update.position().z());
                output.writeByte(update.kind().ordinal());
                output.writeLong(updates.remaining(update));
            }
            output.writeInt(furnaces.size());
            for (var entry : furnaces.entrySet()) {
                var pos = entry.getKey();
                var furnace = entry.getValue();
                output.writeInt(pos.x());
                output.writeInt(pos.y());
                output.writeInt(pos.z());
                for (var stack : furnace.slots()) BuildingStackCodec.write(output, stack);
                output.writeInt(furnace.progress());
                output.writeInt(furnace.fuelLeft());
                output.writeInt(furnace.fuelDuration());
                output.writeInt(furnace.experience());
            }
            output.writeInt(primedTnt.size());
            for (var tnt : primedTnt.values()) {
                output.writeFloat(tnt.x());
                output.writeFloat(tnt.y());
                output.writeFloat(tnt.z());
                output.writeInt(tnt.fuseTicks());
            }
            output.writeInt(spawners.size());
            for (var entry : spawners.entrySet()) {
                var pos = entry.getKey();
                output.writeInt(pos.x());
                output.writeInt(pos.y());
                output.writeInt(pos.z());
                output.writeUTF(entry.getValue().species().identifier());
                output.writeInt(entry.getValue().delayTicks());
            }
            output.writeInt(hoppers.size());
            for (var entry : hoppers.entrySet()) {
                var pos = entry.getKey();
                output.writeInt(pos.x());
                output.writeInt(pos.y());
                output.writeInt(pos.z());
                for (var stack : entry.getValue()) BuildingStackCodec.write(output, stack);
            }
            output.writeInt(signs.size());
            for (var entry : signs.entrySet()) {
                var pos = entry.getKey();
                output.writeInt(pos.x());
                output.writeInt(pos.y());
                output.writeInt(pos.z());
                output.writeUTF(entry.getValue().text());
            }
            output.writeInt(orbs.size());
            for (var orb : orbs.values()) {
                output.writeInt(orb.points());
                output.writeFloat(orb.x());
                output.writeFloat(orb.y());
                output.writeFloat(orb.z());
                output.writeFloat(orb.velocityY());
                output.writeInt(orb.age());
            }
        }
        catch (IOException exception) {
            throw new UncheckedIOException("Cannot encode building storage for " + worldName, exception);
        }
        return snapshot;
    }

    void writeSnapshot(ByteArrayOutputStream snapshot) {
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        String section = "World " + worldName + " storage write";
        com.jaiden.steorra.core.TimingsProfiler.startSection(section);
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            try (var stream = Files.newOutputStream(temporary)) {
                snapshot.writeTo(stream);
            }
            try {
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException exception) {
            throw new UncheckedIOException("Could not save building storage for " + worldName, exception);
        } finally {
            com.jaiden.steorra.core.TimingsProfiler.endSection(section);
        }
    }
}
