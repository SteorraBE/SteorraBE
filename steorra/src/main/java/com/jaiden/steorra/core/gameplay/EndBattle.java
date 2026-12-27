package com.jaiden.steorra.core.gameplay;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public final class EndBattle {
    private final Path file;
    private volatile int health = MobSpecies.ENDER_DRAGON.health();
    private int saved = health;

    public EndBattle(Path directory) {
        file = directory == null ? null : directory.resolve("end-battle.dat");
        if (file == null || Files.notExists(file)) return;
        try {
            int value = Integer.parseInt(Files.readString(file).strip());
            if (value < 0 || value > health) throw new IOException("Invalid dragon health");
            saved = health = value;
        } catch (IOException | NumberFormatException failure) {
            throw new IllegalStateException("Cannot load " + file, failure);
        }
    }

    public int health() { return health; }

    void damageTo(int remaining) { health = remaining; }

    public synchronized void save() {
        int value = health;
        if (file == null || value == saved) return;
        try {
            Path temp = file.resolveSibling("end-battle.tmp");
            Files.writeString(temp, Integer.toString(value));
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            saved = value;
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot save " + file, failure);
        }
    }
}
