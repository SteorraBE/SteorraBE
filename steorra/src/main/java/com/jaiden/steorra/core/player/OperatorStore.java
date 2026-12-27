package com.jaiden.steorra.core.player;

import com.jaiden.steorra.core.network.bedrock.auth.BedrockIdentity;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.TreeMap;

public final class OperatorStore {
    private final Path file;
    private volatile Map<String, String> operators;

    public OperatorStore(Path file) {
        this.file = file.toAbsolutePath();
        var loaded = new TreeMap<String, String>();
        try {
            if (Files.exists(file)) {
                for (String line : Files.readAllLines(file)) {
                    var entry = line.split("\t", 2);
                    if (entry.length != 2 || !validXuid(entry[0]) || !validName(entry[1])
                            || loaded.putIfAbsent(entry[0], entry[1]) != null) {
                        throw new IOException("Invalid operator entry in " + file);
                    }
                }
            }
        } catch (IOException exception) {
            throw new UncheckedIOException("Could not read " + file, exception);
        }
        operators = Map.copyOf(loaded);
    }

    public boolean isOperator(BedrockIdentity identity) {
        return identity != null && identity.authenticated() && identity.xuid() != null
                && operators.containsKey(identity.xuid());
    }

    public Map<String, String> entries() {
        return operators;
    }

    public synchronized boolean grant(BedrockIdentity identity) {
        if (identity == null || !identity.authenticated() || !validXuid(identity.xuid())
                || !validName(identity.displayName())) {
            throw new IllegalArgumentException("The player must be signed in with a verified Xbox account.");
        }
        if (identity.displayName().equals(operators.get(identity.xuid()))) return false;
        var updated = new TreeMap<>(operators);
        updated.put(identity.xuid(), identity.displayName());
        save(updated);
        return true;
    }

    public synchronized boolean revoke(String xuid) {
        if (!operators.containsKey(xuid)) return false;
        var updated = new TreeMap<>(operators);
        updated.remove(xuid);
        save(updated);
        return true;
    }

    private void save(Map<String, String> updated) {
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.createDirectories(file.getParent());
            Files.write(temporary, updated.entrySet().stream().map(entry -> entry.getKey() + "\t" + entry.getValue()).toList());
            try {
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
            operators = Map.copyOf(updated);
        } catch (IOException exception) {
            throw new UncheckedIOException("Could not save operators.", exception);
        }
    }

    private static boolean validXuid(String xuid) {
        return xuid != null && xuid.matches("[0-9]{1,20}");
    }

    private static boolean validName(String name) {
        return name != null && !name.isBlank() && name.codePoints().noneMatch(Character::isISOControl);
    }
}
