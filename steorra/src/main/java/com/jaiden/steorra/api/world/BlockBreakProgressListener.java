package com.jaiden.steorra.api.world;

@FunctionalInterface
public interface BlockBreakProgressListener {
    void onBlockBreakProgress(BlockBreakProgress progress);
}
