package com.jaiden.steorra.api.world;

@FunctionalInterface
public interface BlockChangeListener {
    void onBlockChanged(BlockChange change);
}
