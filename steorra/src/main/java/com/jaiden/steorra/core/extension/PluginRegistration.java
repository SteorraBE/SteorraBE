package com.jaiden.steorra.core.extension;

@FunctionalInterface
public interface PluginRegistration extends AutoCloseable {
    @Override
    void close();
}
