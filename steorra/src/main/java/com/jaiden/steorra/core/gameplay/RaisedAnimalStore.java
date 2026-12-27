package com.jaiden.steorra.core.gameplay;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

final class RaisedAnimalStore {
    private static final int LEGACY_MAGIC = 0x53544331;
    private static final int MAGIC = 0x53544332;

    private RaisedAnimalStore() {}

    static List<SavedAnimal> read(Path file, int limit) {
        if (Files.notExists(file)) return List.of();
        try (var input = new DataInputStream(Files.newInputStream(file))) {
            int magic = input.readInt();
            if (magic != MAGIC && magic != LEGACY_MAGIC) throw new IOException("Invalid passive animal save header.");
            int count = input.readInt();
            if (count < 0 || count > limit) throw new IOException("Invalid passive animal count.");
            var cows = new ArrayList<SavedAnimal>(count);
            for (int i = 0; i < count; i++) {
                var species = magic == LEGACY_MAGIC ? MobSpecies.COW : MobSpecies.byActorId(input.readUnsignedByte());
                if (species == null) throw new IOException("Unknown saved animal species.");
                cows.add(new SavedAnimal(species, input.readFloat(), input.readFloat(), input.readFloat(), input.readFloat(),
                        input.readUnsignedByte(), input.readBoolean(), input.readInt(), input.readInt(), input.readInt()));
            }
            if (input.read() != -1) throw new IOException("Trailing passive animal save data.");
            return cows;
        } catch (IOException exception) {
            throw new UncheckedIOException("Could not load raised animals from " + file, exception);
        }
    }

    static void write(Path file, List<SavedAnimal> cows) {
        if (cows.isEmpty() && Files.notExists(file)) return;
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            try (var output = new DataOutputStream(Files.newOutputStream(temporary))) {
                output.writeInt(MAGIC);
                output.writeInt(cows.size());
                for (SavedAnimal cow : cows) {
                    output.writeByte(cow.species().actorId());
                    output.writeFloat(cow.x());
                    output.writeFloat(cow.feetY());
                    output.writeFloat(cow.z());
                    output.writeFloat(cow.yaw());
                    output.writeByte(cow.health());
                    output.writeBoolean(cow.baby());
                    output.writeInt(cow.growTicks());
                    output.writeInt(cow.loveTicks());
                    output.writeInt(cow.cooldownTicks());
                }
            }
            try {
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException exception) {
            throw new UncheckedIOException("Could not save raised animals to " + file, exception);
        }
    }

    record SavedAnimal(MobSpecies species, float x, float feetY, float z, float yaw, int health, boolean baby,
                    int growTicks, int loveTicks, int cooldownTicks) {}
}
