package com.jaiden.steorra.core.extension;

import com.jaiden.steorra.api.world.World;
import java.util.Optional;

public interface PluginEntity extends AutoCloseable {
    record Type(String identifier, String appearance, int maxHealth) {
        public Type {
            ExtensionScope.checkId(identifier);
            if (!java.util.Set.of("minecraft:zombie", "minecraft:cow", "minecraft:chicken").contains(appearance)
                    || maxHealth < 1 || maxHealth > 2048) throw new IllegalArgumentException("Invalid model or health");
        }
    }
    record State(float x, float y, float z, float yaw, int health) {}

    long runtimeId();
    Type type();
    World world();
    Optional<State> state();
    boolean move(float x, float y, float z, float yaw);
    @Override void close();
}
