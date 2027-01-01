package com.jaiden.steorra.extension;

import java.util.Optional;

public interface Entities {
    record State(float x, float y, float z, float yaw, int health) {}
    interface Handle extends AutoCloseable {
        long id();
        Optional<State> state();
        boolean move(float x, float y, float z, float yaw);
        @Override void close();
    }
    Optional<Handle> spawn(String id, String model, int health, String world, float x, float y, float z);
}
